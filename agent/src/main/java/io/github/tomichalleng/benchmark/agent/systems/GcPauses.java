package io.github.tomichalleng.benchmark.agent.systems;

import java.util.List;

/** Where the garbage collector's pauses are read from: the JVM in production, a list in the tests. */
@FunctionalInterface
public interface GcPauses {

    /** The pauses of the last minutes, in the order they were reported. */
    List<Pause> recent();
}
