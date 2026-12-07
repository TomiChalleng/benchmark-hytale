# Preparing the machine for a benchmark

A laptop is a noisy place to measure: its CPU changes speed with temperature and power. These steps remove the biggest sources of noise. `bench` checks some of them and lists any problem under **Warnings** at the top of the report.

## Once: Java

`bench` and the Hytale server need **Java 25**, and Gradle needs the full JDK (with `javac`), not only a JRE. On CachyOS:

```
sudo pacman -S jdk25-openjdk
sudo archlinux-java set java-25-openjdk
```

## Before every comparison

1. **Plug in the charger.** On battery, the CPU lowers its frequency. (`bench` warns: *on battery*.)
2. **Set the CPU governor to `performance`.** On CachyOS, install the `cpupower` package once, then run before each session:

   ```
   sudo cpupower frequency-set -g performance
   ```

   Check it with `cpupower frequency-info --policy`. (`bench` warns when the governor is anything else.)
3. **Close heavy programs:** browser, game client, IDE indexing, file sync, backups.
4. **Do not use the computer while the benchmark runs.** Even moving windows uses CPU.
5. **Let it breathe:** on a hard surface, vents unobstructed. If the CPU throttles itself for temperature during a run, `bench` warns, using the CPU's own throttle counters (`/sys/devices/system/cpu/cpu*/thermal_throttle/`). On machines without them, it warns when the mean frequency stays below base for 10 s, a rougher guess that can fire falsely when most cores are idle.

## Memory: the heap in the comparison file

The server's heap is set in the comparison file (`jvmArgs`), and it must be the same on both sides unless memory is what you are comparing. `chunks-generation` needs `-Xms8G -Xmx8G` (decision 0006): with less, the heap fills during the generation, the server starts unloading chunks in a hurry and a full collection can stop it for about a second inside the measured window.

So the machine needs about 12 GB of RAM or more. With less, use a smaller heap on both sides: the comparison stays fair, but noisier, and its numbers are not comparable with those of an 8 GB heap.

## Keep a fixed copy of each server version

The launcher can update the files in its install folder at any moment, even in the middle of a comparison. Copy each version to its own folder and point the comparison files there:

```
mkdir -p ~/hytale-servers/0.7.7
cp -r ~/.var/app/com.hypixel.HytaleLauncher/data/Hytale/install/release/package/game/latest/Server ~/hytale-servers/0.7.7/
cp ~/.var/app/com.hypixel.HytaleLauncher/data/Hytale/install/release/package/game/latest/Assets.zip ~/hytale-servers/0.7.7/
```

(Use `find ~ -name HytaleServer.jar` if your launcher keeps the game elsewhere.) This also lets you compare two Hytale versions with each other: A in one folder, B in another.

Each copy takes several GB. If your home folder is on a small disk, keep the copies on a larger one and link the folder: `ln -s /path/to/large/disk/hytale-servers ~/hytale-servers` (do this before the `mkdir`). Large files of this project go there too: this repository, whose `worlds/` and `results/` grow over time, and Gradle's cache, `~/.gradle`.

Then tell Gradle where the server is, so it can build the agent, with this line in `~/.gradle/gradle.properties`:

```
hytale.serverJar=/home/<you>/hytale-servers/0.7.7/Server/HytaleServer.jar
```

## After the session

Set the governor back if you want to save battery:

```
sudo cpupower frequency-set -g powersave
```
