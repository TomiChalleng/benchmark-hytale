# 0006: An 8 GB heap for `chunks-generation`

- **Date:** 2026-12-07
- **Status:** decided by the user (after three noise runs with 4, 6 and 8 GB).

## Context

`chunks-generation` generates 2401 new chunks (radius 24). Generated chunks pile up in memory faster than the server saves and unloads them, so the heap grows during the measured generation. Two things happen when it gets full:

- Above 85 % of the heap in use, the server starts unloading chunks faster ("desperate unloading": `ChunkUnloadingSystem`, constant `DESPERATE_UNLOAD_RAM_USAGE_THRESHOLD`, in `CoreServer/.../universe/world/storage/component/`). The server then behaves differently depending on when each garbage collection happens.
- When the heap fills, a full collection stops everything for about a second. At radius 32 with a 4 GB heap, one fell inside the measured window in every run.

The heap is set in the comparison file (`jvmArgs`), not in the scenario.

## Measurements

Laptop (i5-11400H), server 0.7.7, radius 24, `-Xlog:gc`, governor `performance`, 6 runs each, 2026-12-07:

| Heap | Full collections | Heap in use before a GC, highest | GCs above 85 % | Pauses per run | Generation |
|---|---|---|---|---|---|
| 4 GB | 0 (1 in a run spoiled by the `powersave` governor) | 91-96 % | not counted | not counted | 27.4 s |
| 6 GB | 0 | 76-90 % | 1 in 2 runs, at 8.7 s after start, before the measured window | 18 | 26.5 s |
| 8 GB | 0 | 66-74 % | 0 | 14 | 26.5 s |

The coefficient of variation of each metric was about the same with the three sizes (the differences are within the sampling error of a coefficient of variation over 6 runs), and none of the three runs gave an A/A false positive.

## Decision

Comparisons with `chunks-generation` use `-Xms8G -Xmx8G` on both sides. Of the three sizes, it is the only one that stays below the 85 % line during the whole run, with a margin of about 11 points. That margin protects comparisons where B uses more memory than A, for example with a mod.

The example comparisons (`comparisons/example.json`, `comparisons/noise.example.json`) use it, and the machine guide explains it.

## Cost if wrong

- The machine needs about 12 GB of RAM or more (the heap, the JVM's memory outside the heap, the run directory on tmpfs and the system). With less, a smaller heap on both sides still gives a fair comparison, but closer to full collections and to the server's desperate unloading, and its numbers are not comparable with those of an 8 GB heap.
- A real server with a 4 GB heap (the usual minimum) would show memory effects this scenario does not measure. Memory is plan 2's work (§7.3 of the design).

## Addendum (Task 14)

With `inFlight: 32` (note 0008), one GC in 30 noise runs happened with 89 % of the heap in use, inside the measured window; in the same noise run B-4 reached 83 %, the other two noise runs stayed at 79 % or less, and there was no full collection. The calibrated runs before it (note 0007, `inFlight: 8`) reached up to 83 % with Turbo Boost on and up to 75 % with it off. The user kept 8 GB (note 0007, "Recalibration with 32 chunks in flight").
