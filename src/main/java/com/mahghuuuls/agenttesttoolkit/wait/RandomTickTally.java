package com.mahghuuuls.agenttesttoolkit.wait;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What one watch of a world-time wait found over its checks, and the {@code WORLD_TICKS} fields it
 * gives at the end: how many checks ran, how many found some chunk without random ticks, and the
 * worst of those, the one with the most chunks off, with why and where.
 *
 * <p>Free of game types, so the choice of the worst check, the order of the reasons and the
 * record's field names are tested: renaming a field or reversing the order fails a test.
 */
public final class RandomTickTally {

    static final String AREA_ARENA = "arena";
    static final String AREA_OPERATOR = "operator";

    private int checks;
    private int offChecks;
    private int worstOff;
    private int worstChunks;
    private String worstReason;
    private String worstArea;
    private int worstDimension;

    /**
     * Counts one check of the area.
     *
     * @param off    how many of its chunks had no random ticks
     * @param reason the worst reason among those chunks, by {@link #worse}; read only when some were off
     */
    public void check(String area, int dimension, int chunks, int off, String reason) {
        checks++;
        if (off <= 0) {
            return;
        }
        offChecks++;
        // The first check with the most chunks off is kept: a later one as bad adds nothing new.
        if (off > worstOff) {
            worstOff = off;
            worstChunks = chunks;
            worstReason = reason;
            worstArea = area;
            worstDimension = dimension;
        }
    }

    /** Whether some check found a chunk without random ticks, so the wait's end writes a record. */
    public boolean anyOff() {
        return offChecks > 0;
    }

    /**
     * Of two reasons, the one a reader should see first. A spectator near the area is the likeliest
     * mistake and the easiest to fix, then a player who stands too far, then nobody at all.
     *
     * @param current the worst so far, or null for none yet
     */
    public static String worse(String current, String next) {
        if (current == null) {
            return next;
        }
        return rank(next) < rank(current) ? next : current;
    }

    /** The reason's place in {@link #worse}'s order: lower is shown first. */
    static int rank(String reason) {
        if (RandomTickRule.Verdict.SPECTATORS_ONLY.reason().equals(reason)) {
            return 0;
        }
        if (RandomTickRule.Verdict.PLAYERS_FAR.reason().equals(reason)) {
            return 1;
        }
        return 2;
    }

    /**
     * The record's fields after the run's own ({@code bundle}, {@code hash}), in their order: numbers
     * as {@link Integer}, words as {@link String}.
     *
     * @param step the run's step the wait belongs to
     * @param kind the wait's kind, such as {@code delayTicks} or {@code record}
     */
    public Map<String, Object> fields(int step, String kind) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        fields.put("step", step);
        fields.put("wait", kind);
        fields.put("randomTicks", "off");
        fields.put("reason", worstReason);
        fields.put("area", worstArea);
        fields.put("dimension", worstDimension);
        fields.put("chunksOff", worstOff);
        fields.put("chunks", worstChunks);
        fields.put("offChecks", offChecks);
        fields.put("checks", checks);
        return fields;
    }
}
