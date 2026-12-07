# Project status

Last updated: 2026-12-07 (Task 11, pieces a and b)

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
- Second plan review (after Task 10): see the plan's "Second review" section and decision 0002, Q15.

## Next

- Task 11, piece (c): `SystemScheduler`, `HytaleTickSource`, `AgentPlugin`, `manifest.json`, `scenarios/idle.json`, `comparisons/noise.example.json`; then the user's first real run (which also covers the Ctrl+C and machine-reading checks).
- Before Task 12: decide whether `chunks-generation` saves the new chunks to disk (open question).

## Pending on the user's side

- Delete the old remote branch `plan-1` on GitHub (Spanish history); the current branch is `plan-1-english`.

## Notes for the next session

- The user's laptop: the system disk is small (about 5 GB free), so the repository lives in `/mnt/ubuntu/dev/benchmark-hytale` and `~/.gradle` is a symlink to `/mnt/ubuntu/dev/gradle`. Large files (server copies, worlds, results) go to `/mnt/ubuntu` too. Java: package `jdk25-openjdk` (a JRE is not enough for Gradle), set as default with `archlinux-java`; the shell is fish.

## Blocked

- Nothing.

## Data measured on the test machine

- (none yet: server startup time, duration of each run…)
