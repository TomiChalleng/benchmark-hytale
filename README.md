# Performance benchmark for Hytale servers

A tool to compare two configurations of a Hytale server (for example, without a mod and with it) under an identical, reproducible scenario, and to decide with statistics whether each metric improves, regresses, does not change or is inconclusive.

**Status:** under construction (plan 1 of 3). See [STATUS.md](STATUS.md).

## Parts

- `format/`: JSON contract between the agent and the orchestrator.
- `orchestrator/`: the `bench` command-line tool.
- `agent/`: Hytale plugin that is loaded inside the server and measures.

## Requirements

- Java 25.
- Hytale installed. Hypixel's code and files are **not** in this repository: their license does not allow redistributing them. To build the agent, add to `~/.gradle/gradle.properties`:

  ```
  hytale.serverJar=/path/to/HytaleServer.jar
  ```

## Build and test

```
./gradlew build
```

## Documentation

- Design: [docs/design/](docs/design/)
- Implementation plans: [docs/plans/](docs/plans/)
- Decisions: [docs/decisions/](docs/decisions/)

## License

MIT. See [LICENSE](LICENSE).
