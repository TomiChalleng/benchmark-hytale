# Project status

Last updated: 2026-12-07 (after Task 10)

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

## Next

- Task 11: agent, tick measurement and minimal plugin (`idle` scenario). It also adds `Command.PrepareWorld` and its parsing (moved from Task 10).
- Tasks 11 onwards need the user's machine for their real runs.
- Decision 0004 (world settings in focused scenarios) is folded into Tasks 11 and 13.

## Pending on the user's side

- Delete the old remote branch `plan-1` on GitHub (Spanish history); the current branch is `plan-1-english`.
- Task 9, step 4: check the machine readings on the laptop (can be done with the first real `bench` run).
- Task 10, step 4 (Ctrl+C leaves no server behind): done together with the first real run in Task 11, since there is nothing to launch before the agent exists. Already simulated with a fake server JAR.

## Notes for the next session

- The user's laptop: the system disk is small (about 5 GB free), so the repository lives in `/mnt/ubuntu/dev/benchmark-hytale` and `~/.gradle` is a symlink to `/mnt/ubuntu/dev/gradle`. Large files (server copies, worlds, results) go to `/mnt/ubuntu` too. Java: package `jdk25-openjdk` (a JRE is not enough for Gradle), set as default with `archlinux-java`; the shell is fish.

## Blocked

- Nothing.

## Data measured on the test machine

- (none yet: server startup time, duration of each run…)
