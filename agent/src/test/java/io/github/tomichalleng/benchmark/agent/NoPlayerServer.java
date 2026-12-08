package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.agent.players.FakePlayer;
import io.github.tomichalleng.benchmark.agent.players.MovementSpeeds;
import io.github.tomichalleng.benchmark.agent.players.PacketTally;
import io.github.tomichalleng.benchmark.agent.players.Path;
import io.github.tomichalleng.benchmark.agent.players.PlayerServer;
import java.net.InetSocketAddress;

/** For the workloads without players: any join fails the test. */
final class NoPlayerServer implements PlayerServer {

    @Override
    public MovementSpeeds speeds() {
        throw new AssertionError("this workload has no players");
    }

    @Override
    public PacketTally packets() {
        throw new AssertionError("this workload has no players");
    }

    @Override
    public FakePlayer join(String name, InetSocketAddress address, Path path, int viewRadius) {
        throw new AssertionError("this workload has no players");
    }
}
