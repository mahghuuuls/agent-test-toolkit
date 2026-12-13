package com.mahghuuuls.agenttesttoolkit.inspect;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/**
 * How an attribute's lower and upper limit are written.
 *
 * <p>The limits are what the attribute's own clamp makes of minus and plus infinity, so a cap
 * another mod raised, by any means, shows here. A record writes numbers with two decimals, which
 * would show {@code generic.maxHealth}'s lower limit (the smallest float above zero) as
 * {@code 0.00}, a limit it does not have, and no limit as {@code Infinity}. So an infinite limit is
 * written {@code none}, and a limit that is not zero but too small for two decimals is written in
 * full.
 *
 * <p>Pure, so the format is tested without the game.
 */
public final class AttributeLimits {

    /** What an infinite limit is written as: there is none on that side. */
    public static final String NONE = "none";

    /** Below this, a value that is not zero would round to {@code 0.00} or {@code -0.00}. */
    private static final double SMALLEST_TWO_DECIMALS = 0.005D;

    private AttributeLimits() {
    }

    /** One limit as a record writes it. */
    public static String format(double limit) {
        if (Double.isInfinite(limit)) {
            return NONE;
        }
        if (limit != 0.0D && Math.abs(limit) < SMALLEST_TWO_DECIMALS) {
            return Double.toString(limit);
        }
        return LogRecord.formatDecimal(limit);
    }

    /**
     * Whether the clamp limits the attribute at all: true when either limit is finite. Read from
     * the limits themselves rather than from the attribute's class, so a clamp another mod patched
     * counts as what it does.
     */
    public static boolean ranged(double min, double max) {
        return !Double.isInfinite(min) || !Double.isInfinite(max);
    }
}
