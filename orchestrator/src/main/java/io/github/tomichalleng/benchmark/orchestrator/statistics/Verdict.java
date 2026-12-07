package io.github.tomichalleng.benchmark.orchestrator.statistics;

/** The conclusion for one metric, with the exact text used in the report. */
public enum Verdict {
    IMPROVEMENT("improvement"),
    REGRESSION("regression"),
    NO_CHANGE("no change"),
    INCONCLUSIVE("inconclusive"),
    LIKELY_IMPROVEMENT("likely improvement"),
    LIKELY_REGRESSION("likely regression"),
    MISSING_IN_A("missing in A"),
    MISSING_IN_B("missing in B");

    private final String text;

    Verdict(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
