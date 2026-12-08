# 0010: Garbage collector pauses are taken out of the system times

- **Date:** 2026-12-08
- **Status:** decided by the user (option A2 of four), before `chunks-loading` judges `subsystem_chunks_ms` (plan 2, Task 13). The sizing runs of `chunks-loading` check it with data.
- **Source:** stable branch of the server source (`release`, decision 0002) for the server's timings; the JDK's management API for the collectors.

## Context

The server records each ticking system's time per tick (`Store.getSystemMetrics()`, a `HistoricMetric` stamped with `System.nanoTime()` when the system's tick ends; plan 2 design, 5.3). A stop-the-world pause of the garbage collector stops the world thread wherever it is, so the pause becomes part of the time of whichever system was running. In `chunks-generation` (8 GB heap) a pause lasts about 115 ms, and there are about 14 in a window; in one A/A noise run on the laptop this gave `subsystem_network_ms` and `subsystem_physics_ms` a coefficient of variation of about 200 % (`STATUS.md`, plan 2 data). The focused scenarios of plan 2 each judge their own subsystem group, so the problem would come back in every one of them.

## Options

- **A1. Leave out the ticks of a system that overlap a pause.** Simple. But it removes real work with the pause: if B makes the collector run more often, more of its ticks are left out and its subsystem looks cheaper. That is the anti-goal of the plan 2 design (§3: a speed-up that removes work).
- **A2. Take out only the part of each pause that falls inside a system's tick** (chosen). No work is lost, and the collector's cost stays measured, and judged where a scenario judges it, in the `GC` group, as JMH's `-prof gc` keeps the collector apart from the measured code. JMH's author advises finding where the variance comes from before measuring longer (`docs/research/how-established-benchmarks-work.md`, [25]). Costs: more code, and the collectors' clock must be placed on `System.nanoTime` (below).
- **B. A robust statistic**, for example leaving out each system's most expensive ticks. No clock needed, but it also removes real spikes, such as a mod's rare expensive work: Meterstick found that means and medians hid worst cases 20 times the mean ([6]). The cut would be arbitrary.
- **C. Keep the pauses and let each calibration decide**, as Mozilla sets a threshold per test and removes tests that are too noisy ([29]). No code, but the subsystem metrics would most likely detect only very large effects, in every scenario.

## How A2 works

- `JmxGcPauses` listens to the collectors' notifications (`GarbageCollectionNotificationInfo`). With G1, the default, every collector reports only pauses, its concurrent one included ("end of concurrent GC pause", checked on JDK 25); ZGC and Shenandoah report their concurrent cycles in a collector named "... Cycles", which is left out.
- The collectors give each pause's start and end in milliseconds since the JVM finished starting (HotSpot's `Management::timestamp()`, reset in `record_vm_init_completed`), while the runtime bean's uptime counts from earlier (`os::elapsed_counter()`): about 19 ms apart in a test JVM, and no public API gives the difference. `GcClock` places the collectors' clock on `System.nanoTime` from the notifications themselves: each arrives after its pause ended, so the smallest `arrival - end` over every notification so far is the origin plus the shortest delay. On JDK 25 this placed a `System.gc()` pause within 0.1-3 ms of where it was measured to be; single notifications arrived up to 95 ms late, so the smallest one is used, not the latest.
- `SystemTimingsProbe` takes, from each system's tick in the window (from its end minus its duration to its end), the time the pauses cover. It reports the corrected `subsystem_<group>_ms` and `system_<Name>_ms`, and `gc_pause_in_systems_ms` (not judged), the total taken out, so the correction is visible. A pause outside every system (between ticks, or in a task the world thread runs outside the systems) takes nothing.
- Until the calibration of `chunks-loading` compares their noise, every group is also reported with the pauses (`subsystem_<group>_with_gc_ms`); the calibration note records the comparison, and these metrics are then removed.

## Limits

- About 1 ms either way per pause, against pauses of tens or hundreds of milliseconds.
- A pause in the last moment of a window may not have been notified yet when the window is read; it then stays in its system's time.
- Only the collector's own pause is known: the time the JVM takes to stop every thread (time to safepoint) and other safepoints stay in the system times.
