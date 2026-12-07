# Project status

Last updated: 2026-12-07 (whole-branch review fixed; first real run next)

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
- Whole-branch review by a separate reviewer: 3 important and 5 small findings fixed; the rest deferred to Tasks 12 and 13 (listed in the plan).
- Second plan review (after Task 10): see the plan's "Second review" section and decision 0002, Q15.

## Next

- Task 11, piece (c), step 3: the first real run on the laptop (`prepare-world` and `quick idle`, Ctrl+C check, machine readings).
- Task 12, first piece: run directories on tmpfs (decision 0005), plus the review findings listed under Task 12.

## Pending on the user's side

- Delete the old remote branch `plan-1` on GitHub (Spanish history); the current branch is `plan-1-english`.

## Notes for the next session

- The user's laptop: the system disk is small (about 5 GB free), so the repository lives in `/mnt/ubuntu/dev/benchmark-hytale` and `~/.gradle` is a symlink to `/mnt/ubuntu/dev/gradle`. Large files (server copies, worlds, results) go to `/mnt/ubuntu` too. Java: package `jdk25-openjdk` (a JRE is not enough for Gradle), set as default with `archlinux-java`; the shell is fish.

## Blocked

- Nothing.

## Data measured on the test machine

- (none yet: server startup time, duration of each run…)
