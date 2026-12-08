# 0008: Minimal sensitivity check

- **Date:** 2026-12-07
- **Status:** done; closes plan 1. Decided by the user from the options presented.

## Question

Success criterion 3 of the design (§4): a change with a known effect must be detected. Plan 1 checks it once, in quick mode, with `chunks-generation`.

## Choice of the change

The plan proposed B = A plus `-XX:ActiveProcessorCount=3`. In server mode the world generator sizes its thread pools from the processor count (`HytaleGenerator.getDefaultConcurrency`):

| Processors the JVM reports | Generator threads (low / normal / high priority) |
|---|---|
| 12 (the test laptop) | 3 / 9 / 11 |
| 11 | 3 / 8 / 10 |
| 10 | 3 / 7 / 9 |
| 8 | 3 / 5 / 7 |
| 5-6 | 1 / 3 / 4 |
| 3-4 | 1 / 2 / 3 |

With 3 processors, normal-priority generation would drop from 9 threads to 2: a huge effect that could also push the generation past the scenario's 120 s limit, and that only shows that the benchmark sees the obvious. The user chose two moderate changes instead, 10 and 11 processors (7 and 8 threads). `ActiveProcessorCount` also changes other pools, such as the garbage collector's, so it amounts to "a machine with fewer CPUs", which is enough for a sensitivity check.

## What the first attempt found

With the scenario as calibrated in note 0007 (`inFlight: 8`), both comparisons gave `no change` (`generation_total_ms` −0.4 % and −0.9 %), although the server log confirmed 7 and 8 generator threads in B. The scenario, not the server, limited the generation: with 8 requests in flight, the generator never needed more than 7 threads. A/A runs with other values (one each, Turbo Boost off) showed it:

| `inFlight` | Generation of 2401 chunks | Time per chunk (p50) |
|---|---|---|
| 8 | 34.8 s | 99 ms |
| 16 | 32.1 s | 167 ms |
| 32 | 28.1 s | 323 ms |
| 64 | 30.3 s | 716 ms |

Each row is a single run from a different session, and the recalibration (note 0007) saw the same scenario run 13 % slower in one session than in another. So only the step from 8 to 32 (−19 % in generation time) is clearly larger than that drift; 16 against 32, and 32 against 64, are within it. Little's law gives a second reading from inside each run: requests completed per second = requests in flight ÷ time per request, so 8 ÷ 0.099 s ≈ 81, 16 ÷ 0.167 ≈ 96, 32 ÷ 0.323 ≈ 99 and 64 ÷ 0.716 ≈ 89 chunks per second. The throughput stops rising between 16 and 32: the generator is saturated there, and more requests only lengthen the queue. The comparison below is what confirms 32: within one session, it saw a change that `inFlight: 8` could not.

32 saturates the generator on the laptop; 64 does not add throughput. The user chose `inFlight: 32`, and the quick mode was recalibrated with it (note 0007, "Recalibration with 32 chunks in flight"). `inFlight` stays a fixed number in the scenario: derived from the processor count, it would give B fewer requests than A in this very check.

Without this sensitivity check, the benchmark would have missed any mod that makes generation more parallel.

## Result

`./bench quick chunks-generation --comparison comparisons/sensitivity-10.local.json` (B = A plus `-XX:ActiveProcessorCount=10`; Turbo Boost off; 8 GB; 5 runs per side; 10 min 22 s):

| Metric | Difference | 95 % CI | Verdict |
|---|---|---|---|
| `generation_total_ms` | +6.6 % | [+262, +2935] ms | **likely regression** |
| `generation_chunk_p50_ms` | +9.7 % | [−2.4, +34.1] ms | inconclusive |
| `generation_chunk_p95_ms` | +9.5 % | [−18, +206] ms | inconclusive |
| `tick_p95_ms` | −19.8 % | [−2.10, −0.74] ms | likely improvement |
| `tick_p99_ms` | −8.7 % | [−4.62, −0.08] ms | likely improvement |

**Criterion 3 is met:** two fewer generator threads made the generation 6.6 % slower, and the quick mode called it. The tick improvements are plausible rather than false positives: with fewer generator threads, the world's own thread competes less for the CPU.

## What this says about sensitivity

- A 6.6 % change was detected, with the interval's lower end at +0.9 %: close to the limit. Changes below the 5 % threshold are never called, by design.
- The 11-processor change (8 threads) was not repeated with `inFlight: 32`; its effect would probably fall under the threshold.
- The time per chunk now includes the queue, so it is noisier (3-5 % instead of 0.1 %) and only catches large changes. `generation_total_ms` is the metric that measures generation capacity.

## Cost if wrong

- A mod whose effect on generation is under about 5 % will show as `no change` or `inconclusive` in quick mode.
- The check used one machine and one kind of change.
