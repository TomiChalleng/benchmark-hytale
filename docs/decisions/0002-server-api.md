# 0002: Server API used by the agent

- **Date:** 2026-12-07
- **Status:** approved by the user on 2026-12-07 (option A: no Mixin).
- **Source:** private fork `TomiChalleng/hytale-shared-source`. Read on the `pre-release` branch (sync of 2026-12-03, commit `bf663ad6b`) and confirmed on the `release` branch, the stable one (sync of 2026-11-05, commit `b9eb29b30`). Where the two branches differ, it is noted.

This note only cites class names, method names and paths; it does not copy Hypixel code. Paths are relative to `HytaleServer/`.

## Answers

### Q1. Tick duration → option **A** (no Mixin needed)

- Each world is a `World`, which extends `TickingThread` (`CoreServer/.../server/core/util/thread/TickingThread.java`). It runs at 30 TPS (constant `TPS`).
- `TickingThread` already measures the duration of every tick: the time from just before to just after calling `tick(dt)`. This is work time, without the wait until the next tick. It is stored in a `HistoricMetric` (`Metrics/.../metrics/metric/HistoricMetric.java`) with periods of 10 s, 1 min and 5 min.
- Access: `World.getBufferedTickLengthMetricSet()` returns that `HistoricMetric`. `getTimestamps(i)` and `getValues(i)` return the timestamps (`System.nanoTime`) and the durations in ns for period `i`. Index 2 is the 5-minute period.
- `HistoricMetric` is not thread-safe, so it is read on the world's thread with `world.execute(...)`.
- **Consequence:** the agent does not record each tick. When the measurement window closes, it takes the durations whose timestamps fall inside the window. Limit: the window can last at most 5 minutes (about 290 s with a margin). For the full mode, in plan 2, it will be read in chunks.
- No Hyinit or Mixin in plan 1.

#### Why not Mixin (the option the user approved)

| | Without Mixin (read the server's own counter) | With Mixin (Hyinit) |
|---|---|---|
| Dependencies | None | Hyinit, Mixin, and the server is launched through Hyinit instead of `HytaleServer.jar` |
| What it measures | The same thing Hypixel measures | Whatever we program |
| When Hytale updates | Breaks only if a public method (`getBufferedTickLengthMetricSet`) changes | Breaks if the inside of the patched method changes, which is much more frequent |
| Does it change what it measures? | No | Slightly: the injected code also costs time |
| Limit | Windows of up to 5 minutes | None |

Mixin stays available for the day we need something the server does not expose.

### Q2. Generating or loading a chunk from a plugin

- `world.getChunkStore().getChunkReferenceAsync(long index)` returns a `CompletableFuture<Ref<ChunkStore>>`. If the chunk does not exist, it is generated; if it is on disk, it is loaded. The index comes from `ChunkUtil.indexChunk(x, z)`.
- There is a variant with flags, `getChunkReferenceAsync(index, flags)`, with the constants of `GetChunkFlags`: `NO_LOAD`, `NO_GENERATE`, `HIGH_PRIORITY` and others. Built-in plugins call it from outside the world thread, for example `builtin/Locate/.../AbstractLocateSubcommand.java`.
- Generation threads:
  - **Stable:** managed by the generator, `builtin/HytaleGenerator/.../plugin/HytaleGenerator.java`, which derives its concurrency levels from `availableProcessors()`. There is also a tuning command, `ConcurrencyCommand`.
  - **Pre-release:** generation moves to the server's `WorkPool` (`CoreServer/.../server/core/work/WorkPool.java`), with `max(2, 2 × availableProcessors())` threads.
  - In both cases, `-XX:ActiveProcessorCount=3` reduces the generation threads. It works for the sensitivity check in Task 14.
- Whether a chunk already existed can be checked by requesting it with `NO_GENERATE`. Plan 1 avoids the problem by placing the centers far from spawn (for example, chunk 2000).

### Q3. World seed

- It is the `Seed` field of the world configuration (`WorldConfig`), stored in `universe/worlds/<world>/config.json` (or `config.bson`). If it is not set, a random one is generated.
- `bench prepare-world` will write that field before the first boot. Whether the server honors it in a new universe is checked in the first real run.

### Q4. Shutting the server down from a plugin

- `HytaleServer.get().shutdownServer()`. There is also a variant that takes a `ShutdownReason`.

### Q5. When to start

- `HytaleServer` dispatches `BootEvent` (`CoreServer/.../server/core/event/events/BootEvent.java`) after the universe is ready and networking has finished binding. The plugin subscribes in `setup()` with `getEventRegistry().register(BootEvent.class, ...)`.
- Plugin lifecycle: constructor `JavaPlugin(JavaPluginInit)`, then `setup()`, `start()` and `shutdown()`, defined in `PluginBase`.

### Q6. Fake players (for plan 2)

- The server has no "bot" or fake-player class.
- `PlayerRef` has a public constructor that takes a `PacketHandler` and a `ChunkTracker`. `PacketHandler` is abstract and its constructor needs a `ChannelConnection`. A custom `PacketHandler` that counts packets and bytes instead of sending them **looks feasible**; it will be studied in plan 2.
- Per-player chunk tracking lives in `CoreServer/.../modules/entity/player/PlayerChunkTrackerSystems.java`.

### Q7. Per-system timings

- **They already exist.** Each ECS `Store` keeps a `HistoricMetric` for every `TickingSystem` (`Component/.../component/Store.java`, method `getSystemMetrics()`). The per-subsystem breakdown in plan 2 can therefore be done without Mixin.
- There is also an internal world-generation benchmark, `builtin/WorldGenPerformance` (`WorldGenPerformanceRunner`), enabled through system properties (`hytale.worldgen.performance.*`). It measures the generator in isolation by calling it directly. That is different from our `chunks-generation` (which includes scheduling, storage and lighting), but it confirms the approach of an agent enabled by properties. It exists only in pre-release, not in stable.
- There is a `NPCBenchmarkCommand` command (`NPC/.../npc/commands/`), not studied yet.

### Q8. Server version

- `ManifestUtil.getVersion()` (`Common/.../common/util/java/ManifestUtil.java`). It returns `null` when the server does not run from a JAR; in that case the agent writes `"unknown"`.

### Q9. Folders and options

- `mods/` (`PluginManager.MODS_PATH`) and `earlyplugins/` (`EarlyPluginLoader.EARLY_PLUGINS_PATH`) are paths **relative to the working directory**. That is why the orchestrator launches each server with the run's directory as its working directory.
- Confirmed options (`CoreServer/.../server/core/Options.java`): `--assets`, `--universe`, `--auth-mode`, `--bind`, `--mods` (extra folders, comma-separated), `--early-plugins`, `--accept-early-plugins`, `--boot-command` (commands to run at boot), `--disable-file-watcher` and `--bare`.
- Every run adds `--disable-file-watcher`, so that file watching does not add noise.

## Changes this makes to plan 1

1. **Task 11:** `TickSource` reads the window from `getBufferedTickLengthMetricSet()` instead of receiving each tick. `TickWindow` becomes a timestamp filter over two arrays (timestamps and durations). The agent fails with a clear error if `measurementSeconds` exceeds 290 s.
2. **Task 7:** the server command adds `--disable-file-watcher`.
3. **Task 12:** `HytaleChunkRequester` uses `getChunkReferenceAsync(ChunkUtil.indexChunk(x, z))`.
4. **Plan 2:** the per-subsystem breakdown uses `Store.getSystemMetrics()`, and fake players a custom `PacketHandler`.
