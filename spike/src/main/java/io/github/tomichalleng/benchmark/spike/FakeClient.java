package io.github.tomichalleng.benchmark.spike;

import com.hypixel.hytale.protocol.CachedPacket;
import com.hypixel.hytale.protocol.FormattedMessage;
import com.hypixel.hytale.protocol.ModelTransform;
import com.hypixel.hytale.protocol.NetworkChannel;
import com.hypixel.hytale.protocol.Position;
import com.hypixel.hytale.protocol.TeleportAck;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.io.ChannelConnection;
import com.hypixel.hytale.protocol.io.ConnectionHandler;
import com.hypixel.hytale.protocol.io.PacketStatsRecorder;
import com.hypixel.hytale.protocol.packets.connection.QuicApplicationErrorCode;
import com.hypixel.hytale.protocol.packets.player.ClientMovement;
import com.hypixel.hytale.protocol.packets.player.ClientReady;
import com.hypixel.hytale.protocol.packets.player.ClientTeleport;
import com.hypixel.hytale.protocol.packets.player.JoinWorld;
import java.lang.foreign.MemorySegment;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/**
 * A fake player's connection: the server writes packets to it as to a real client, and it
 * answers the way a client would (ready for chunks, ready for gameplay, teleport acks,
 * movement). Answers go through its own thread, never inside the server's write call.
 */
final class FakeClient implements ChannelConnection {

    /** Movement packets per second, like a client at 30 FPS. */
    private static final long MOVE_PERIOD_MS = 33;

    final String name;
    private final InetSocketAddress address;
    private final PacketCounter counter;
    private final ScheduledExecutorService thread;
    final List<String> events = new CopyOnWriteArrayList<>();

    private volatile ConnectionHandler handler;
    private volatile boolean active = true;
    /** The last position the server teleported us to, or where we moved since. */
    private volatile Position position;
    private volatile boolean gameplayReady;
    private volatile double velocityX;
    private volatile double velocityZ;
    private volatile double flyHeight = Double.NaN;

    FakeClient(String name, InetSocketAddress address, PacketCounter counter) {
        this.name = name;
        this.address = address;
        this.counter = counter;
        this.thread = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread t = new Thread(task, "spike-client-" + name);
            t.setDaemon(true);
            return t;
        });
    }

    Position position() {
        return position;
    }

    boolean gameplayReady() {
        return gameplayReady;
    }

    /** Starts sending movement packets: a straight line at {@code speed} blocks per second, at a fixed height. */
    void startMoving(double angleRadians, double speed, double heightAboveStart) {
        velocityX = Math.cos(angleRadians) * speed;
        velocityZ = Math.sin(angleRadians) * speed;
        Position start = position;
        flyHeight = start == null ? Double.NaN : start.y + heightAboveStart;
        thread.scheduleAtFixedRate(this::move, 0, MOVE_PERIOD_MS, TimeUnit.MILLISECONDS);
    }

    private void move() {
        Position current = position;
        ConnectionHandler h = handler;
        if (!active || current == null || h == null || !gameplayReady) {
            return;
        }
        double dt = MOVE_PERIOD_MS / 1000.0;
        Position next = new Position(current.x + velocityX * dt, Double.isNaN(flyHeight) ? current.y : flyHeight,
                current.z + velocityZ * dt);
        ClientMovement movement = new ClientMovement();
        movement.absolutePosition = next;
        position = next;
        send(movement);
    }

    /**
     * Ready for gameplay: a real client says so once the world around it is shown. Sent once the
     * server has added the player to the world, since before that the server ignores it.
     */
    void readyForGameplay() {
        thread.execute(() -> {
            gameplayReady = true;
            handler.handle(new ClientReady(false, true));
            events.add("ready for gameplay sent");
        });
    }

    private void send(ClientMovement movement) {
        try {
            handler.handle(movement);
        } catch (RuntimeException e) {
            events.add("handle(ClientMovement) threw " + e);
        }
    }

    /**
     * Every packet the server sends: counted, then answered if a client would answer it. The server
     * sends most packets as a {@link CachedPacket}: already serialized, with the original type kept aside.
     */
    private void received(ToClientPacket packet) {
        Class<?> type = packet instanceof CachedPacket<?> cached ? cached.getPacketType() : packet.getClass();
        counter.count(type.getSimpleName(), packet.computeSize());
        if (type == JoinWorld.class) {
            events.add("JoinWorld received");
            thread.execute(() -> handler.handle(new ClientReady(true, false)));
        } else if (type == ClientTeleport.class) {
            // Read the fields now, on the server's thread: the cached bytes belong to the server.
            byte id;
            short relative;
            ModelTransform transform;
            if (packet instanceof ClientTeleport teleport) {
                id = teleport.teleportId;
                relative = teleport.relativeTransformFields;
                transform = teleport.modelTransform;
            } else {
                byte[] bytes = new byte[packet.computeSize()];
                packet.serialize(MemorySegment.ofArray(bytes), 0);
                MemorySegment mem = MemorySegment.ofArray(bytes);
                ClientTeleport.requireBounds(mem, 0);
                id = ClientTeleport.getTeleportId(mem);
                relative = ClientTeleport.getRelativeTransformFields(mem);
                transform = ClientTeleport.getModelTransform(mem);
            }
            thread.execute(() -> acknowledge(id, relative, transform));
        }
    }

    private void acknowledge(byte teleportId, short relativeFields, ModelTransform transform) {
        Position target = transform == null ? null : transform.position;
        if (relativeFields != 0) {
            events.add("relative teleport (fields " + relativeFields + "); treated as absolute");
        }
        if (target == null) {
            events.add("teleport " + teleportId + " without a position");
            return;
        }
        position = new Position(target.x, target.y, target.z);
        ClientMovement ack = new ClientMovement();
        ack.absolutePosition = new Position(target.x, target.y, target.z);
        ack.teleportAck = new TeleportAck(teleportId);
        events.add("teleport " + teleportId + " to " + target.x + ", " + target.y + ", " + target.z + " acked");
        send(ack);
    }

    void close() {
        active = false;
        thread.shutdownNow();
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
        events.add("disconnected by the server: " + message);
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
        events.add("connection closed by the server: " + errorCode + " " + reason);
        active = false;
    }

    @Override
    public void updateStreamPriority(int urgency, boolean incremental) {
    }
}
