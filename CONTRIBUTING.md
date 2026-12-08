# Contributing

## Rules that are never broken

- **Never commit Hypixel code or files:** `HytaleServer.jar`, `Assets.zip`, generated worlds or fragments of the server's source code. Their license does not allow redistributing them. Notes about the server cite only class names, method names and paths.
- **Nothing is measured silently:** if something fails or cannot be checked, the benchmark stops with a clear message or warns in the report. A result that looks valid but is not is worse than no result.

## How work is done

- Everything in the repository is in English: code, comments, messages, reports, commits and documentation.
- Small pieces: each change can be reviewed in 10-15 minutes.
- Tests first: the tests that define a piece's behavior are written, and seen to fail, before its code.
- Important decisions get a short note in `docs/decisions/`, with the options considered, their pros and cons, and the reason for the choice.
- `STATUS.md` says what is done, what is next and what is blocked; it is updated at the end of each working session.
- Measurements are taken on a prepared machine: see `docs/machine-guide.md`.

## Where things are

- Design: `docs/design/`.
- Implementation plans: `docs/plans/`.
- Decisions: `docs/decisions/`.
- Review checklist: `docs/review/checklist.md`.
