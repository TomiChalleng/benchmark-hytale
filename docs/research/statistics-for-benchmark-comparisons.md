# Statistics for benchmark comparisons: what applies here

- **Date:** 2026-12-08
- **Why:** the user, who studies computational statistics, asked whether other methods (Monte Carlo, Anderson-Darling, chi-square and others) could improve the verdicts, beyond the bootstrap used since plan 1. This note reviews them against what established benchmarks do and against two Monte Carlo experiments of our own, and lists what could change, for the user to decide.
- **How to read it:** section 1 sets the ground rule every method must respect. Section 2 reviews the methods one by one. Section 3 reports the simulations. Section 4 summarises; section 5 lists the proposals. Sources are numbered at the end; `docs/research/how-established-benchmarks-work.md` is cited as "the benchmarks note".

## 1. The ground rule: the run is the unit

A comparison of A and B is an experiment whose independent units are the **runs** (fresh server processes), not the ticks or chunks inside a run. Ticks of one run share the same JIT state, heap layout, thermal state and world, and are strongly correlated in time. Treating thousands of ticks as independent observations would make any test report tiny p-values for differences that are only run-to-run noise.

- In ecology this mistake has a name, pseudoreplication: testing a treatment effect as if repeated measurements of one unit were independent units [1].
- In benchmarking, Kalibera and Jones show that repetition must happen at the level where most of the uncertainty arises, often between executions rather than between iterations, and they build effect-size intervals from that structure [2][3] (the benchmarks note, [38][39]). Georges et al. ask for confidence intervals over several JVM invocations [benchmarks note, 40].

So every per-tick or per-chunk distribution is first summarised **per run** (mean, p50, p95, total, count), and A and B are compared on those per-run values, as plan 1 does. Any method below that is applied to pooled ticks across runs is ruled out for verdicts on this ground alone.

## 2. Methods

### 2.1 Bootstrap (in use)

Plan 1 compares the medians of the per-run values with a percentile bootstrap interval (10,000 resamples, 95 %, fixed seed), plus a relative threshold (note 0007).

- Known weakness: the percentile interval tends to be too narrow (under-covers) for small samples [4][5]. BCa, the usual fix, also performs poorly for small samples in several studies [5].
- In our case the false-positive rate was measured rather than assumed: `FalsePositiveRateTest` (note 0007) found about 3 % per metric with 5 runs per side and no threshold, below the nominal 5 %. With 5 values per side the median takes few distinct values, so the interval behaves like a rank test (section 3).

### 2.2 Monte Carlo simulation (in use)

`FalsePositiveRateTest` is a Monte Carlo experiment: it draws thousands of synthetic A/A comparisons and counts false verdicts. The same technique gives **power**: draw A and B with a known difference and count how often the verdict finds it. Power is what decides whether a scenario can see the changes we care about; plan 1 measured false positives but not power, except for the single sensitivity check of note 0008. Section 3 does it.

### 2.3 Mann-Whitney U / Wilcoxon rank-sum

A rank test of whether one sample tends to be larger than the other.

- **Who uses it:** Go's `benchstat` uses the Mann-Whitney U-test by default, shows `~` when p > 0.05, and its maintainers note that the smallest p-value the test can reach depends only on the sample sizes [6][7]. Laaber et al. found that, with A and B on the same machine in random order, Wilcoxon rank-sum detected slowdowns of 5-10 % with as few as 5 instances, and smaller slowdowns than overlapping bootstrap intervals [8].
- **Here:** with 5 runs per side there are only 252 ways to split the 10 values, so the exact test is cheap (a full permutation test), and the smallest two-sided p-value is 2/252 ≈ 0.008. Its shift estimate (Hodges-Lehmann) comes with an exact interval. In our simulation it behaves almost exactly like the bootstrap rule (section 3), so switching gives nothing now; it is the natural tool if we ever need p-values (section 2.6).

### 2.4 Equivalence testing (TOST)

Two one-sided tests: to claim that two things are equivalent, show that the difference is significantly above −Δ and significantly below +Δ, where Δ is the smallest effect that matters [9][10]. It comes from clinical trials (bioequivalence, non-inferiority) [10].

- **Here:** our `no change` verdict (the whole interval inside ±threshold) is already an equivalence test in its confidence-interval form; the threshold is Δ. The usual TOST at α = 5 % corresponds to a **90 %** interval inside the bounds; we use a 95 % interval, which is stricter: a metric gets `no change` less often and `inconclusive` more often. This is worth stating in the design, not changing: a false `no change` would also be a false verdict.

### 2.5 Distribution tests: Anderson-Darling and Kolmogorov-Smirnov

The k-sample Anderson-Darling test (Scholz and Stephens) tests whether k samples come from the same distribution without assuming which one [11][12]; Kolmogorov-Smirnov does the same with less weight on the tails.

- **Applied to pooled ticks** they would detect any change in the shape of the tick distribution, including tail changes a percentile can miss, but pooled ticks are pseudoreplication (section 1): ruled out for verdicts.
- **Applied to per-run values** (5 per side) they have almost no power and add nothing over the comparison of medians.
- **Where they fit:** as diagnostics inside one run, where the question is not A against B but "did this run behave the same in its first and second half?" (warm-up, section 2.8). Even there, the ticks' correlation in time makes their p-values optimistic, so a changepoint method fits better.

### 2.6 Multiple comparisons: Holm (FWER) and Benjamini-Hochberg (FDR)

Judging many metrics multiplies the chances of a false verdict. Holm's procedure controls the chance of any false discovery (family-wise error rate); Benjamini-Hochberg controls the expected share of false discoveries among the verdicts (false discovery rate), which is less conservative [13][14][15].

- **Who does what:** Mozilla limits the problem by giving each test its own threshold and removing noisy tests (benchmarks note, [29][30]); `benchstat` reports a p-value per benchmark without correction [6].
- **Here:** both procedures need p-values (the Mann-Whitney test gives them) and both lower the power of each metric, which with 5 runs is already low (section 3). The user's decision of 2026-12-08 (each focused scenario judges only its own metrics) shrinks the family instead, and the relative threshold already removes most false verdicts (note 0007). A correction could make sense in full mode, with more runs and every metric judged.

### 2.7 Chi-square and G-tests

Tests on counts in categories: whether two sets of counts come from the same proportions.

- **For verdicts:** counts such as `ticks_over_budget` or `gc_full_collections` are already summarised per run; a chi-square on the counts pooled over runs would again be pseudoreplication.
- **Where they fit:** phase 2 of the design (behaviour verification), which compares what A and B *did*: how many entities of each type, which packet types were sent. With the expected counts small, the p-value should come from a Monte Carlo simulation rather than the chi-square approximation. Even then the unit is the run, so the test compares per-run proportions or uses a permutation over runs.

### 2.8 Changepoint analysis

Finds the points in a time series where its statistical properties change.

- **Who uses it:** Barrett et al. used changepoint analysis (the PELT algorithm) to decide automatically whether and when each benchmark run reached a steady state, and found that many never did [16][17] (the benchmarks note, [37]). MongoDB detects regressions across the history of its results with the E-divisive means algorithm, now the Apache Otava project; with it, the share of useful notifications rose from about 1 % to 67 % [18][19][20].
- **Here:** (1) the warm-up check planned for plan 2: run PELT on each run's per-second tick means (or per-second chunk throughput) and warn when a changepoint falls inside the measured window; with players the creature population keeps growing during the window (note 0009), which is exactly the case it catches. (2) Later, if results are kept across server versions, E-divisive on that history.

### 2.9 Random-effects models and hierarchical bootstrap

Kalibera and Jones model the levels of a benchmark experiment (builds, executions, iterations) as random effects and build effect-size intervals for the ratio of means from them [2][3]; Facebook's benchmarking of distributed services uses crossed random effects and bootstrapping in the same spirit [21]. A hierarchical bootstrap resamples runs and, within each, ticks.

- **Here:** it would use more of the information inside each run, but the dominant variance is between runs (note 0007 saw a 13 % drift between sessions), and the per-run summary already captures the within-run part. Not worth its complexity now.

## 3. Our own Monte Carlo experiments

Synthetic per-run values, normal with the given coefficient of variation (CV), 5 runs per side, 5 % threshold, 2,000-3,000 comparisons per cell (independent of `FalsePositiveRateTest`, other seeds). "Bootstrap rule" is plan 1's verdict rule; "Mann-Whitney rule" is an exact two-sided Mann-Whitney test at 5 % plus the same threshold on the difference of medians.

**Share of comparisons with a `likely` verdict:**

| CV | True effect | Bootstrap rule | Mann-Whitney rule |
|---|---|---|---|
| 1.5 % | none | 0.0 % | 0.0 % |
| 1.5 % | +6.6 % | 91.1 % | 91.1 % |
| 1.5 % | +10 % | 100 % | 100 % |
| 5 % | none | 2.2 % | 2.3 % |
| 5 % | +6.6 % | 31.8 % | 32.1 % |
| 5 % | +10 % | 64.8 % | 65.1 % |
| 8 % | none | 2.8 % | 2.8 % |
| 8 % | +6.6 % | 14.6 % | 14.6 % |
| 8 % | +10 % | 31.8 % | 32.0 % |

The two rules agree within 0.3 points everywhere: with 5 runs per side, the bootstrap of the median behaves as a rank test. Changing the test would not change the verdicts.

**Smallest effect found 80 % of the time** (Mann-Whitney rule, the same as the bootstrap rule here):

| CV of the metric | 5 runs per side | 7 runs per side |
|---|---|---|
| 1.5 % | about 6 % | about 6 % |
| 3 % | about 8 % | about 7 % |
| 5 % | about 12 % | about 9.5 % |
| 8 % | about 19 % | about 15 % |

What this says about the calibrated quick mode (note 0007): `generation_total_ms` (CV 1.0-1.8 %) reliably finds changes of about 6 % and up, which matches the +6.6 % found by the sensitivity check (note 0008); `tick_p95_ms` (CV 4.5-7.9 %) reliably finds only changes of about 12-19 % in quick mode. A metric's verdict is only as useful as this number, and the reports do not show it yet.

## 4. Summary

| Method | Used by | Fits here? | Where |
|---|---|---|---|
| Bootstrap interval of the difference of medians | Kalibera and Jones, Laaber et al. | Yes (in use) | Verdicts |
| Monte Carlo simulation | Our `FalsePositiveRateTest` | Yes; extend to power | Calibration notes |
| Mann-Whitney U, exact | `benchstat`, Laaber et al. | Equivalent to the bootstrap with 5 runs | If p-values are ever needed |
| Equivalence (TOST) | Clinical trials | Already our `no change`, at 95 % | Design text |
| Anderson-Darling, Kolmogorov-Smirnov | General | Not for verdicts (pseudoreplication) | Diagnostics at most |
| Holm, Benjamini-Hochberg | Statistics in general | Not now (power); maybe in full mode | Plan 3 |
| Chi-square, G-test with Monte Carlo p-values | General | Not for performance verdicts | Phase 2, behaviour verification |
| Changepoint (PELT; E-divisive) | Barrett et al.; MongoDB, Apache Otava | Yes | Warm-up check (plan 2); history of results (later) |
| Random effects, hierarchical bootstrap | Kalibera and Jones; Facebook | Not now | — |

## 5. Proposals (for the user to decide)

1. **Keep the bootstrap rule** for verdicts: with 5 runs it is equivalent to the test `benchstat` uses, and it is already calibrated.
2. **Power in every calibration:** each scenario's calibration note gives, per judged metric, the smallest effect found 80 % of the time, from its measured CV, by Monte Carlo; the report could show it next to each verdict.
3. **Warm-up check with changepoint analysis** (PELT, as Barrett et al.), rather than a plain comparison of the first and second half of the window.
4. **State in the design** that `no change` is an equivalence test at 95 %, and that verdicts rest on runs, never on pooled ticks.
5. **Record for later:** multiple-comparison corrections when full mode judges every metric (plan 3); chi-square with Monte Carlo p-values for behaviour verification (phase 2); E-divisive across server versions.

## Sources

1. Hurlbert, "Pseudoreplication and the Design of Ecological Field Experiments", Ecological Monographs 54(2), 1984. https://www.zoology.ubc.ca/~bio501/R/readings/hurlbert%201984%20ecol%20monogr%20-%20pseudoreplication.pdf
2. Kalibera, Jones, "Quantifying Performance Changes with Effect Size Confidence Intervals", University of Kent TR 4-12. https://arxiv.org/abs/2007.10899
3. Kalibera, Jones, "Rigorous Benchmarking in Reasonable Time", ISMM 2013. https://kar.kent.ac.uk/id/document/3127886
4. Hesterberg, "What Teachers Should Know about the Bootstrap: Resampling in the Undergraduate Statistics Curriculum". https://arxiv.org/abs/1411.5279
5. "Quantifying Uncertainty: All We Need is the Bootstrap?" (review of bootstrap interval studies). https://arxiv.org/abs/2403.20182
6. Go `benchstat` documentation. https://go.googlesource.com/perf/+/511bcb8b8934a096c44f7abf5184abceb3f2ca3f/cmd/benchstat
7. Go issue 19634 (Mann-Whitney p-value floor with small samples). https://golang.org/issue/19634
8. Laaber, Scheuner, Leitner, "Software Microbenchmarking in the Cloud. How Bad is it Really?", EMSE 2019. https://research.chalmers.se/publication/511491/file/511491_Fulltext.pdf and https://www.se.cs.uni-saarland.de/conferences/ASE/ase2019/details/ase-2019-Journal-First-Presentations/9/Software-Microbenchmarking-in-the-Cloud-How-Bad-is-it-Really-.html
9. Lakens, Caldwell, "Introduction to Equivalence Testing with TOSTER". https://cran.r-project.org/web/packages/TOSTER/vignettes/IntroductionToTOSTER.html
10. "Equivalence test", Wikipedia. https://en.wikipedia.org/wiki/Equivalence_test
11. SciPy, `scipy.stats.anderson_ksamp`. https://docs.scipy.org/doc/scipy/reference/generated/scipy.stats.anderson_ksamp.html
12. Kloppenborg, Borlik, "Anderson-Darling k-Sample Test" (Scholz and Stephens, JASA 1987). https://cloud.r-project.org/web/packages/cmstatr/vignettes/adktest.html
13. Benjamini, "Discovering the false discovery rate", JRSS B 72(4), 2010. https://www.stat.cmu.edu/~ryantibs/journalclub/benjamini_2010.pdf
14. "False discovery rate", Wikipedia. https://en.wikipedia.org/wiki/False_discovery_rate
15. "Towards Reliable Testing for Multiple Information Retrieval System Comparisons". https://arxiv.org/pdf/2501.03930
16. Barrett, Bolz-Tereick, Killick, Mount, Tratt, "Virtual Machine Warmup Blows Hot and Cold", OOPSLA 2017. https://arxiv.org/abs/1602.00602
17. Colyer, "Virtual machine warmup blows hot and cold" (summary). https://blog.acolyer.org/2017/11/07/virtual-machine-warmup-blows-hot-and-cold/
18. Daly, Brown, Ingo, O'Leary, Bradford, "The Use of Change Point Detection to Identify Software Performance Regressions in a Continuous Integration System", ICPE 2020. https://arxiv.org/abs/2003.00584
19. Daly et al., ICPE 2020 slides. https://icpe2020.spec.org/slides/Daly_Use.pdf
20. "Change point detection with Apache Otava (incubating)". https://arxiv.org/abs/2505.06758
21. "Design and Analysis of Benchmarking Experiments for Distributed Internet Services" (Facebook). https://research.facebook.com/file/5026186937408489/design-and-analysis-of-benchmarking-experiments-for-distributed-internet-services.pdf
