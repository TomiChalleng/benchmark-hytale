# Project status

Last updated: 2026-12-07 (after Task 10)

## Done

- Design approved (2026-12-06).
- Plan 1 written.
- Task 1: repository skeleton.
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
- Run `./gradlew build` on the laptop (Task 1, step 4).
- Task 9, step 4: check the machine readings on the laptop (can be done with the first real `bench` run).
- Task 10, step 4: `./gradlew :orchestrator:installDist`, start a run, press Ctrl+C and check that no server is left (`pgrep -f HytaleServer` returns nothing). Already simulated with a fake server JAR.

## Notes for the next session

## Blocked

- Nothing.

## Data measured on the test machine

- (none yet: server startup time, duration of each run…)
