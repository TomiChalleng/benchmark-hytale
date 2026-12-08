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
3. **Turn Turbo Boost off.** With it on, the CPU runs faster while it is cool and slows down as it heats up, so its speed changes during a comparison; with it off, it stays at its base frequency, much cooler (on the test laptop: 55-63 °C instead of 82-94 °C, and no throttling). The A/B comparison is what counts, not the absolute speed. Like the governor, it resets on reboot:

   ```
   echo 1 | sudo tee /sys/devices/system/cpu/intel_pstate/no_turbo
   ```

   Check it with `cat /sys/devices/system/cpu/intel_pstate/no_turbo` (1 means off). On CPUs without `intel_pstate` (for example AMD), the file is `/sys/devices/system/cpu/cpufreq/boost`, where 0 means off. (`bench` records the state in the report and warns when it is on.) See `docs/research/how-established-benchmarks-work.md` for why benchmarks of software do this.
4. **Close heavy programs:** browser, game client, IDE indexing, file sync, backups. After a build, stop Gradle's daemon (`./gradlew --stop`) and wait a few minutes: on the test laptop, a comparison started right after a build had its first three runs about 10 % slower than the rest, and `generation_total_ms` varied more than twice as much as usual (CV 4.6 % against 2.0 %); repeated after `./gradlew --stop` and 5 minutes, it had the noise of note 0007.
5. **Do not use the computer while the benchmark runs.** Even moving windows uses CPU.
6. **Let it breathe:** on a hard surface, vents unobstructed. If the CPU throttles itself for temperature during a run, `bench` warns, using the CPU's own throttle counters (`/sys/devices/system/cpu/cpu*/thermal_throttle/`). On machines without them, it warns when the mean frequency stays below base for 10 s, a rougher guess that can fire falsely when most cores are idle. That guess needs Turbo Boost on or unknown: with it off, idle cores keep the mean below base all the time, so on a machine without throttle counters and with Turbo Boost off `bench` cannot see throttling at all, and every run gets the warning "throttling not checked". The same happens without throttle counters when the CPU frequency or its base frequency cannot be read. Watch the temperature column then.

## Memory: the heap in the comparison file

The server's heap is set in the comparison file (`jvmArgs`), and it must be the same on both sides unless memory is what you are comparing. `chunks-generation` needs `-Xms8G -Xmx8G` (decision 0006): with less, the heap fills during the generation, the server starts unloading chunks in a hurry and a full collection can stop it for about a second inside the measured window.

With `inFlight: 32` (decision 0008), one collection in 30 noise runs still reached 89 % of the heap, so 8 GB is the minimum, not a comfortable margin.

So the machine needs about 12 GB of RAM or more. With less, use a smaller heap on both sides: the comparison stays fair, but noisier, and its numbers are not comparable with those of an 8 GB heap.

## Chunks in flight

`chunks-generation` keeps 32 chunk requests in flight (`inFlight`), enough to saturate the server's world generator on the test laptop (6 cores, 12 threads) without overloading it (note 0008: the throughput stops rising between 16 and 32, and 64 adds none; each value was one run, so small differences between them may be drift between sessions). On a machine with many more cores, 32 may not be enough to saturate it; that machine needs its own noise test.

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

Set the governor back if you want to save battery, and turn Turbo Boost back on (both also reset on reboot):

```
sudo cpupower frequency-set -g powersave
echo 0 | sudo tee /sys/devices/system/cpu/intel_pstate/no_turbo
```
