package io.github.tomichalleng.benchmark.agent;

import java.util.OptionalLong;

/** What the server actually loaded: the server in production, a fake in the tests. */
@FunctionalInterface
public interface WorldProbe {

    /** The seed of the default world, or empty if the server has no default world. */
    OptionalLong defaultWorldSeed();
}
