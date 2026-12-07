package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.Percentiles;
import java.util.SplittableRandom;

/**
 * Percentile bootstrap for the difference of medians between two samples.
 *
 * <p>It makes no assumption about the shape of the distribution: it builds
 * many "alternative" samples by drawing, with replacement, from the ones we
 * have, and looks at how much the difference of medians varies between them.
 */
public final class Bootstrap {

    private final int resamples;
    private final double level;
    private final long seed;

    /**
     * @param resamples how many alternative samples to draw, for example 10,000
     * @param level     confidence level, for example 0.95
     * @param seed      seed of the random generator, so the result is reproducible
     */
    public Bootstrap(int resamples, double level, long seed) {
        if (resamples < 1) {
            throw new IllegalArgumentException("resamples must be at least 1 (is " + resamples + ")");
        }
        if (!(level > 0 && level < 1)) {
            throw new IllegalArgumentException("level must be between 0 and 1, exclusive (is " + level + ")");
        }
        this.resamples = resamples;
        this.level = level;
        this.seed = seed;
    }

    /** Confidence interval of median(b) − median(a). */
    public Interval differenceOfMedians(double[] a, double[] b) {
        double estimate = Percentiles.median(b) - Percentiles.median(a);

        // A new generator on every call: the same inputs always give the same interval.
        SplittableRandom random = new SplittableRandom(seed);
        double[] differences = new double[resamples];
        double[] resampleA = new double[a.length];
        double[] resampleB = new double[b.length];
        for (int i = 0; i < resamples; i++) {
            drawWithReplacement(a, resampleA, random);
            drawWithReplacement(b, resampleB, random);
            differences[i] = Percentiles.median(resampleB) - Percentiles.median(resampleA);
        }

        double tail = (1 - level) / 2;
        double lower = Percentiles.nearestRank(differences, 100 * tail);
        double upper = Percentiles.nearestRank(differences, 100 * (1 - tail));
        return new Interval(estimate, lower, upper);
    }

    /** Fills {@code target} with values taken at random from {@code source}; a value can repeat. */
    private static void drawWithReplacement(double[] source, double[] target, SplittableRandom random) {
        for (int i = 0; i < target.length; i++) {
            target[i] = source[random.nextInt(source.length)];
        }
    }
}
