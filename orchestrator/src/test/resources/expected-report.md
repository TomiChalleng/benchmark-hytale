# Report: chunks-generation (quick)

## Warnings

- B-2: on battery: the CPU may lower its frequency

## Summary

- **Likely improvement:** generation_total_ms
- **Likely regression:** ticks_over_budget
- **No change:** tick_p95_ms
- **Not judged:** tick_max_ms
- **Missing in B:** x_ms

## Chunks

| Metric | Unit | Median A | Median B | Difference | 95 % CI | Verdict | Detectable from |
|---|---|---|---|---|---|---|---|
| generation_total_ms | ms | 1000.00 | 900.00 | -100.00 (-10.0 %) | [-130.00, -70.00] | likely improvement | > 100 % |

## Tick

| Metric | Unit | Median A | Median B | Difference | 95 % CI | Verdict | Detectable from |
|---|---|---|---|---|---|---|---|
| tick_max_ms | ms | 150.00 | 180.00 | +30.00 (+20.0 %) | [-50.00, +120.00] | not judged | — |
| tick_p95_ms | ms | 12.50 | 12.60 | +0.10 (+0.8 %) | [-0.30, +0.40] | no change | ~6.2 % |
| ticks_over_budget | ticks | 0.00 | 2.00 | +2.00 | [+1.00, +3.00] | likely regression | — |
| x_ms | ms | 3.00 | — | — | — | missing in B | — |

## Notes

- unclassified systems: com.example.mod.FooSystem (B-1, B-2, B-3)

## Machine conditions

| Run | Hytale | Java | CPU | Kernel | Governor | Turbo | Mean freq. (MHz) | Base freq. (MHz) | Max temp. (°C) | AC power |
|---|---|---|---|---|---|---|---|---|---|---|
| A-1 | 0.7.7 | 25.0.1 | i5-11400H | 6.17.9-2-cachyos | performance | no | 3900 | 2700 | 78.5 | yes |
| B-1 | 0.7.7 | 25.0.1 | i5-11400H | 6.17.9-2-cachyos | performance | no | 3900 | 2700 | 78.5 | yes |
| B-2 | 0.7.7 | 25.0.1 | i5-11400H | — | performance | yes | 3900 | 2700 | — | no |
| A-2 | 0.7.7 | 25.0.1 | i5-11400H | 6.17.9-2-cachyos | performance | no | 3900 | 2700 | 78.5 | yes |
| A-3 | 0.7.7 | 25.0.1 | i5-11400H | 6.17.9-2-cachyos | performance | no | 3900 | 2700 | 78.5 | yes |
| B-3 | 0.7.7 | 25.0.1 | i5-11400H | 6.17.9-2-cachyos | performance | no | 3900 | 2700 | 78.5 | yes |

## Configurations

| Side | Name | Server | Assets | Mods | Early mods | Hyinit | JVM arguments |
|---|---|---|---|---|---|---|---|
| A | vanilla | /srv/0.7.7/Server/HytaleServer.jar | /srv/0.7.7/Assets.zip | none | none | — | -Xms4G -Xmx4G |
| B | with-my-mod | /srv/0.7.7/Server/HytaleServer.jar | /srv/0.7.7/Assets.zip | /mods/MyMod.jar, /mods/Lib.jar | none | — | none |

## Parameters

- Workload: chunks-generation
- Calibration: docs/decisions/0007-quick-mode-calibration.md
- Runs per side: 3
- Relative threshold: 5.0 %
- Judged metrics: tick_max_ms
- Bootstrap: 10000 resamples, 95 % confidence, seed 42
- Detectable effect: 80 % power, Monte Carlo from each comparison's noise (approximate)
- Scenario: warm-up 15 s, measurement 120 s, seed 1, reference world worlds/chunks-generation
- Scenario parameters: centerX=200.5, inFlight=8, radius=8
- Players: none (worlds tick in idle mode)
- World settings: ForcedWeather=Zone1_Sunny, IsGameTimePaused=true, IsSpawningNPC=false
