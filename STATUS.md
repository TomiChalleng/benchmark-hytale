# Project status

Last updated: 2026-12-08 (plan 2: tasks 1-12 checked on the laptop; task 13 code done, sizing next)

## Done

- Design approved (2026-12-06).
- Plan 1 written.
- Task 1: repository skeleton (`./gradlew build` and `./bench` checked on the laptop on 2026-12-07).
- Task 2: reading of the server code (decision 0002: no Mixin needed for plan 1).
- Task 3: `format` module (JSON contract).
- Project switched to English (decision 0003).
- Tasks 4 to 9: statistics, report, run plan, server command, server process, machine conditions.
- Plan reviewed against the stable server code (decision 0002, Q10-Q14).
- Task 10: `bench quick` and `bench compare` end to end, tested with the fake server.
- Task 11, pieces (a) agent pure classes and (b) world settings + `bench prepare-world`.
- Task 11, piece (c) code: `SystemScheduler`, `HytaleTickSource`, `AgentPlugin`, `manifest.json`, `scenarios/idle.json`, `comparisons/noise.example.json`.
- Decision 0005: run directories on tmpfs in quick mode.
- Agent built against the real server 0.7.7 on the laptop.
- Throttling warning now uses the CPU's thermal throttle counters (present on the laptop).
- Task 12, first piece: runs on tmpfs (`/dev/shm/benchmark-hytale`, option `--work-dir`), report lists the scenario's details.
- Task 12, pieces (b) to (d): the `chunks-generation` scenario (chunk spiral, generation driver, warm-up and measured generation, check that the measured chunks were generated and not loaded, `HytaleChunkWorld`, `scenarios/chunks-generation.json`). Run on the laptop at radius 8, 24 and 32 (data below).
- Task 12, pieces (e) and (f): the `GC` group (`gc_pause_total_ms`, `gc_pauses`, `gc_full_collections`) in both scenarios, read with the standard `GarbageCollectorMXBean`s; checked against the GC log on the laptop.
- Task 12 closed (decision 0006): `chunks-generation` stays at radius 24 and comparisons use `-Xms8G -Xmx8G`; checked with runs at 4, 6 and 8 GB.
- Task 13 closed (decision 0007): `FalsePositiveRateTest`; scenarios gain `workload` and `metricsWithoutVerdict` (`not judged` verdict); `chunks-generation` calibrated to 5 runs per side, threshold 5 %, `tick_max_ms`, `tick_mean_ms` and `ticks_over_budget` not judged; `scenarios/chunks-generation-all-on.json`; the machine conditions record Turbo Boost and warn when it is on. Three noise runs with Turbo Boost off: no false `likely`, about 11 minutes each.
- Task 14 closed (decision 0008): the sensitivity check found that `inFlight: 8` limited the scenario; `chunks-generation` now keeps 32 chunks in flight, the quick mode was recalibrated (note 0007, three noise runs, no false positive), and B with 10 processors gave `generation_total_ms` +6.6 %, `likely regression`. README with usage; review checklist with what was learned.
- **Plan 1 is finished** and merged into `main`. Design and plans moved to `docs/design/` and `docs/plans/`; the working rules are in `CONTRIBUTING.md`.
- Final whole-branch review (commits after `af1fdc7`, separate reviewer): no critical findings; 3 important ones fixed: a warning when throttling cannot be checked (no throttle counters and Turbo Boost off), the real `gc_full_collections` rule in note 0007 (all 5 runs of B), and the false-positive estimate redone for `inFlight: 32` (12.6 % of A/A comparisons with a false `likely`). User decision: `tick_p99_ms` is `not judged` in both `chunks-generation` scenarios (9.8 %; note 0007, last section). Heap figures, the drift caveat on the `inFlight` curve (with Little's law) and research note sections 6-7 corrected. Its minor findings: see the next item.
- Deferred minor findings (2026-12-08, user's choice B: everything that was silent or pointed to the wrong place): `bench compare` names the file when an old results folder cannot be read; scenarios declare their calibration (required field `calibration`: the note that calibrated them, or `null`), and the report warns about an uncalibrated scenario and shows the workload; the report warns when throttling cannot be checked (no counters and no readable frequency) and when machine sampling fails; odd Turbo Boost values read as unknown; a `metricsWithoutVerdict` typo names the scenario instead of a server log; stale texts fixed. Checked on the laptop: an `idle` comparison shows the calibration warning.
- Research: `docs/research/how-established-benchmarks-work.md` (how game and software benchmarks work, their problems, and how plan 1 compares).
- User decision: quality comes first; the 5-minute quick-mode target is only a preference (design §4 and §7.2.1).
- First real run (Task 11): `prepare-world` and `quick idle` work end to end; Ctrl+C leaves no server; machine readings make sense.
- Whole-branch review by a separate reviewer: 3 important and 5 small findings fixed; the rest deferred to Tasks 12 and 13 (listed in the plan).
- Second plan review (after Task 10): see the plan's "Second review" section and decision 0002, Q15.

## Plan 2 (branch `plan-2`)

Design `docs/design/2026-12-08-plan-2-design.md` and plan `docs/plans/2026-12-08-benchmark-plan-2.md`, both approved. Decision 0009 (fake players, confirmed by the throwaway spike on branch `spike-fake-players`, kept as a reference until the real fake player works); research notes `statistics-for-benchmark-comparisons.md` and `hytale-performance-tools.md`.

Checked on the laptop (2026-12-08, data below): tasks 1-8. Tasks 9-10 are tested with unit tests and a type-check against the server's signatures; they first run on the server with task 11.

- Task 1: machine conditions record the kernel version.
- Task 2: scenarios list the metrics they judge (`judgedMetrics`, replacing `metricsWithoutVerdict`); `ScenarioFilesTest` checks each scenario against its own workload.
- Task 3: the report's `Detectable from` column (smallest effect found with 80 % power, Monte Carlo of the real rule with each comparison's noise); design §7.4 states that `no change` is an equivalence test and that verdicts rest on runs.
- Task 4: window probes in the agent (GC is the first).
- Task 5: results carry notes (schema 2: results of plan 1 can no longer be compared); per-subsystem timings (`Subsystems` group: ai, physics, chunks, network, entities, other) and every system's time (`Systems`; the report shows the ten most expensive); unknown systems are listed in the notes.
- Task 6: CPU time per thread family (`Threads`: generation, network, common_pool, other; the world thread left out; HotSpot's GC threads are not visible, so a note says so).
- Task 7: memory (`alloc_mb`, `alloc_kb_per_tick`, `alloc_kb_per_chunk`, `heap_after_gc_max_mb`).
- Task 8: a stopping world is reported as such; decision 0002 explains why the world `config.json` needs no `Version`.
- Tasks 9-10: the fake client's protocol (join, teleports, pongs, movement) and its connection; routes and the game's movement speeds.
- After the laptop check: `heap_after_gc_max_mb` is the heap after the last collection before the window when none falls inside it (an idle world rarely collects).
- Task 11: scenario parameters can be text (a fake player's route and mode); `PlayerSpec` (`players`, `route`, `mode`, `height`) and `FakePlayers` (join from 203.0.113.N, 30 s limit naming the player, failures after the join reported, leave); the `players-smoke` workload and scenario through `HytalePlayerServer` (`Universe.addPlayer` with the fake connection, `removePlayer`). Checked on the laptop (data below). The report's `Players` line shows the fake players.
- Task 12: each fake player has an encoder thread that frames every packet with `PacketIO.writeFramedPacket` (the default transport's path, kept on netty's `ByteBuf` by the 0.9 migration guide) and counts it per type; encoder threads are in the `network` family, the clients' own threads in `fake_clients`. Totals in `Network` (`packets_total`, `bytes_before_total`, `bytes_wire_total`), about 200 types in `Packets`, all reported in every run; the report shows only the types that sent something. Checked on the laptop (data below).
- Task 13, code (not yet run on the laptop): the `chunks-loading` workload loads the warm-up and measured squares with `NO_GENERATE` and fails unless exactly the measured chunks were read from disk and none was generated (`loading_total_ms`, `loading_chunk_p50_ms`, `loading_chunk_p95_ms`); `bench prepare-world chunks-loading` generates both squares into the reference world; `scenarios/chunks-loading.json` uses the seed, world settings and squares of `chunks-generation`, not calibrated yet. Shared classes renamed `ChunkDriver`, `ChunkSquares`, `ChunkScenario`.
- Decision 0010: the part of each garbage collector pause inside a system's tick is taken out of its time; `gc_pause_in_systems_ms` shows the total. Until `chunks-loading`'s calibration compares them, the groups are also reported with the pauses (`subsystem_<group>_with_gc_ms`).

## Next

- Small readability items for the report (not urgent): show the `Packets` table grouped by type and the byte counts in KB or MB.
- Optional, for information: `players-smoke` against a pre-release server (none on the laptop yet).
- Task 13 on the laptop: `bench prepare-world chunks-loading`, then sizing (`inFlight`, length of the window, tick rate) and the noise of `subsystem_<group>_ms` against `subsystem_<group>_with_gc_ms`; then three noise runs, the sensitivity check (candidate `-XX:ActiveProcessorCount`: loading decodes on the common pool, `ChunkGrid.getChunkReferenceAsync`), `subsystem_chunks_ms` judged, and the calibration note.
- Then Tasks 14 onwards.

## Notes for the next session

- The user's laptop: the system disk is small (about 5 GB free), so the repository lives in `/mnt/ubuntu/dev/benchmark-hytale` and `~/.gradle` is a symlink to `/mnt/ubuntu/dev/gradle`. Large files (server copies, worlds, results) go to `/mnt/ubuntu` too. Java: package `jdk25-openjdk` (a JRE is not enough for Gradle), set as default with `archlinux-java`; the shell is fish.
- Before every measuring session on the laptop: `sudo cpupower frequency-set -g performance` and `echo 1 | sudo tee /sys/devices/system/cpu/intel_pstate/no_turbo` (both reset on reboot); let the laptop cool. The orchestrator only warns about the governor and Turbo Boost (user decision, 2026-12-07).
- On the laptop, the fish function `tanda [scenario]` (saved with `funcsave`) runs `bench quick` with `comparisons/noise-gc.local.json` and prints the GC detail, the CV of each metric and the report. Local comparisons there: `noise.local.json` and `noise-gc.local.json` (8 GB), `noise-4g.local.json`, `noise-6g.local.json`.
- Results folders made before a format change (Task 13: `workload`, `metricsWithoutVerdict`, `turboBoost`; 2026-12-08: `calibration`) cannot be compared again with `bench compare`, which says so and names the file.

## Blocked

- Nothing.

## Data measured on the test machine

Plan 2, tasks 1-8 (laptop, server 0.7.7, 8 GB, `-Xlog:gc`, governor `performance`, Turbo Boost off), 2026-12-08:

- `chunks-generation`, right after a build: no false `likely`; the new groups `not judged`; no unclassified system. The first three runs were about 10 % slower than the rest (generation 32.6-33.5 s against 29.2-31.3 s), so the noise was higher than note 0007 (`generation_total_ms` CV 4.6 %, `Detectable from` ~10.5 %).
- Repeated after `./gradlew --stop` and 5 minutes (10 min of runs, 59-61 s each): within note 0007's range for `inFlight: 32` (`generation_total_ms` 2.0 %, `generation_chunk_p50_ms` 3.8 %, `generation_chunk_p95_ms` 6.1 %, `tick_p95_ms` 4.1 %, `gc_pause_total_ms` 4.2 %); `Detectable from` ~6.5 % for `generation_total_ms`, ~10.5 % for `tick_p95_ms`. So the new probes add no measurable noise (the server records per-system times anyway). Allocation 18.5 GB in the window, 7.9 MB per chunk (CV 1.3 %); generation threads 190 s of CPU, common pool 23 s; 241 ticking systems; `ChunkSavingSystems.Ticking` the most expensive (about 0.4-0.5 s, CV 40 %).
- `players-smoke` (3 + 3 runs, 44-46 s each, 5 min): every run joined and moved; `join_ms` about 3.9 s (CV 5 %); `packets_received` about 14,500 in 20 s (CV 2.3 %). The player flies out of the prepared area, so the server generates (generation threads 130 s of CPU; tick mean 11.5 ms, 17 ticks over budget per run): expected for a smoke test. The fake client's thread was in `other` (3.3 s instead of 1.0 s), since moved to `fake_clients`.
- `players-smoke` with packet encoding (3 + 3 runs, 44-45 s each): no encoding failure; `packets_total` 14,698 against `packets_received` 14,699 (the last packet still queued); in 20 s, 142 MB before compression and 16 MB on the wire (CV 1.9 %); `SetChunk` 95 MB → 4.9 MB, `UpdateWorldMap` 13.7 MB → 8.5 MB, `SetFluids` 21 MB → 0.3 MB; 20 of 255 types sent something; encoder threads 0.84 s of CPU (`threads_network_cpu_ms`), the client's thread 0.04 s (`threads_fake_clients_cpu_ms`).
- `idle` (3 + 3 runs, 10 min 30 s): no false `likely`; `subsystem_other_ms` is 39 % of the grouped time (91 ms of 232 ms in 60 s), all of it known systems (world time, events, trigger volumes, config saving); no collection inside any window, so `heap_after_gc_max_mb` read the heap with its garbage (490 against 2283 MB, since fixed).

Laptop (i5-11400H, CachyOS, server 0.7.7, `-Xms4G -Xmx4G` unless said otherwise, governor `performance`, on AC), 2026-12-07:

- `bench prepare-world idle`: 12 s.
- One `idle` run (30 s warm-up + 60 s measurement): 101-102 s, so boot plus shutdown take about 12 s.
- `bench quick idle` (3 + 3 runs): 10 min 12 s.
- Idle world: mean tick 0.24 ms (p99 0.41 ms, max 2-2.5 ms) against a 33 ms budget; 1801 ticks in 60 s.
- CPU 68-69 °C during the runs; mean frequency of all 12 logical CPUs 2389-2812 MHz (base 2700).
- `bench prepare-world chunks-generation`: 12 s.
- `bench quick chunks-generation` with `radius: 8` (289 chunks), `warmupRadius: 4`: 6 runs of 31-32 s, 3 min 11 s in total. Generation 4.7 s (about 16 ms per chunk, p50 66 ms per chunk); ticks during generation: mean 1.3 ms, max 6-7 ms, none over budget; CPU 72-79 °C. Coefficient of variation over the 6 runs: `generation_chunk_p50_ms` 0.3 %, `generation_total_ms` 2.1 %, `generation_chunk_p95_ms` 20.4 %, `tick_mean_ms` 8.3 %, `tick_p50_ms` 9.3 %, `tick_p95_ms` 8.1 %, `tick_p99_ms` 17.8 %, `tick_max_ms` 16.9 %.
- Same with `radius: 24` (2401 chunks), `warmupRadius: 8`: 6 runs of 55-57 s, 5 min 40 s in total. Generation 29.4 s (12.2 ms per chunk, faster than at radius 8, which was partly measuring the generator's ramp-up); CPU 77-85 °C, no warnings. Coefficient of variation: `generation_chunk_p50_ms` 0.2 %, `generation_total_ms` 1.6 %, `generation_chunk_p95_ms` 5.1 %, `tick_p50_ms` 1.4 %, `tick_p95_ms` 3.1 %, `tick_p99_ms` 9.8 %, `tick_mean_ms` 9.6 %, `tick_max_ms` 50.4 % (max 120-140 ms, new), `ticks_over_budget` 2 per run (CV 44.7 %, new).
- Same with `radius: 32` (4225 chunks), `measurementSeconds: 180`, `-Xlog:gc`: 6 runs of 79-80 s, 8 min. Generation 52.4 s; CV `generation_total_ms` 0.8 %, `generation_chunk_p95_ms` 3.4 %, but `tick_max_ms` 61 % and `tick_mean_ms` 17 %. The GC log showed why: the live heap grows during the generation (about 0.9 GB at the start, 3.3 GB 40 s later), the 4 GB heap fills and a full collection of 1.0-1.2 s follows inside the window in all 6 runs. In 2 of them it fell between ticks and `tick_max_ms` did not see it. (The JVM writes the GC log with a decimal comma under the laptop's Spanish locale.)
- Back at `radius: 24` with the `GC` metrics and `-Xlog:gc`, but with the `powersave` governor (after a reboot), CPU 87-93 °C and throttling in 2 runs: not valid for noise (the report's warnings flagged it). One full collection in B-3, seen both in the GC log and in `gc_full_collections`.
- Repeated with the `performance` governor (valid, no warnings, CPU 82-89 °C): 6 runs of 53 s, 5 min 25 s; generation 27.4 s; no full collection. CV: `generation_chunk_p50_ms` 0.1 %, `generation_total_ms` 0.9 %, `generation_chunk_p95_ms` 5.0 %, `gc_pause_total_ms` 1.2 %, `gc_pauses` 4.7 %, `tick_p50_ms` 1.9 %, `tick_p95_ms` 3.2 %, `tick_p99_ms` 7.8 %, `tick_mean_ms` 14.1 %, `tick_max_ms` 50 %, `ticks_over_budget` 68 %. One A/A false positive: `generation_chunk_p95_ms` "likely improvement" (-5.7 %). Heap over the whole run: up to 91-96 % before a GC, up to 3.5 GB after a GC.
- Radius 24 with `-Xms6G -Xmx6G` and `-Xlog:gc` (valid, no warnings, CPU 82-93 °C): 6 runs of 51-53 s, 5 min 16 s; generation 26.5 s; no full collection; heap before a GC up to 76-80 %, and 90 % in A-1 and A-2, once each at 8.7 s after start (before the measured window); 18 GC pauses per run. CV: `generation_chunk_p50_ms` 0.1 %, `generation_total_ms` 0.6 %, `generation_chunk_p95_ms` 5.9 %, `gc_pause_total_ms` 3.3 %, `gc_pauses` 4.1 %, `tick_p50_ms` 2.5 %, `tick_p95_ms` 4.5 %, `tick_p99_ms` 9.0 %, `tick_mean_ms` 13.3 %, `tick_max_ms` 53 %, `ticks_over_budget` 54 %. No A/A false positive.
- Radius 24 with `-Xms8G -Xmx8G` and `-Xlog:gc` (valid, no warnings, CPU 78-89 °C): 6 runs of 51-53 s, 5 min 14 s; generation 26.5 s; no full collection; heap before a GC up to 66-74 %, never above 85 %; 14 GC pauses per run, the same total pause time (about 1.65 s). CV: `generation_chunk_p50_ms` 0.0 %, `generation_total_ms` 0.9 %, `generation_chunk_p95_ms` 9.1 %, `gc_pause_total_ms` 5.7 %, `gc_pauses` 7.8 %, `tick_p50_ms` 1.6 %, `tick_p95_ms` 5.5 %, `tick_p99_ms` 4.8 %, `tick_mean_ms` 15.2 %, `tick_max_ms` 53 %, `ticks_over_budget` 80 %. No A/A false positive. Chosen (decision 0006); the noise CVs at 4, 6 and 8 GB are within the sampling error of a CV over 6 runs.
- Calibrated `chunks-generation` (5 runs per side, 8 GB, `-Xlog:gc`): with Turbo Boost on, 8 min 46 s, CPU 82-94 °C, B-5 throttled 6 times, no false positive. With Turbo Boost off (`intel_pstate/no_turbo`): three runs of 10 min 48-54 s (runs of 63-66 s), CPU 55-63 °C, no warnings, generation 34.7-34.9 s, no false positive; CV `generation_total_ms` 0.9-1.5 %, `generation_chunk_p95_ms` 3.5-7.6 %, `tick_p95_ms` 3.1-4.6 %, `tick_p99_ms` 2.6-5.4 % (all in note 0007). With Turbo Boost off the mean frequency of all 12 logical CPUs is 2450-2550 MHz, below the 2700 MHz base (idle cores).
- `chunks-generation-all-on` (no world settings), Turbo Boost off: 11 min 6 s, no false positive, noise within the range above, ticks about 7 % heavier.
- Sensitivity (Turbo Boost off): B with `-XX:ActiveProcessorCount=10` (generator normal-priority threads 9 → 7): 10 min 49 s, `generation_total_ms` −0.4 % [−1138, +734] ms, `no change`; with `=11` (9 → 8): 10 min 52 s, −0.9 % [−555, +522] ms, `no change`. Generator thread counts per processor count (server mode, `HytaleGenerator.getDefaultConcurrency`): 12 → 3/9/11, 11 → 3/8/10, 10 → 3/7/9, 8 → 3/5/7, 5-6 → 1/3/4, 3-4 → 1/2/3.
- `inFlight` A/A runs (Turbo Boost off, one each): 8 → 34.8 s, 16 → 32.1 s, 32 → 28.1 s, 64 → 30.3 s for the 2401 chunks.
- Recalibration with `inFlight: 32`: three noise runs of 9 min 43 s - 10 min 41 s, no false positive; generation 28.0, 28.3 and 31.9 s (run 3 13 % slower on both sides: drift between sessions); one GC at 89 % of the heap in one of 30 runs (note 0007).
- Sensitivity with `inFlight: 32`, B = A plus `-XX:ActiveProcessorCount=10`: 10 min 22 s, `generation_total_ms` +6.6 % [+262, +2935] ms `likely regression`; `tick_p95_ms` −19.8 % and `tick_p99_ms` −8.7 % `likely improvement` (note 0008).
