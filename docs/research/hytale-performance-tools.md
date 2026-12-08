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

## Interest for Hypixel Studios (second review, 2026-12-08)

A wider search (about 60 sources) found nothing public for Hytale that compares two server setups over repeated fresh-process runs with measured noise and a reproducible method, and no public network-level bot or headless client for load testing. The method itself is not new (section "What none of them does" lists who does each part elsewhere); what is new is applying it to Hytale.

- **Hypixel's own tools** measure one configuration at a time: server profiling commands and commands such as `worldgen benchmark`, `npc benchmark` and `world perf` [10][11]. Update 8 pre-release notes claim fresh terrain generates about twice as fast, without a published method [12].
- **Hypixel's stance:** the server source was released so that modders can read it and contribute fixes, and "development bounties" were announced [13]; no sign was found that they launched [14]. Hypixel cited the difficulty of managing outside pull requests when it opened the Shared Source program [15]. The bug bounty excludes denial-of-service, throttling and stability issues [16]. Pre-releases come weekly and exist to gather early feedback and bug reports [17].
- **Where this benchmark could matter to Hypixel:** (1) an independent, reproducible check of a claim like Update 8's generation speed-up: `chunks-generation` is that workload, with A = 0.7.x and B = the pre-release; (2) catching regressions in weekly pre-releases, reported as ordinary bug reports with the method disclosed; (3) showing whether popular performance mods change behaviour or do nothing measurable.
- **Risks:** Hypixel has internal benchmarks; one maintainer and one machine; Early Access changes. In particular the netty transport is removed in 0.9.0 and replaced by quiche [18]. The migration guide keeps `ChannelConnection` as the transport-neutral connection on both transports and keeps `PacketIO` on netty's `ByteBuf`, not deprecated; the netty pipeline classes go. The fake players (decision 0009) implement `ChannelConnection` and use `PacketIO`, so they follow the supported path; `updateStreamPriority` changes its parameter type.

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
10. CurseForge blog, "Hytale FAQ answered by Simon and Slikey". https://blog.curseforge.com/hytale-faq-answered-by-simon-and-slikey-from-hypixel-studios/
11. ZAP-Hosting, Hytale command directory (`worldgen benchmark`, `npc benchmark`, `world perf`). https://zap-hosting.com/en/tools/hytale/commands/worldgen-benchmark
12. BisectHosting, summary of the Update 8 pre-release notes. https://www.bisecthosting.com/blog/hytale-update-8-release-date-new-features-patch-notes-more
13. Hytale, "Hytale Modding Strategy and Status" (November 2025). https://hytale.com/news/2025/11/hytale-modding-strategy-and-status
14. HytaleModding, "Developer Q&A insights". https://hytalemodding.dev/en/docs/established-information/developer-qa-insights
15. The Escapist, on the Shared Source program (June 2026). https://www.escapistmagazine.com/news-hytale-releases-server-source-code-assets-shared-source-programme/
16. Hytale, security and bug bounty. https://hytale.com/security
17. GamesRadar, on weekly pre-release updates. https://www.gamesradar.com/games/survival/hytale-devs-looking-to-speed-up-production-with-weekly-pre-release-updates-as-the-team-aims-to-be-more-adventurous-with-patches
18. Hytale pre-release documentation, "Migrating off the netty transport". https://pre-release.docs.hytale.com/server/netty-transport-migration/
