package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.Direction;

/**
 * Turns the interval of B − A for one metric into a {@link Verdict}.
 *
 * <p>The interval is first converted to a relative "gain": positive means B is
 * better than A, whatever the metric's direction. Then:
 * <ol>
 *   <li>the whole interval above zero and a gain of at least the threshold → improvement;</li>
 *   <li>the whole interval below zero and a loss of at least the threshold → regression;</li>
 *   <li>the whole interval inside ±threshold → no change;</li>
 *   <li>anything else → inconclusive.</li>
 * </ol>
 * In quick mode, improvements and regressions are only "likely".
 */
public final class Judge {

    private Judge() {
    }

    public static Verdict decide(Interval ci, double medianA, Direction direction,
            double relativeThreshold, boolean quickMode) {
        double sign = direction == Direction.HIGHER_IS_BETTER ? 1 : -1;

        if (medianA == 0) {
            // A relative change cannot be computed: use the absolute difference, with no threshold.
            if (ci.lower() == 0 && ci.upper() == 0) {
                return Verdict.NO_CHANGE;
            }
            return byIntervalSign(sign * ci.lower(), sign * ci.upper(), quickMode);
        }

        double scale = Math.abs(medianA);
        double gain = sign * ci.estimate() / scale;
        double end1 = sign * ci.lower() / scale;
        double end2 = sign * ci.upper() / scale;
        double gainLow = Math.min(end1, end2);
        double gainHigh = Math.max(end1, end2);

        if (gainLow > 0 && gain >= relativeThreshold) {
            return improvement(quickMode);
        }
        if (gainHigh < 0 && gain <= -relativeThreshold) {
            return regression(quickMode);
        }
        if (-relativeThreshold <= gainLow && gainHigh <= relativeThreshold) {
            return Verdict.NO_CHANGE;
        }
        return Verdict.INCONCLUSIVE;
    }

    private static Verdict byIntervalSign(double end1, double end2, boolean quickMode) {
        if (Math.min(end1, end2) > 0) {
            return improvement(quickMode);
        }
        if (Math.max(end1, end2) < 0) {
            return regression(quickMode);
        }
        return Verdict.INCONCLUSIVE;
    }

    private static Verdict improvement(boolean quickMode) {
        return quickMode ? Verdict.LIKELY_IMPROVEMENT : Verdict.IMPROVEMENT;
    }

    private static Verdict regression(boolean quickMode) {
        return quickMode ? Verdict.LIKELY_REGRESSION : Verdict.REGRESSION;
    }
}
