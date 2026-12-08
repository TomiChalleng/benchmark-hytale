# Performance tools for Hytale servers, and where this benchmark stands

- **Date:** 2026-12-08
- **Why:** before adding more statistics in plan 2, the user asked whether it is really worth it, and whether the result stands out from what already exists for Hytale.

## What exists (December 2026)

- **spark** (lucko), ported to Hytale: a sampling CPU profiler, memory inspection and server health reporting (TPS, tick durations, CPU, GC) [1][2]. It answers "where is this server spending its time right now?". It does not compare two configurations or give a verdict.
- **Flare** (Nodecraft): on-demand diagnostics (heap, GC pauses, threads, TPS, CPU, world statistics, network traffic) and profiling sessions with async-profiler; archived in March 2026, its authors recommend spark [3][4].
- **ModProfiler**: per-mod sampled threads, a sample count with a "confidence rating", the hottest method, TPS/MSPT, heap and GC [5].
- **Refixes**: bug fixes and optimizations behind switches. Its page has a "Measured effect" table, measured on test servers with one switch on versus off, with the caveat that results depend on players, entities, terrain and mods; for example `TickWait` on: world thread CPU −41 % with 250 NPCs and −25 % to −34 % in player flight; `ChunkStreaming` off: world thread CPU −61 % in player flight at radius 24 [6][7]. The page does not show the number of runs, the noise or an interval.
- **Catalyst**: optimizations by bytecode transformation; its page shows a bar chart (about 70 % of vanilla) and "benchmark data coming soon" for chunk generation, entity ticking and light propagation [8][9].

## What none of them does

| | spark, Flare, ModProfiler | Refixes "Measured effect" | Catalyst | This benchmark |
|---|---|---|---|---|
| Compares two configurations | No (one server, one moment) | Yes (switch on/off) | Yes (vanilla/Catalyst) | Yes |
| Repeated, interleaved runs in fresh processes | — | Not stated | Not stated | Yes (ABBA, note 0007) |
| Noise measured, A/A test passed | — | Not stated | Not stated | Yes (notes 0007, 0008) |
| Interval and a verdict that can say "inconclusive" | — | No | No | Yes |
| Smallest effect it can see | — | No | No | Planned (plan 2, statistics note §5) |
| Attributes a change to a subsystem | Profiler call trees (one server) | Per scenario | No | Planned (plan 2) |
| Checks the work was done, the behaviour unchanged | — | Trade-offs listed by hand | Claims no gameplay change | Chunk count check; behaviour verification in phase 2 |
| A tool anyone can rerun | spark, yes (profiling) | Not published | Not published | Yes (MIT) |

## Two lessons for plan 2

1. **A metric must measure work, not waiting.** With players, a world's thread spin-waits between ticks instead of sleeping (decision 0002, Q10), so the CPU time of the world thread includes the wait. A change in how the thread waits can lower "world thread CPU" a lot without making any tick faster. Our tick metric measures only the work inside each tick (decision 0002, Q1). The `Threads` group proposed for plan 2 must therefore leave the world thread out (its work is already measured by the ticks) and read CPU time only for the other thread pools.
2. **A speed-up that removes work is a behaviour change.** Turning off chunk streaming lowers CPU because the server does less; that is a trade-off, not an optimization in the sense of the design (§1). Behaviour verification (phase 2) exists to show such changes; until then, reports must state what each scenario checks (the chunk count in `chunks-generation`, decision 0002, Q16).

## Sources

1. spark for Hytale, CurseForge. https://www.curseforge.com/hytale/mods/spark
2. "Hytale: Spark Profiler", ZAP-Hosting guide. https://zap-hosting.com/guides/docs/hytale-profiler-spark/
3. Flare, CurseForge. https://www.curseforge.com/hytale/mods/flare
4. nodecraft/Flare, GitHub. https://github.com/nodecraft/Flare
5. ModProfiler, CurseForge. https://www.curseforge.com/hytale/mods/modprofiler
6. Refixes, CurseForge. https://www.curseforge.com/hytale/mods/refixes
7. Refixes release 0.6.1, GitHub. https://github.com/IroriPowered/refixes/releases/tag/0.6.1
8. Catalyst, CurseForge. https://www.curseforge.com/hytale/bootstrap/catalyst
9. Catalyst, CurseForge (preview). https://next-pre-prod.curseforge.com/hytale/bootstrap/catalyst
