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

- Task 12, step 5 (the user, on the laptop): build, `bench prepare-world chunks-generation`, `bench quick chunks-generation`; adjust `radius` so the measured generation takes 30-45 s; record the durations below.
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
