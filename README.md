# Performance benchmark for Hytale servers

A tool to compare two configurations of a Hytale server (for example, without a mod and with it) under an identical, reproducible scenario, and to decide with statistics whether each metric improves, regresses, does not change or is inconclusive.

**Status:** plan 1 of 3 finished: the quick mode works and is calibrated for chunk generation on one machine. See [STATUS.md](STATUS.md).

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

## Usage

1. **Prepare the machine** before each session: charger plugged in, `performance` governor, Turbo Boost off, heavy programs closed. See [docs/machine-guide.md](docs/machine-guide.md).
2. **Build** the agent and the `bench` tool:

   ```
   ./gradlew build :agent:shadowJar :orchestrator:installDist
   ```

3. **Describe the two configurations** in a comparison file: copy `comparisons/example.json` to `comparisons/<name>.local.json` (files ending in `.local.json` are not committed) and fill in the server, assets, mods and JVM arguments of A and B. Use the same heap on both sides; `chunks-generation` needs `-Xms8G -Xmx8G`.
4. **Prepare the scenario's reference world** once:

   ```
   ./bench prepare-world chunks-generation --comparison comparisons/<name>.local.json --output worlds/chunks-generation
   ```

5. **Compare.** About 10 minutes for `chunks-generation` on the test laptop (10 runs, in ABBA order):

   ```
   ./bench quick chunks-generation --comparison comparisons/<name>.local.json
   ```

   The report is `results/<date>-<scenario>/report.md`. `./bench compare results/<folder>` writes it again from the saved runs.

**Scenarios:** `chunks-generation` (generation of 2401 new chunks, calibrated: notes 0007 and 0008), `chunks-generation-all-on` (the same without world settings), `chunks-loading` (loading the same 2401 chunks from its reference world; not calibrated yet), and `idle` (an empty world; a quick sanity check, not calibrated).

**Verdicts:** `likely improvement` and `likely regression` (quick mode only says "likely"), `no change` (any difference is below the scenario's threshold), `inconclusive` (the data cannot tell), `not judged` (too noisy in this scenario; shown for information), and `missing in A` or `missing in B`. Only compare A and B within one report: absolute numbers from different sessions drift.

## Documentation

- Design: [docs/design/](docs/design/)
- Implementation plans: [docs/plans/](docs/plans/)
- Decisions: [docs/decisions/](docs/decisions/)
- How to contribute, and the rules that are never broken: [CONTRIBUTING.md](CONTRIBUTING.md)
- How other benchmarks work, and how this one compares: [docs/research/how-established-benchmarks-work.md](docs/research/how-established-benchmarks-work.md)

## License

MIT. See [LICENSE](LICENSE).
