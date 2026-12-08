package io.github.tomichalleng.benchmark.agent.players;

import com.hypixel.hytale.protocol.CachedPacket;
import com.hypixel.hytale.protocol.FormattedMessage;
import com.hypixel.hytale.protocol.InstantData;
import com.hypixel.hytale.protocol.ModelTransform;
import com.hypixel.hytale.protocol.NetworkChannel;
import com.hypixel.hytale.protocol.Position;
import com.hypixel.hytale.protocol.TeleportAck;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.ToServerPacket;
import com.hypixel.hytale.protocol.io.ChannelConnection;
import com.hypixel.hytale.protocol.io.ConnectionHandler;
import com.hypixel.hytale.protocol.io.PacketStatsRecorder;
import com.hypixel.hytale.protocol.packets.connection.Ping;
import com.hypixel.hytale.protocol.packets.connection.Pong;
import com.hypixel.hytale.protocol.packets.connection.PongType;
import com.hypixel.hytale.protocol.packets.connection.QuicApplicationErrorCode;
import com.hypixel.hytale.protocol.packets.player.ClientMovement;
import com.hypixel.hytale.protocol.packets.player.ClientReady;
import com.hypixel.hytale.protocol.packets.player.ClientTeleport;
import com.hypixel.hytale.protocol.packets.player.JoinWorld;
import io.github.tomichalleng.benchmark.agent.TickSourceErrors;
import java.lang.foreign.MemorySegment;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/**
 * A fake player's connection (decision 0009): the server writes packets to it as to a real client.
 * Each packet is counted and, if a client would answer it, turned into a {@link ClientEvent} for
 * the {@link ClientProtocol}, whose actions become packets for the server. Everything the client
 * does runs on its own thread, never inside the server's {@code write} call; only the fields of
 * a cached packet are read there, since its bytes belong to the server.
 */
public final class HytaleFakeConnection implements ChannelConnection {

    /** A client at 30 FPS moves every 33 ms. */
    private static final long TICK_MILLIS = 33;

    private final InetSocketAddress address;
    private final ClientProtocol protocol;
    private final ScheduledExecutorService thread;
    /** Encodes every packet as the server's network layer would, apart from the client's thread. */
    private final ExecutorService encoderThread;
    private final HytalePacketEncoder encoder;
    private final LongAdder packetsReceived = new LongAdder();

    private volatile ConnectionHandler handler;
    private volatile boolean active = true;
    private volatile boolean inGameplay;
    private volatile String failure;
    private volatile String closedBecause;

    /**
     * @param name    the player's name, for its thread
     * @param address where the server believes it connects from
     * @param path    where it goes once in gameplay
     * @param packets where every packet the server sends it is counted, once encoded
     */
    public HytaleFakeConnection(String name, InetSocketAddress address, Path path, PacketTally packets) {
        this.address = address;
        this.protocol = new ClientProtocol(path, System.nanoTime());
        this.encoder = new HytalePacketEncoder(packets);
        // One thread per player, as the server's worker group keeps each connection on one of its
        // 2 x processors event loops; apart from the client's, so slow encoding never delays it.
        this.encoderThread = Executors.newSingleThreadExecutor(task -> {
            Thread t = new Thread(task, "benchmark-fake-player-" + name + "-encoder");
            t.setDaemon(true);
            return t;
        });
        this.thread = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread t = new Thread(task, "benchmark-fake-player-" + name);
            t.setDaemon(true);
            return t;
        });
        thread.scheduleAtFixedRate(() -> handle(new ClientEvent.Tick(System.nanoTime())), TICK_MILLIS, TICK_MILLIS,
                TimeUnit.MILLISECONDS);
    }

    /** The server has added the player to the world: a real client then says it is ready for gameplay. */
    public void joinCompleted() {
        thread.execute(() -> handle(new ClientEvent.JoinCompleted()));
    }

    public long packetsReceived() {
        return packetsReceived.sum();
    }

    public boolean inGameplay() {
        return inGameplay;
    }

    /** Why the player failed: a step that did not happen in time, or the server closing it. */
    public Optional<String> failure() {
        return Optional.ofNullable(failure != null ? failure : closedBecause);
    }

    public void close() {
        active = false;
        thread.shutdownNow();
        encoderThread.shutdownNow();
    }

    /** On the client's thread: the protocol decides, the actions are sent. */
    private void handle(ClientEvent event) {
        if (!active) {
            return;
        }
        try {
            // The protocol sees every tick, even before the server sets a handler, so a join
            // that never starts still fails in time.
            List<ClientAction> actions = protocol.on(event);
            ConnectionHandler h = handler;
            if (h != null) {
                for (ClientAction action : actions) {
                    h.handle(toPacket(action));
                }
            }
        } catch (RuntimeException e) {
            failure = "the server refused a packet: " + e;
        }
        inGameplay = protocol.inGameplay();
        protocol.failure().ifPresent(f -> failure = f);
    }

    private static ToServerPacket toPacket(ClientAction action) {
        return switch (action) {
            case ClientAction.SendReadyForChunks a -> new ClientReady(true, false);
            case ClientAction.SendReadyForGameplay a -> new ClientReady(false, true);
            case ClientAction.SendTeleportAck a -> {
                ClientMovement ack = new ClientMovement();
                ack.absolutePosition = new Position(a.x(), a.y(), a.z());
                ack.teleportAck = new TeleportAck(a.id());
                yield ack;
            }
            case ClientAction.SendPong a -> new Pong(a.id(), new InstantData(a.seconds(), a.nanos()),
                    switch (a.type()) {
                        case RAW -> PongType.Raw;
                        case DIRECT -> PongType.Direct;
                        case TICK -> PongType.Tick;
                    }, (short) 0);
            case ClientAction.SendMove a -> {
                ClientMovement move = new ClientMovement();
                move.absolutePosition = new Position(a.x(), a.y(), a.z());
                yield move;
            }
        };
    }

    /**
     * Every packet the server sends. Most arrive as a {@link CachedPacket}: already serialized,
     * with the original type kept aside, so their fields are read from the bytes.
     */
    private void received(ToClientPacket packet) {
        packetsReceived.increment();
        encoderThread.execute(() -> encode(packet));
        Class<?> type = packet instanceof CachedPacket<?> cached ? cached.getPacketType() : packet.getClass();
        ClientEvent event = null;
        if (type == JoinWorld.class) {
            event = new ClientEvent.JoinWorld();
        } else if (type == ClientTeleport.class) {
            event = teleport(packet);
        } else if (type == Ping.class) {
            event = ping(packet);
        }
        if (event != null) {
            ClientEvent e = event;
            thread.execute(() -> handle(e));
        }
    }

    /** On the encoder's thread; a packet the server's own encoder could not frame fails the player. */
    private void encode(ToClientPacket packet) {
        if (!active) {
            return;
        }
        try {
            encoder.encode(packet);
        } catch (RuntimeException | LinkageError e) {
            if (failure == null) {
                failure = "could not encode a packet as the server does: " + TickSourceErrors.describe(e);
            }
        }
    }

    private static ClientEvent teleport(ToClientPacket packet) {
        byte id;
        ModelTransform transform;
        if (packet instanceof ClientTeleport teleport) {
            id = teleport.teleportId;
            transform = teleport.modelTransform;
        } else {
            MemorySegment mem = bytesOf(packet);
            ClientTeleport.requireBounds(mem, 0);
            id = ClientTeleport.getTeleportId(mem);
            transform = ClientTeleport.getModelTransform(mem);
        }
        if (transform == null || transform.position == null) {
            return null; // nothing to stand on: wait for the next one
        }
        Position p = transform.position;
        return new ClientEvent.Teleport(id, p.x, p.y, p.z);
    }

    private static ClientEvent ping(ToClientPacket packet) {
        if (packet instanceof Ping ping) {
            return new ClientEvent.Ping(ping.id, ping.time.seconds, ping.time.nanos);
        }
        MemorySegment mem = bytesOf(packet);
        Ping.requireBounds(mem, 0);
        InstantData time = Ping.getTime(mem);
        return new ClientEvent.Ping(Ping.getId(mem), time.seconds, time.nanos);
    }

    private static MemorySegment bytesOf(ToClientPacket packet) {
        byte[] bytes = new byte[packet.computeSize()];
        packet.serialize(MemorySegment.ofArray(bytes), 0);
        return MemorySegment.ofArray(bytes);
    }

    // ---------- ChannelConnection ----------

    @Override
    public void flush() {
    }

    @Override
    public void write(ToClientPacket packet) {
        received(packet);
    }

    @Override
    public void writeAndFlush(ToClientPacket packet) {
        received(packet);
    }

    @Override
    public void write(ToClientPacket[] packets) {
        for (ToClientPacket packet : packets) {
            received(packet);
        }
    }

    @Override
    public void writeAndFlush(ToClientPacket[] packets) {
        write(packets);
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public boolean isWritable() {
        return active;
    }

    @Override
    public SocketAddress remoteAddress() {
        return address;
    }

    @Override
    public String formatRemoteAddress() {
        return address.toString();
    }

    @Override
    public void disconnect(FormattedMessage message) {
        closedBecause = "disconnected by the server: " + message;
        active = false;
    }

    @Override
    public PacketStatsRecorder getPacketStatsRecorder() {
        return PacketStatsRecorder.NOOP;
    }

    @Override
    public String getSniHostname() {
        return null;
    }

    @Override
    public boolean isFromSameOrigin(ChannelConnection other) {
        return other == this;
    }

    @Override
    public void execute(Runnable runnable) {
        thread.execute(runnable);
    }

    @Override
    public X509Certificate getClientCertificate() {
        return null;
    }

    @Override
    public void initTimeoutContext(String stage, String identifier) {
    }

    @Override
    public void updateTimeoutContext(String stage, String identifier) {
    }

    @Override
    public void updateTimeoutContext(String stage) {
    }

    @Override
    public void setPacketTimeout(Duration timeout) {
    }

    @Override
    public void clearPacketTimeout() {
    }

    @Override
    public void setStageTimeout(String stage, Duration timeout, BooleanSupplier condition, Runnable onTimeout) {
    }

    @Override
    public void clearStageTimeout() {
    }

    @Override
    public void logConnectionTimings(String message, Level level) {
    }

    /** A real client opens one stream per extra channel (chunks, world map, voice); here they are all this object. */
    @Override
    public CompletableFuture<Void> setupAuxiliaryChannels(ConnectionHandler h,
            BiConsumer<NetworkChannel, ChannelConnection> onChannelReady) {
        for (NetworkChannel channel : NetworkChannel.VALUES) {
            if (channel != NetworkChannel.Default) {
                onChannelReady.accept(channel, this);
            }
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void setChannelHandler(ConnectionHandler h) {
        this.handler = h;
    }

    @Override
    public void closeConnection() {
        active = false;
    }

    @Override
    public void closeApplicationConnection() {
        active = false;
    }

    @Override
    public void closeApplicationConnection(QuicApplicationErrorCode errorCode) {
        active = false;
    }

    @Override
    public void closeApplicationConnection(QuicApplicationErrorCode errorCode, FormattedMessage reason) {
        closedBecause = "connection closed by the server: " + errorCode + " " + reason;
        active = false;
    }

    @Override
    public void updateStreamPriority(int urgency, boolean incremental) {
    }
}
