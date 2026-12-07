# 0004: World settings in focused scenarios

- **Date:** 2026-12-07
- **Status:** decided by the user.

## Context

The world seed fixes the terrain, but not the creatures. In the stable server, world NPC spawning draws its random numbers from `ThreadLocalRandom` (`NPC/.../spawning/world/system/WorldSpawningSystem.java`) and from an unseeded `new Random()` (`NPC/.../spawning/util/RandomChunkColumnIterator.java`), and chunks are generated on several threads. So every run spawns different creatures in different places at different times. Weather and the day cycle change over time as well.

Well-made benchmarks handle this in two ways:

- Factorio is deterministic by design (deterministic lockstep), so its `--benchmark` mode replays exactly the same simulation. Hytale is not, so this option is not available to us.
- Meterstick (Eickhoff, Donkervliet and Iosup, ICPE 2023), a benchmark for Minecraft-like games, uses fixed worlds and keeps environment-driven workloads (farms, TNT) separate from the control workload, because they found that those workloads add variability. Kalibera and Jones (ISMM 2013) show that without repetition and variation estimates, small differences are unreliable.

## Decision

1. **Focused scenarios (quick mode)** switch off what they do not measure, through `worldSettings` written into the reference world: for `idle` and `chunks-generation`, `IsGameTimePaused: true`, `ForcedWeather: "Zone1_Sunny"` and `IsSpawningNPC: false`. The `ai` and `entities` scenarios (plan 2) measure creatures, so they keep them.
2. **Combined scenarios (full mode)**, the ones that count for publishing, keep everything on, as in a real game, and use more runs to absorb the noise.
3. **Transparency:** the report lists each scenario's world settings.
4. **Rejected:** making spawning deterministic by forcing its random generator with Mixin. It would change how the game behaves, which is what we must not measure, and it would break with every update.
5. **Measured, not assumed:** Task 13 runs the noise test once more with an all-on variant of `chunks-generation` and compares the noise of both.

## Cost if wrong

If an optimization targets something a focused scenario switched off, quick mode will not see it; full mode will.
