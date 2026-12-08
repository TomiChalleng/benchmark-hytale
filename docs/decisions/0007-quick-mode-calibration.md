# 0007: Quick-mode calibration of `chunks-generation`

- **Date:** 2026-12-07
- **Status:** decided by the user ("quality always first"), from the simulation, the noise test on the laptop and `docs/research/how-established-benchmarks-work.md`.

## Context

Success criterion 1 of the design (§4): comparing the server without mods against itself must give only `no change` or `inconclusive`. Criterion 2: quick mode should take about 5 minutes, but quality comes first (user decision of 2026-12-07). Before this note, the quick mode used 3 runs per side and a 5 % threshold, and two of nine valid A/A comparisons had shown a false `likely` verdict (both with a 4 GB heap).

## What the simulation showed

`FalsePositiveRateTest` runs 2,000 A/A comparisons per case through the real bootstrap and verdict rules. False `likely` verdicts per metric:

| Runs per side | Without threshold | CV 1 % | CV 3 % | CV 5 % (threshold 5 %) |
|---|---|---|---|---|
| 3 | 9.9 % | 0.0 % | 3.3 % | 7.0 % |
| 4 | 7.4 % | 0.0 % | 1.5 % | 5.0 % |
| 5 | 3.1 % | 0.0 % | 0.7 % | 2.6 % |

The plan expected 2.9 % with 4 runs and 0.8 % with 5. That holds only if the interval excludes zero just when every run of one side beats every run of the other; with 4 or 5 runs it also excludes zero when one run is out of place. An independent simulation (numpy, other seeds) gave the same: 9.1, 7.7 and 3.1 %. From 5 runs on the rate stays at 3-4 % (6 to 10 runs: 2.6-4.3 %), about what a 95 % interval should give, so more runs buy sensitivity, not fewer false positives.

With each metric's measured noise (simulated as independent metrics, so an estimate from above), the share of comparisons with at least one false `likely` among all 12 metrics was 45 % with 3 runs per side and 18 % with 5. Most of it came from `tick_mean_ms`, `tick_max_ms` and `ticks_over_budget`, which a few GC pauses drive (coefficients of variation of 12-80 %).

## Decision

For `chunks-generation` in quick mode:

1. **5 runs per side** (`runsPerSide: 5`), 10 runs in ABBA order.
2. **Relative threshold 5 %**, and the bootstrap stays at 95 %. Lowering false positives further would mean a 99 % interval, which costs sensitivity; Task 14 measures sensitivity first.
3. **`tick_max_ms`, `tick_mean_ms` and `ticks_over_budget` get no verdict** (`metricsWithoutVerdict`). The report still shows their medians, difference and interval, marked `not judged`. A listed metric that the first run of each side does not report stops the comparison.
4. **Turbo Boost off** in every measuring session (machine guide, step 3). `bench` records its state and warns when it is on. With it on, 10 runs in a row reached 93-94 °C and one run throttled; with it off, 55-63 °C and less noise.
5. **An 8 GB heap** in the comparisons (decision 0006).

`idle` is not calibrated in plan 1: it keeps 3 runs per side and judges every metric.

## Noise test on the laptop

i5-11400H, server 0.7.7, `-Xms8G -Xmx8G -Xlog:gc`, governor `performance`, on AC, Turbo Boost off, 5 runs per side, 2026-12-07:

| Run | Duration | CPU | Verdicts (no change / inconclusive / not judged) | False `likely` |
|---|---|---|---|---|
| 1 | 10 min 54 s | 55-62 °C | 4 / 5 / 3 | none |
| 2 | 10 min 48 s | 59-63 °C | 4 / 5 / 3 | none |
| 3 | 10 min 48 s | 60-63 °C | 4 / 5 / 3 | none |
| All on (decision 0004) | 11 min 6 s | 59-63 °C | 3 / 6 / 3 | none |
| Turbo Boost on (for comparison) | 8 min 46 s | 82-94 °C, B-5 throttled | 4 / 5 / 3 | none |

No run had a full collection, and the heap before a GC stayed at 75 % or less. In run 3, the interval of `gc_pause_total_ms` excluded zero (−4.4 %, [−213, −2] ms), but the difference was below the 5 % threshold, so the verdict was `inconclusive`: the threshold did its job.

Coefficient of variation over the 10 runs of each noise run (runs 1, 2 and 3, Turbo Boost off), and the same with Turbo Boost on:

| Metric | Turbo Boost off | Turbo Boost on |
|---|---|---|
| `generation_chunk_p50_ms` | 0.0-0.1 % | 0.1 % |
| `generation_total_ms` | 0.9-1.5 % | 1.2 % |
| `generation_chunk_p95_ms` | 3.5-7.6 % | 11.7 % |
| `gc_pause_total_ms` | 4.1-7.5 % | 5.3 % |
| `gc_pauses` | 6.3-13.9 % | 13.1 % |
| `tick_p50_ms` | 0.7-1.5 % | 1.4 % |
| `tick_p95_ms` | 3.1-4.6 % | 6.2 % |
| `tick_p99_ms` | 2.6-5.4 % | 6.9 % |
| `tick_mean_ms` (not judged) | 7.7-8.8 % | 17.3 % |
| `tick_max_ms` (not judged) | 19.8-66.2 % | 72.6 % |
| `ticks_over_budget` (not judged) | 49.9-82.0 % | 67.2 % |

With this noise (Turbo Boost off), the simulation estimates that about 9 % of A/A comparisons would show one false `likely` among the 9 judged metrics (estimated from above, since the metrics are simulated as independent). The four calibrated comparisons with Turbo Boost off showed none.

**Criterion 1 is met** by the three repetitions. **Criterion 2 is not:** a quick comparison takes about 11 minutes, not 5. The user decided that quality comes first, so this is recorded, not corrected.

## World settings (decision 0004, item 5)

`chunks-generation-all-on` is the same scenario without world settings (time running, weather changing, creatures spawning). Its noise was within the range of the three runs with the settings: `generation_total_ms` 1.5 %, `tick_p95_ms` 3.3 %, `tick_p99_ms` 7.4 %. The generation took as long (34.9 s), but ticks were about 7 % heavier (`tick_mean_ms` 1.49 against 1.32-1.40 ms). So in this scenario the settings do not measurably lower the noise; they remove work it does not measure, which is their purpose, and they stay. This is one noise run; scenarios with players (plan 2) should repeat it.

## Count metrics near zero

- `ticks_over_budget` is `not judged`, so the zero-median rule (no threshold, any interval away from zero gives a verdict) no longer applies to it.
- `gc_full_collections` is 0 in every run. A `likely regression` needs full collections in most runs of B (3 of 5), which is a real and large effect, not noise. One stray full collection leaves the median at 0. No absolute floor is needed now.
- The false throttling warnings of idle cores (Task 11) do not occur: the laptop uses the CPU's throttle counters, and with Turbo Boost off the frequency rule is skipped.

## Cost if wrong

- About 1 in 10 quick comparisons may show one false `likely`; quick mode's verdicts are only ever "likely", and full mode confirms.
- A real change in `tick_max_ms`, `tick_mean_ms` or `ticks_over_budget` gets no verdict; it still shows in the table.
- With Turbo Boost off, absolute numbers are about 30 % slower than on a real server with it on, and a change that only matters at high clock speeds could look smaller.
- All of this was measured on one laptop. Another machine needs its own noise test.

## Recalibration with 32 chunks in flight (Task 14)

The sensitivity check (note 0008) showed that with `inFlight: 8` the scenario, not the server, limited the generation. The user chose `inFlight: 32`, which saturates the generator on the laptop. Everything else above stays: 5 runs per side, a 5 % threshold, the same three metrics not judged, Turbo Boost off, 8 GB.

Three A/A noise runs with `inFlight: 32` (Turbo Boost off, 2026-12-07):

| Run | Duration | Generation (mean) | Verdicts (no change / inconclusive / not judged) | False `likely` |
|---|---|---|---|---|
| 1 | 9 min 43 s | 28.0 s | 3 / 6 / 3 | none |
| 2 | 9 min 48 s | 28.3 s | 2 / 7 / 3 | none |
| 3 | 10 min 41 s | 31.9 s | 3 / 6 / 3 | none |

Coefficient of variation over the 10 runs of each noise run:

| Metric | `inFlight: 32` | `inFlight: 8` (above) |
|---|---|---|
| `generation_total_ms` | 1.0-1.8 % | 0.9-1.5 % |
| `generation_chunk_p50_ms` | 2.6-4.9 % | 0.0-0.1 % |
| `generation_chunk_p95_ms` | 3.4-6.9 % | 3.5-7.6 % |
| `gc_pause_total_ms` | 4.8-5.8 % | 4.1-7.5 % |
| `gc_pauses` | 9.3-13.3 % | 6.3-13.9 % |
| `tick_p50_ms` | 2.0-2.2 % | 0.7-1.5 % |
| `tick_p95_ms` | 4.5-7.9 % | 3.1-4.6 % |
| `tick_p99_ms` | 7.8-11.4 % | 2.6-5.4 % |
| `tick_mean_ms` (not judged) | 10.5-12.9 % | 7.7-8.8 % |
| `tick_max_ms` (not judged) | 37.0-72.9 % | 19.8-66.2 % |
| `ticks_over_budget` (not judged) | 55.9-109.1 % | 49.9-82.0 % |

**Criterion 1 is still met**, and a comparison now takes about 10 minutes. What changed:

- The time per chunk includes the queue, so it is noisier and was `inconclusive` in all three runs; `generation_total_ms` (generation capacity) keeps its low noise and is the metric that matters.
- Ticks are heavier (`tick_p95_ms` about 6.2-7.3 ms instead of 3.9-4.0) and `tick_p99_ms` noisier; it keeps its verdict for now, but it is the first candidate for `not judged` if it gives a false `likely`.
- **Drift between sessions:** run 3 was 13 % slower than runs 1 and 2 on both sides, at the same temperatures. Inside a comparison the ABBA order cancels it (the verdict stayed `no change`), but absolute numbers from different sessions must never be compared.
- **Memory:** with more chunks in memory at once, one GC in one run (run 1, A-2) happened with 89 % of the heap in use, inside the measured window; the other 29 runs stayed at 79 % or less. Decision 0006's criterion (below 85 % in every run) was broken once. The user kept 8 GB, since it was a single moment before a collection; it is to be watched in the GC logs.
