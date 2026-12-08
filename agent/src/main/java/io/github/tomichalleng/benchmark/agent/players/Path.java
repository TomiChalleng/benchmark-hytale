package io.github.tomichalleng.benchmark.agent.players;

/** Where a fake player is, some time after it started moving from where the server put it. */
@FunctionalInterface
public interface Path {

    /**
     * @param start   where the server put the player (its first teleport)
     * @param seconds time since its first move
     */
    Point at(Point start, double seconds);
}
