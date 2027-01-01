package com.drehverschluss.lexiscope.codex;

import java.util.List;

/**
 * How much a player may know about a mob if that depends on kills. There are four parts, in this order. A list of kills has one to four numbers, if there are fewer
 * the last one also counts for the rest: {@code [1, 5]} shows the strength after one kill and everything else after five.
 */
public final class Steps {
    public static final int STRENGTH = 1, OWN_DROPS = 2, COMMON_ROWS = 3, RARE_ROWS = 4;
    /** Without steps, and for whoever may see everything. */
    public static final int EVERYTHING = RARE_ROWS;

    private Steps() {}

    /** Kills for one of the four parts. */
    public static int kills(List<Integer> steps, int part) {
        return steps.isEmpty() ? 0 : steps.get(Math.min(part, steps.size()) - 1);
    }

    /** How many of the parts are open. */
    public static int open(List<Integer> steps, int kills) {
        int open = 0;
        while (open < EVERYTHING && kills >= kills(steps, open + 1)) open++;
        return open;
    }

    /** The number that opens the last part. */
    public static int last(List<Integer> steps) {
        return kills(steps, EVERYTHING);
    }

    /** The next number that opens something, 0 if everything is open. */
    public static int next(List<Integer> steps, int kills) {
        return steps.stream().filter(step -> step > kills).findFirst().orElse(0);
    }
}
