# Preparing the machine for a benchmark

A laptop is a noisy place to measure: its CPU changes speed with temperature and power. These steps remove the biggest sources of noise. `bench` checks some of them and lists any problem under **Warnings** at the top of the report.

## Before every comparison

1. **Plug in the charger.** On battery, the CPU lowers its frequency. (`bench` warns: *on battery*.)
2. **Set the CPU governor to `performance`.** On CachyOS, install the `cpupower` package once, then run before each session:

   ```
   sudo cpupower frequency-set -g performance
   ```

   Check it with `cpupower frequency-info --policy`. (`bench` warns when the governor is anything else.)
3. **Close heavy programs:** browser, game client, IDE indexing, file sync, backups.
4. **Do not use the computer while the benchmark runs.** Even moving windows uses CPU.
5. **Let it breathe:** on a hard surface, vents unobstructed. If the CPU stays below its base frequency for 10 s, `bench` warns about *possible throttling*.

## Keep a fixed copy of each server version

The launcher can update the files in its install folder at any moment, even in the middle of a comparison. Copy each version to its own folder and point the comparison files there:

```
mkdir -p ~/hytale-servers/0.7.7
cp -r ~/.var/app/com.hypixel.HytaleLauncher/data/Hytale/install/release/package/game/latest/Server ~/hytale-servers/0.7.7/
cp ~/.var/app/com.hypixel.HytaleLauncher/data/Hytale/install/release/package/game/latest/Assets.zip ~/hytale-servers/0.7.7/
```

(Use `find ~ -name HytaleServer.jar` if your launcher keeps the game elsewhere.) This also lets you compare two Hytale versions with each other: A in one folder, B in another.

## After the session

Set the governor back if you want to save battery:

```
sudo cpupower frequency-set -g powersave
```
