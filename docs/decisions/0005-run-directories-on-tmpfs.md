# 0005: Run directories on tmpfs in quick mode

- **Date:** 2026-12-07
- **Status:** decided by the user (after looking at other benchmarks).

## Context

`chunks-generation` creates new chunks, and the server saves them to the run's `universe/`. Writing to disk adds noise: the time a disk takes varies from run to run, even under carefully controlled conditions. The question was whether the focused scenario should save chunks at all.

## What others do

- **Save to the real disk (end to end).** Minecraft server comparisons with the Chunky pregenerator (for example Leaf versus Paper) generate on a normal disk. Database benchmarks require it when saving is part of the job (TPC-C has a durability clause; results that skip the sync to disk are called misleading).
- **Do not save.** Factorio's `--benchmark` replays a map without saving it. Hytale's internal world-generation benchmark (`WorldGenPerformance`, decision 0002, Q7) calls the generator directly.
- **Save, but to RAM.** C2ME, the most used Minecraft mod for faster chunk generation, runs all its benchmarks on tmpfs with the world folder emptied before each run. LLVM's benchmarking guide recommends putting a program's inputs and outputs on tmpfs because storage is highly variable.

## Decision

In quick mode, each run's directory lives on tmpfs (RAM). The server saves chunks as usual, so serialization, compression and the save path are measured, but no real disk is touched. After each run, `result.json`, `conditions.json`, `benchmark-agent.json` and `server.log` are copied to `results/`; on failure the whole run directory is copied there for diagnosis. The orchestrator checks that the work directory really is tmpfs and the report says where runs took place; if it is not tmpfs, the report shows a warning.

Full mode (plan 2) keeps the real disk, like decision 0004 keeps everything on in combined scenarios.

## Cost if wrong

A change that only affects how fast chunks reach the disk (for example, asynchronous I/O) would look smaller in quick mode than in a real game; full mode would show it. RAM use per run grows with the world size, which is small in plan 1.
