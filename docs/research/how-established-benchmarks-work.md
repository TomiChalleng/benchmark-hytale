# How established benchmarks work, and what we take from them

- **Date:** 2026-12-07
- **Why:** after the first calibrated noise run, the laptop reached 93-94 °C and one run throttled. The user asked whether a benchmark should not push the machine to its limit, and asked for a study of how well-established benchmarks of games and other programs work, the problems they ran into, and how our plan compares.
- **How to read it:** section 1 answers the question about limits. Sections 2 to 4 describe what others do, grouped by kind. Section 5 lists the problems they met. Section 6 compares all of it with plan 1, and section 7 lists what we could change, for the user to decide. Sources are at the end; claims cite them by number, like [12].

## 1. A benchmark, a stress test and a hardware review are different things

- A **stress test** pushes a system beyond its normal load to find where it breaks [36].
- A **load test** applies the expected load and checks the performance under it [36].
- A **hardware review** often measures the machine under sustained heat on purpose, because the machine is what is being judged. Notebookcheck runs Cinebench in a 30-minute loop and lowers a laptop's rating if it throttles [17]; RTINGS runs it for an hour in a room kept at 22 °C and reports the loss of performance over time [18].
- **Our benchmark is an A/B comparison of software.** The question is "is configuration B faster or slower than A?", and the laptop is the measuring instrument, not the subject. If the instrument changes during the measurement (it heats up, lowers its clock, throttles), the change lands on whichever side happened to run at that moment and looks like a difference between A and B. That is why the tools that compare software (section 3) try to keep the machine's speed constant, while hardware reviews let it vary.

We do push the *server* to its limit: `chunks-generation` asks for chunks as fast as the server can generate them. What we want to keep constant is the machine underneath it.

Victor Stinner, who stabilised CPython's benchmarks, put it plainly: when benchmarking, raw timings and the CPU's top speed do not matter; only stable performance and the comparison between results do [22].

## 2. Game and game-server benchmarks

**Factorio.** The game has a `--benchmark` mode that runs a saved map without rendering, as fast as it can, for a fixed number of ticks, optionally several times (`--benchmark-runs`), and with mods switched off (`--mod-directory /dev/null`) [1][2]. Factorio is deterministic, so every run simulates exactly the same thing; community tools even chart the minimum time per tick because of it [3]. A community test found `--benchmark` runs within 0.1 % of their average, while reading the in-game counter by eye was off by up to 2.7 % [2]. One tool author found that fewer, longer runs gave the most consistent results for the time spent, because each launch adds overhead [4].

**Minecraft research benchmarks (Yardstick, Meterstick).** TU Delft and VU Amsterdam built Yardstick (2019), the first benchmark for Minecraft-like games, with emulated players [5], and Meterstick (2023), which focuses on performance *variability* [6]. Meterstick reads tick durations through JMX, defines a variability metric (the Instability Ratio) and uses workloads built from what players really build (TNT, farms, "lag machines") next to a plain control world and a group of bots [6]. Its findings:
- means and medians looked fine while the worst response times reached 20× the mean, so it asks for distributions and variability to be reported, not only averages [6];
- environment workloads (TNT, farms) raised variability far above the control world, and the "lag machine" crashed the servers on AWS [6];
- the spread of variability in the cloud was 1.4 to 15 times that of self-hosted machines, and the commonly recommended 2-vCPU node was highly variable [6];
- their own limits: the variability metric alone misses stable-but-slow behaviour, so percentiles are still needed, and player behaviour was simplified [6].

**C2ME** (the most used Minecraft mod for faster chunk generation) publishes its benchmarks with the method: runs on tmpfs, the world folder emptied before every JVM start, a fixed seed, and a patched pre-generator that forces chunks to unload in vanilla so the server does not run out of memory during the benchmark [7]. It also warns that vanilla world generation is not deterministic: worlds differ from run to run even with the same seed [7].

**Others.** Pumpkin, a Rust Minecraft server, opens its comparison page by saying the comparison is unfair, because Pumpkin has far fewer features [8]. A typical community comparison of Minecraft servers runs each test three times and reports averages and peaks, without intervals [9].

**Game reviewers (Gamers Nexus, TechRadar).** Gamers Nexus validates each method internally before publishing, measures run-to-run deviation per game, and found that the first pass of a test can stutter badly (0.1 % lows of 6 FPS against 53 FPS in the second pass), so first passes need care [10]. They introduced 1 % and 0.1 % lows in 2014 and later a new metric, animation error, when the existing ones missed what players saw [11]. They also keep a public page of their errors and corrections [12]. TechRadar only uses scripted runs, never manual play, so that nothing varies between tests [13].

## 3. Benchmarks of other software

**LLVM.** Its benchmarking guide asks to remove as much noise as possible: run several times, stop other services, disable frequency scaling, Turbo Boost and address-space randomisation, use the `performance` governor, reserve CPUs, and put the program and its files on tmpfs, because storage varies a lot [14]. It adds that low noise is required but not sufficient, because it does not remove measurement bias (section 5) [14].

**pyperf (CPython).** Its `system tune` command fixes the CPU frequency, disables Turbo Boost and isolates CPUs; isolating even one core has a significant effect on stability [15]. Intel's own language-performance lab told the same list: disable address randomisation, fix the frequency, disable Turbo Boost and Hyper-Threading [16].

**Google Benchmark** prints a warning when CPU scaling is on, and its guide notes that Turbo Boost changes the frequency even under the `performance` governor [19].

**Phoronix Test Suite** runs each test at least three times and, if the standard deviation is above a threshold, runs it again, up to a limit; the threshold was tightened over the years from 3.5 % to 3.0 % and then to 2.5 % [20][21]. Its users found that a first run can be slower because files are not cached yet, which biases the result [20].

**hyperfine** (command-line benchmarks) runs warm-up runs first and warns when the first run was much slower than the rest, or when outliers suggest other programs interfered [23].

**JMH (Java microbenchmarks).** It warms up before measuring and runs each benchmark in several separate JVMs ("forks"), because each JVM process compiles and optimises the code differently, so results vary between processes and not only within one [24]. Its author advises finding where the variance comes from before running longer [25].

**SPEC CPU** runs each benchmark three times and takes the median (or twice and takes the slower). A published result must follow its run rules and disclose the whole configuration; anything else must be labelled an estimate [26].

**rustc-perf (the Rust compiler).** Wall-clock time is "the ultimate metric" but too noisy to detect changes below about 1 %, so its default metric is the number of instructions executed, which barely varies; in one example, wall time moved by almost 10 % either way for a change that did nothing, while instruction counts stayed within about 1 % [27].

**Mozilla (Firefox).** Performance tests run on every change; a t-test raises an alert when a change is sustained over the following 12 results, and people ("performance sheriffs") check every alert by hand [28][29]. Each test has its own threshold (2 % by default, 5 % for a noisy one), and a test that is too noisy is removed entirely [29]. They had to make the t-test very insensitive because noisy tests produced false alerts [30], and in one year their system raised almost 18,000 alerts that people had to triage [31].

**AndroidX Microbenchmark (Android).** Phone clocks change with heat. The library offers, from best to worst: locking the clocks at a fixed frequency (low enough that the device never heats up); a "sustained performance" mode that lowers the maximum frequency; or, failing both, it detects thermal throttling, pauses so the device can cool, and repeats the benchmark [32][33].

**Databases.** "Fair Benchmarking Considered Difficult" (Raasveldt et al., 2018) lists how database comparisons mislead, by accident or on purpose: results nobody can reproduce, comparing a tuned system with an untuned one, comparing different things, cold against warm runs, tuning only for the benchmark, and code that is fast because it is wrong. Their advice is to check the results, not only the time [34].

## 4. How others handle heat

| Who | What they do |
|---|---|
| LLVM, pyperf, Intel's lab, Google Benchmark | Disable Turbo Boost and fix the frequency [14][15][16][19]. |
| Victor Stinner (CPython) | Turbo Boost off and a fixed frequency; below about 95 °C and with good cooling, temperature itself has little effect [22]. |
| AndroidX | Lock clocks low; else lower the maximum; else detect throttling, cool down and retry [32][33]. |
| ChromeOS compiler benchmarks, Android Tradefed, Green Metrics Tool | Wait until the CPU cools to a target temperature (with a time limit) before the next run [35]. |
| Notebookcheck, RTINGS | Measure throttling on purpose: the laptop is the subject [17][18]. |

Disabling Turbo Boost is the most common answer among tools that compare software. A CPU at its base frequency produces much less heat, so it rarely throttles, and its speed stops depending on temperature and on how many cores are busy.

## 5. Problems others ran into

1. **Warm-up that never ends.** Barrett et al. (2017) ran small deterministic programs on seven JIT-compiled virtual machines, Java's among them: only 30 to 44 % of the cases reliably reached a steady state; others slowed down over time or behaved differently in each process [37]. Discarding a fixed warm-up does not guarantee that what follows is steady.
2. **Variation between processes is larger than within one.** Kalibera and Jones (2013) show that repetition is needed at the level where most uncertainty arises, which is often between executions rather than between iterations [38][39]. Georges et al. (2007) showed that common practices (best of N, plain averages) can reverse a conclusion and asked for confidence intervals over several JVM invocations [40].
3. **Measurement bias.** Mytkowicz et al. (2009) showed that something as innocent as the size of the environment variables or the order of linking can make an optimisation look 8 % better or 7 % worse, unpredictably; none of 133 papers they surveyed accounted for it [41]. Low noise does not protect against it [14].
4. **Noisy environments.** In the cloud, variability changes hugely between benchmarks and machine types; running A and B on the same machine in random order still detects 10 % changes reliably [42]. "Duet benchmarking" runs A and B at the same time on the same machine so that interference hits both [43].
5. **False alerts.** Mozilla's experience: thresholds per test, very insensitive tests, removal of noisy tests, and people to check alerts [29][30][31]. Detecting more is not free.
6. **Bugs that make things fast.** Code that skips work looks fast; always check that the work was done [34].
7. **Cheating.** Phone makers (Samsung in 2013; Huawei, Oppo and others in 2018; over 50 MediaTek phones in 2020) detected benchmark apps by name and boosted the clock only for them, by up to 47 %. The benchmark's maker caught it by running a private, renamed copy, and removed the phones from its rankings. Its rule: a device must run a benchmark like any other application [44][45].
8. **Comparing unequal things.** Pumpkin warns that its comparison is unfair [8]; database papers often compare a tuned system with an untuned one [34].

## 6. Our plan against these practices

Updated at the end of plan 1; the table first written for the user's decision showed Turbo Boost as missing.

| Practice | Who | Plan 1 | Notes |
|---|---|---|---|
| Same machine, A and B interleaved | Laaber [42], all | **Done** (ABBA order) | ABBA also cancels a linear drift. |
| A fresh process per run | JMH [24], Kalibera [38] | **Done** | Each run is a new server; the bootstrap works on runs. |
| Discard a warm-up | JMH, hyperfine, Gamers Nexus | **Done** | Warm-up generation plus `warmupSeconds`. |
| Check that the warm-up was enough | Barrett [37] | **Missing** | Nothing checks for a trend inside the window. |
| Confidence intervals, not best-of or averages | Georges [40], Kalibera [39] | **Done** | Bootstrap of the difference of medians, 95 %. |
| Validate with A/A before trusting results | Gamers Nexus [10], PTS [21] | **Done** | Task 13 noise test and false-positive simulation. |
| Threshold per metric; drop noisy ones | Mozilla [29] | **Done** | Relative threshold; each scenario lists the metrics it judges (`judgedMetrics`, plan 2), everything else is "not judged": `tick_max_ms`, `tick_mean_ms`, `tick_p99_ms` and `ticks_over_budget` are left out in `chunks-generation` (note 0007). |
| More runs when noise is high | PTS [21] | Not done | Fixed runs keep the statistics simple. |
| `performance` governor | LLVM [14] | **Warns** | Decision of 2026-12-07: warn only. |
| Files on tmpfs | LLVM [14], C2ME [7] | **Done** | Decision 0005. |
| Turbo Boost off / fixed frequency | LLVM, pyperf, Intel, Google [14][15][16][19] | **Done** | Machine guide step 3; recorded in the report, with a warning when it is on (note 0007). |
| Throttling: detect, cool down, retry | AndroidX [32], ChromeOS [35] | **Detects and warns** | No cool-down, no retry. Without throttle counters, and with Turbo Boost off or no readable frequency, it cannot detect it, and warns that it did not check. |
| Reserve CPUs for the benchmark | pyperf [15], LLVM [14] | Not done | Hard for a server that uses all cores. |
| Enough memory, no out-of-memory artefacts | C2ME [7], Meterstick (4 GB) [6] | **Done** | Decision 0006 (8 GB). |
| Check that the work was done | Raasveldt [34] | **Done** | The server's generated-chunk counter must grow by exactly (2r+1)². |
| Report distributions, not only averages | Meterstick [6], Gamers Nexus [11] | **Partly** | p50, p95, p99 and max per run; no variability metric. |
| Disclose the full configuration | SPEC [26], pyperf | **Mostly** | Machine conditions (with the Turbo Boost state), A and B, parameters; the kernel version is not recorded. |
| Deterministic workload | Factorio [1] | Not possible | Hytale's generation is multi-threaded, like vanilla Minecraft's [7]; world settings and the chunk check limit the effect. |
| Fixed work rather than fixed time | Factorio [1] | **Done** for chunks | `idle` measures a fixed time, which suits it. |
| Lower-noise metrics (instruction counts) | rustc-perf [27] | Not done | Fits single-threaded compilers better than a multi-threaded server with a JIT and GC. |
| Run A and B at the same time | Duet [43] | Not suitable | Each server uses all cores and much memory. |
| A mod must not detect the benchmark | UL rule [44] | Not addressed | Matters when results are published (full mode). |
| State the limits of a comparison | Pumpkin [8], Raasveldt [34] | **Partly** | The report says what A and B were; publishing rules come with full mode. |

**What this says about plan 1.** The core is in line with established practice: interleaved runs in fresh processes, a discarded warm-up, intervals instead of averages, an A/A test before trusting anything, per-metric decisions about noisy metrics, tmpfs, and a check that the work was really done. The clearest gap was the one the user ran into: **the CPU's speed was allowed to change with temperature**, which every tool that compares software tries to prevent. The user closed it by turning Turbo Boost off (note 0007).

## 7. What we could change (for the user to decide)

Outcome: the user chose item 1 (Turbo Boost off, recorded and warned about, note 0007) and the Turbo Boost half of item 2; the kernel version and items 3 and 4 are inputs to plan 2.

1. **Heat (now, before the remaining noise runs).** The usual answer is to switch Turbo Boost off for the session (on this laptop: `echo 1 | sudo tee /sys/devices/system/cpu/intel_pstate/no_turbo`), record its state in the machine conditions and warn when it is on, as for the governor. A cool-down before each run (AndroidX, ChromeOS) is the alternative that keeps Turbo Boost; it makes each run start at the same temperature but does not stop the clock changing during the run. Cost of turning Turbo Boost off: slower absolute numbers (the base clock is 2.7 GHz against about 3.5 GHz measured during runs), so longer runs, and a machine that runs differently from a real server with turbo on; the A/B comparison is what we report, and it gets steadier.
2. **Record more of the machine.** Turbo Boost state and kernel version next to the governor (SPEC, pyperf). Small.
3. **Check the warm-up (later).** Compare the first and second half of the measured window, and warn if they differ a lot (Barrett). Small, but needs thought on what "a lot" is.
4. **For publishing (plan 2, full mode).** Disclosure rules in the style of SPEC; caveats stated in the report; a rule that mods must behave the same with or without the agent (UL), possibly checked with a renamed agent; a variability metric for scenarios with players (Meterstick); and the desktop PC rather than the laptop (Meterstick's self-hosted versus cloud finding and design risk 6).
5. **Not recommended now:** more runs when noise is high (PTS) — it complicates the statistics we just calibrated; instruction counts (rustc-perf) and duet runs — they do not fit a multi-threaded game server.

## Sources

1. Factorio wiki, "Command line parameters". https://wiki.factorio.com/command_line_parameters
2. mulark, "What is the best way to benchmark Factorio?" (Factorio Benchmark Website, test-000001). https://mulark.github.io/tests/test-000001/test-000001.html
3. BELT (Factorio benchmark tool), docs.rs. https://docs.rs/crate/belt/3.5.0
4. BELT README, docs.rs. https://docs.rs/crate/belt/3.8.0/source/README.md
5. van der Sar, Donkervliet, Iosup, "Yardstick: A Benchmark for Minecraft-like Services", ICPE 2019. https://research.spec.org/icpe_proceedings/2019/proceedings/p243.pdf
6. Eickhoff, Donkervliet, Iosup, "Meterstick: Benchmarking Performance Variability in Cloud and Self-hosted Minecraft-like Games", ICPE 2023 (technical report). https://arxiv.org/abs/2112.06963
7. C2ME (Concurrent Chunk Management Engine), Modrinth page and benchmark notes. https://modrinth.com/mod/c2me-fabric
8. Pumpkin, "Benchmarks". https://snowiiii.github.io/Pumpkin-Website/about/benchmarks.html
9. Example of a community comparison: "Minecraft Server Performance Benchmarks 2026". https://mineguard.pro/en/blog/minecraft-server-performance-benchmarks-2026
10. Gamers Nexus, "Bench Theory: Does Benchmark Duration Matter?" and "How Reliable Are Benchmarks?". https://gamersnexus.net/guides/3219-bench-theory-does-benchmark-duration-matter-one-year-testing and https://gamersnexus.net/guides/3240-bench-theory-reliability-standard-deviation-game-benchmarks
11. Gamers Nexus, "The problem with GPU benchmarks: animation error". https://gamersnexus.net/gpus-gn-extras-cpus/problem-gpu-benchmarks-reality-vs-numbers-animation-error-methodology-white
12. Gamers Nexus, errors and corrections. https://gamersnexus.net/errors
13. TechRadar, "How we test graphics cards". https://www.techradar.com/computing/gpu/how-we-test-graphics-cards-at-techradar
14. LLVM, "Benchmarking tips". https://llvm.org/docs/Benchmarking.html
15. pyperf, "Tune the system for benchmarks". https://pyperf.readthedocs.io/en/latest/system.html
16. python speed mailing list, "Linux tip: use isolcpus" (Intel Languages Performance Lab). https://www.python.org/pipermail/speed/2016-February/000289.html
17. Notebookcheck, "It's time we talked about throttling in reviews". https://www.notebookcheck.net/Opinion-It-s-time-we-talked-about-throttling-in-reviews.234232.0.html
18. RTINGS, "Laptop performance over time". https://www.rtings.com/laptop/tests/performance/performance-over-time
19. Google Benchmark, "Reducing variance". https://chromium.googlesource.com/external/github.com/google/benchmark/+show/1b507cb/docs/reducing_variance.md
20. Phoronix forums: dynamic run count; first-run caching bias. https://www.phoronix.com/forums/forum/phoronix/phoronix-test-suite/872005-how-to-eliminate-redundant-benchmark-run-results-for-a-given-test?p=872005 and https://www.phoronix.com/forums/forum/phoronix/phoronix-test-suite/897089-memory-caching-biasing-test-results?p=898626
21. Phoronix, Test Suite 8.8 M2 and 10.2 M3 release notes (threshold 3.5 → 3.0 → 2.5 %). https://www.phoronix.com/news/Phoronix-Test-Suite-8.8-M2 and https://mail.phoronix.com/news/Phoronix-Test-Suite-10.2-M3
22. Victor Stinner, python speed mailing list (2016) and notes on benchmarks. https://www.python.org/pipermail/speed/2016-September/000450.html and https://vstinner.readthedocs.io/benchmark.html
23. hyperfine manual and warnings. https://man.archlinux.org/man/hyperfine.1.en
24. "Why does JMH run different forks?" (Stack Overflow archive) and JMH sample 13 (run-to-run). https://kiwix.lema.org/stackoverflow.com_en_all_2023-11/questions/25572778/why-does-jmh-run-different-forks
25. Aleksey Shipilev, "how reliable JMH's results are", amber-dev mailing list (2019). https://mail.openjdk.org/pipermail/amber-dev/2019-March/004221.html
26. SPEC CPU 2017 Run and Reporting Rules. https://www.spec.org/cpu2017/docs/runrules.html
27. "What is perf.rust-lang.org measuring and why is instructions:u the default?", Rust internals forum. https://internals.rust-lang.org/t/what-is-perf-rust-lang-org-measuring-and-why-is-instructions-u-the-default/9815
28. Mozilla, "Performance Sheriffing". https://firefox-source-docs.mozilla.org/testing/perfdocs/perf-sheriffing.html
29. Mozilla wiki, Performance sheriffing and Alert FAQ. https://wiki.mozilla.org/TestEngineering/Performance/Sheriffing and https://wiki.mozilla.org/Performance_sheriffing/Alert_FAQ
30. Mozilla bug 1581533, "Improving performance regression detection". https://bugzilla.mozilla.org/show_bug.cgi?id=1581533
31. "Exploring Statistical Change Point Detection Techniques for Performance Anomaly Detection at Mozilla". https://arxiv.org/pdf/2606.18377
32. Android Developers, "Microbenchmark". https://developer.android.com/studio/profile/benchmark
33. AndroidX issue 131755853 (throttle detection, cool-down and retry). https://issuetracker.google.com/issues/131755853
34. Raasveldt, Holanda, Gubner, Mühleisen, "Fair Benchmarking Considered Difficult: Common Pitfalls in Database Performance Testing", DBTest 2018. https://pdet.github.io/assets/papers/benchmarking.pdf
35. ChromeOS toolchain-utils `WaitCooldown`; Android Tradefed `TemperatureThrottlingWaiter`; Green Metrics Tool calibration. https://os.unplugged.com/werunplugged/unplugged-vendor/raw/branch/main/external/toolchain-utils/cros_utils/device_setup_utils.py, https://source.android.com/reference/tradefed/com/android/tradefed/targetprep/TemperatureThrottlingWaiter.html, https://docs.green-coding.io/docs/installation/calibration/
36. Load testing vs stress testing (Queue-it; Gatling). https://www.queue-it.com/blog/load-vs-stress-testing
37. Barrett, Bolz-Tereick, Killick, Mount, Tratt, "Virtual Machine Warmup Blows Hot and Cold", OOPSLA 2017. https://arxiv.org/abs/1602.00602
38. Kalibera, Jones, "Rigorous Benchmarking in Reasonable Time", ISMM 2013. https://kar.kent.ac.uk/id/document/3127886
39. Kalibera, Jones, "Quantifying Performance Changes with Effect Size Confidence Intervals". https://arxiv.org/abs/2007.10899
40. Georges, Buytaert, Eeckhout, "Statistically Rigorous Java Performance Evaluation", OOPSLA 2007. https://dri.es/files/oopsla07-georges.pdf
41. Mytkowicz, Diwan, Hauswirth, Sweeney, "Producing Wrong Data Without Doing Anything Obviously Wrong!", ASPLOS 2009. https://sape.inf.usi.ch/publications/asplos09.html
42. Laaber, Scheuner, Leitner, "Software Microbenchmarking in the Cloud. How Bad is it Really?", EMSE 2019. https://research.chalmers.se/publication/511491/file/511491_Fulltext.pdf
43. Bulej, Horký, Tůma, Farquet, Prokopec, "Duet Benchmarking: Improving Measurement Accuracy in the Cloud", ICPE 2020. https://arxiv.org/abs/2001.05811
44. UL Benchmarks, "UL delists MediaTek-powered phones with suspect benchmark scores" and "UL delists Oppo phones". https://benchmarks.ul.com/en/news/ul-delists-mediatek-powered-phones-with-suspect-benchmark-scores
45. TechRadar, "P20 Pro among Huawei handsets caught cheating in benchmark tests". https://techradar.com/news/p20-pro-among-huawei-handsets-caught-cheating-in-benchmark-tests
