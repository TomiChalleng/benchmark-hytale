package io.github.tomichalleng.benchmark.agent.players;

import com.hypixel.hytale.protocol.CachedPacket;
import com.hypixel.hytale.protocol.Packet;
import com.hypixel.hytale.protocol.PacketRegistry;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.io.PacketIO;
import com.hypixel.hytale.protocol.io.PacketStatsRecorder;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import java.util.List;

/**
 * Frames each packet sent to a fake player as the server's default transport does (its netty
 * {@code PacketEncoder}, with the channel's pooled allocator): {@code PacketIO.writeFramedPacket},
 * which serializes the packet and compresses the types the protocol marks as compressed. The
 * 0.9 migration guide keeps {@code PacketIO} on netty's {@code ByteBuf}. The frame is then
 * discarded: what is measured is the server's cost of encoding it, and the sizes.
 */
final class HytalePacketEncoder {

    private final PacketTally tally;

    HytalePacketEncoder(PacketTally tally) {
        this.tally = tally;
    }

    /** Every type the server can send a client, by the protocol's own name. */
    static List<String> knownTypes() {
        return PacketRegistry.all().keySet().stream()
                .map(PacketRegistry::getToClientPacketById)
                .filter(info -> info != null)
                .map(PacketRegistry.PacketInfo::name)
                .distinct()
                .sorted()
                .toList();
    }

    /** Frames one packet and counts it under its protocol name. */
    void encode(ToClientPacket packet) {
        Class<? extends Packet> type = packet instanceof CachedPacket<?> cached ? cached.getPacketType()
                : packet.getClass();
        var recorder = new SizeRecorder();
        ByteBuf out = ByteBufAllocator.DEFAULT.buffer();
        try {
            PacketIO.writeFramedPacket(packet, type, out, ByteBufAllocator.DEFAULT, recorder);
            PacketRegistry.PacketInfo info = PacketRegistry.getToClientPacketById(recorder.packetId);
            String name = info != null ? info.name() : type.getSimpleName();
            tally.add(name, recorder.uncompressedSize, out.readableBytes());
        } finally {
            out.release();
        }
    }

    /** Keeps what {@code PacketIO} records for the one packet it framed. */
    private static final class SizeRecorder implements PacketStatsRecorder {
        int packetId = -1;
        int uncompressedSize;

        @Override
        public void recordSend(int packetId, int uncompressedSize, int compressedSize) {
            this.packetId = packetId;
            this.uncompressedSize = uncompressedSize;
        }

        @Override
        public void recordReceive(int packetId, int uncompressedSize, int compressedSize) {
            throw new UnsupportedOperationException("the encoder only sends");
        }

        @Override
        public PacketStatsEntry getEntry(int packetId) {
            throw new UnsupportedOperationException("the encoder keeps no statistics");
        }
    }
}
