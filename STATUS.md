# Project status

Last updated: 2026-12-07 (Task 12, the `chunks-generation` scenario's code)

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
- Task 12, pieces (b) to (d): the `chunks-generation` scenario (chunk spiral, generation driver, warm-up and measured generation, check that the measured chunks were generated and not loaded, `HytaleChunkWorld`, `scenarios/chunks-generation.json`). Tested with fakes; not yet run on the laptop.
- First real run (Task 11): `prepare-world` and `quick idle` work end to end; Ctrl+C leaves no server; machine readings make sense.
- Whole-branch review by a separate reviewer: 3 important and 5 small findings fixed; the rest deferred to Tasks 12 and 13 (listed in the plan).
- Second plan review (after Task 10): see the plan's "Second review" section and decision 0002, Q15.

## Next

- Task 12, step 5 (the user, on the laptop): choose `radius` by the measured noise (user decision: quality comes first, the 5-minute target is only a preference). Radius 32 filled the 4 GB heap (a full collection of about 1.1 s inside the window in every run), so the scenario is back at radius 24 (user decision), and the agent now reports the `GC` group. Next: rebuild, `./bench quick chunks-generation --comparison comparisons/noise-gc.local.json` (radius 24, with `-Xlog:gc`) to confirm there is no full collection in the window, and the coefficient of variation of every metric, including the `GC` ones.
- Then Task 13 (noise test and quick-mode calibration) and Task 14 (sensitivity check, close plan 1), and a whole-branch review of the commits after `af1fdc7`.

## Pending on the user's side

- Delete the old remote branch `plan-1` on GitHub (Spanish history); the current branch is `plan-1-english`.

## Notes for the next session

- The user's laptop: the system disk is small (about 5 GB free), so the repository lives in `/mnt/ubuntu/dev/benchmark-hytale` and `~/.gradle` is a symlink to `/mnt/ubuntu/dev/gradle`. Large files (server copies, worlds, results) go to `/mnt/ubuntu` too. Java: package `jdk25-openjdk` (a JRE is not enough for Gradle), set as default with `archlinux-java`; the shell is fish.

## Blocked

- Nothing.

## Data measured on the test machine

Laptop (i5-11400H, CachyOS, server 0.7.7, `-Xms4G -Xmx4G`, governor `performance`, on AC), 2026-12-07:

- `bench prepare-world idle`: 12 s.
- One `idle` run (30 s warm-up + 60 s measurement): 101-102 s, so boot plus shutdown take about 12 s.
- `bench quick idle` (3 + 3 runs): 10 min 12 s.
- Idle world: mean tick 0.24 ms (p99 0.41 ms, max 2-2.5 ms) against a 33 ms budget; 1801 ticks in 60 s.
- CPU 68-69 °C during the runs; mean frequency of all 12 logical CPUs 2389-2812 MHz (base 2700).
- `bench prepare-world chunks-generation`: 12 s.
- `bench quick chunks-generation` with `radius: 8` (289 chunks), `warmupRadius: 4`: 6 runs of 31-32 s, 3 min 11 s in total. Generation 4.7 s (about 16 ms per chunk, p50 66 ms per chunk); ticks during generation: mean 1.3 ms, max 6-7 ms, none over budget; CPU 72-79 °C. Coefficient of variation over the 6 runs: `generation_chunk_p50_ms` 0.3 %, `generation_total_ms` 2.1 %, `generation_chunk_p95_ms` 20.4 %, `tick_mean_ms` 8.3 %, `tick_p50_ms` 9.3 %, `tick_p95_ms` 8.1 %, `tick_p99_ms` 17.8 %, `tick_max_ms` 16.9 %.
- Same with `radius: 24` (2401 chunks), `warmupRadius: 8`: 6 runs of 55-57 s, 5 min 40 s in total. Generation 29.4 s (12.2 ms per chunk, faster than at radius 8, which was partly measuring the generator's ramp-up); CPU 77-85 °C, no warnings. Coefficient of variation: `generation_chunk_p50_ms` 0.2 %, `generation_total_ms` 1.6 %, `generation_chunk_p95_ms` 5.1 %, `tick_p50_ms` 1.4 %, `tick_p95_ms` 3.1 %, `tick_p99_ms` 9.8 %, `tick_mean_ms` 9.6 %, `tick_max_ms` 50.4 % (max 120-140 ms, new), `ticks_over_budget` 2 per run (CV 44.7 %, new).
- Same with `radius: 32` (4225 chunks), `measurementSeconds: 180`, `-Xlog:gc`: 6 runs of 79-80 s, 8 min. Generation 52.4 s; CV `generation_total_ms` 0.8 %, `generation_chunk_p95_ms` 3.4 %, but `tick_max_ms` 61 % and `tick_mean_ms` 17 %. The GC log showed why: the live heap grows during the generation (about 0.9 GB at the start, 3.3 GB 40 s later), the 4 GB heap fills and a full collection of 1.0-1.2 s follows inside the window in all 6 runs. In 2 of them it fell between ticks and `tick_max_ms` did not see it. (The JVM writes the GC log with a decimal comma under the laptop's Spanish locale.)
