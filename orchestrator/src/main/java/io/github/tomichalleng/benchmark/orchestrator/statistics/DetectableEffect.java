package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Percentiles;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * The smallest relative effect that the verdict rule would find, given the noise of a comparison.
 *
 * <p>It is a Monte Carlo estimate (docs/research/statistics-for-benchmark-comparisons.md, section 3):
 * many simulated comparisons with normal noise, whose coefficient of variation is the pooled one
 * of the real runs, are judged by the real {@link Bootstrap} and {@link Judge}. The result is the
 * smallest effect, in steps of 0.5 %, that is found as an improvement in at least {@code power}
 * of them. It is approximate: real noise is not always normal.
 *
 * <p>The bootstrap interval of the difference of medians moves and scales with the data: for
 * {@code a = 1 + cv·za} and {@code b = 1 + e + cv·zb}, the interval is {@code e + cv·(interval of za, zb)},
 * because the resampled positions do not depend on the values. So each simulated comparison is
 * bootstrapped once, for unit noise, and reused for every coefficient of variation and effect.
 */
public final class DetectableEffect {

    private static final double STEP = 0.005;
    private static final double LARGEST = 1.0;

    private final Bootstrap bootstrap;
    private final long seed;
    private final int draws;
    /** Per number of runs: for each draw, {median of za, lower, estimate, upper} for unit noise. */
    private final Map<Integer, double[][]> unitDraws = new HashMap<>();

    public DetectableEffect(Bootstrap bootstrap, long seed, int draws) {
        this.bootstrap = bootstrap;
        this.seed = seed;
        this.draws = draws;
    }

    /**
     * @return the smallest relative effect found with at least {@code power} probability, from
     *         {@code relativeThreshold} up to 100 %; {@link Double#POSITIVE_INFINITY} if none is;
     *         {@link Double#NaN} if the values have a mean of zero or fewer than two runs per side,
     *         where a relative effect has no meaning
     */
    public double smallest(double[] a, double[] b, double relativeThreshold, double power) {
        double cv = pooledCoefficientOfVariation(a, b);
        if (Double.isNaN(cv)) {
            return Double.NaN;
        }
        double[][] unit = unitDraws.computeIfAbsent(a.length, this::bootstrapUnitDraws);
        for (int step = 0; ; step++) {
            double effect = relativeThreshold + step * STEP;
            if (effect > LARGEST + 1e-9) {
                return Double.POSITIVE_INFINITY;
            }
            if (detectedShare(unit, cv, effect, relativeThreshold) >= power) {
                return effect;
            }
        }
    }

    private static double detectedShare(double[][] unit, double cv, double effect, double relativeThreshold) {
        int found = 0;
        for (double[] draw : unit) {
            double medianA = 1 + cv * draw[0];
            var interval = new Interval(effect + cv * draw[2], effect + cv * draw[1], effect + cv * draw[3]);
            Verdict verdict = Judge.decide(interval, medianA, Direction.HIGHER_IS_BETTER, relativeThreshold, false);
            if (verdict == Verdict.IMPROVEMENT) {
                found++;
            }
        }
        return (double) found / unit.length;
    }

    private double[][] bootstrapUnitDraws(int runs) {
        SplittableRandom random = new SplittableRandom(seed);
        double[][] result = new double[draws][];
        double[] za = new double[runs];
        double[] zb = new double[runs];
        for (int i = 0; i < draws; i++) {
            fillNormal(za, random);
            fillNormal(zb, random);
            Interval interval = bootstrap.differenceOfMedians(za, zb);
            result[i] = new double[] {Percentiles.median(za), interval.lower(), interval.estimate(), interval.upper()};
        }
        return result;
    }

    /** Standard normal values (Box-Muller), so the result does not depend on the JDK's generator. */
    private static void fillNormal(double[] target, SplittableRandom random) {
        for (int i = 0; i < target.length; i++) {
            double u1 = 1 - random.nextDouble(); // in (0, 1]
            double u2 = random.nextDouble();
            target[i] = Math.sqrt(-2 * Math.log(u1)) * Math.cos(2 * Math.PI * u2);
        }
    }

    /** The pooled standard deviation over the mean of all values; NaN when it has no meaning. */
    private static double pooledCoefficientOfVariation(double[] a, double[] b) {
        if (a.length < 2 || b.length < 2) {
            return Double.NaN;
        }
        double mean = (sum(a) + sum(b)) / (a.length + b.length);
        if (mean == 0) {
            return Double.NaN;
        }
        double squares = squaredDeviations(a) + squaredDeviations(b);
        double pooledSd = Math.sqrt(squares / (a.length + b.length - 2));
        return pooledSd / Math.abs(mean);
    }

    private static double sum(double[] values) {
        double total = 0;
        for (double v : values) {
            total += v;
        }
        return total;
    }

    private static double squaredDeviations(double[] values) {
        double mean = sum(values) / values.length;
        double total = 0;
        for (double v : values) {
            total += (v - mean) * (v - mean);
        }
        return total;
    }
}
