package com.mahghuuuls.agenttesttoolkit.client.screen;

import java.util.Map;

/**
 * Whether a hover saw the tooltip it expected, from plain values. Pure, so every outcome is
 * tested without a game.
 *
 * <p>Only a tooltip drawn through Forge's tooltip drawing is seen. One drawn another way is not
 * seen, which is not the same as no tooltip, so a hover without an expected item never fails on
 * what it saw: the record says {@code tooltip=notObserved} and the reader decides.
 */
public final class HoverDecision {

    /** An item was expected and no tooltip was seen drawn. */
    public static final String REASON_NO_TOOLTIP = "noTooltip";
    /** The tooltip seen was another item's, or had no item when one was expected, or the other way round. */
    public static final String REASON_WRONG_ITEM = "wrongItem";
    /** {@code item=none}, and what a tooltip without an item reports as its item. */
    public static final String NO_ITEM = "none";
    /**
     * The longest wait past the hover's ticks for a first frame drawn with the pointer at the point.
     * A game that draws no frame for this long (a window kept from drawing) is decided on what it saw.
     */
    public static final int FRAME_WAIT_TICKS = 40;
    /** The hover was decided without a frame drawn at its point. */
    public static final String DETAIL_NO_FRAME = "noFrame";
    /** The pointer was let go while the hover's screen stayed, by no failure of the library: another step or a screen that was about to open. */
    public static final String DETAIL_POINTER_LET_GO = "pointerLetGo";
    /**
     * What every hover record says it watched: only a tooltip drawn through Forge's tooltip
     * drawing is seen, so a reader knows that {@code tooltip=notObserved} is not "no tooltip".
     */
    public static final String WATCHED = "forgeTooltipEvent";

    private HoverDecision() {
    }

    /**
     * Whether a hover whose ticks ran out waits on for a first frame drawn with the pointer at its
     * point: until then no tooltip could have been seen there.
     *
     * @param frames the frames drawn with the pointer at the point
     * @param waited the ticks already waited past the hover's ticks for such a frame
     */
    public static boolean waitsForFrame(int frames, int waited) {
        return frames < 1 && waited < FRAME_WAIT_TICKS;
    }

    /** The detail a hover is decided with: {@link #DETAIL_NO_FRAME} when no frame was drawn at its point; null otherwise. */
    public static String frameDetail(int frames) {
        return frames >= 1 ? null : DETAIL_NO_FRAME;
    }

    /**
     * Whether a hover asked to park the pointer parks it as it ends: only one that ran its course
     * and still holds the pointer on its own screen. One cut short by another step, or whose hold
     * a {@code pointer release} or a screen change already let go, gives the pointer back, so a
     * release is never undone by the hover it ended.
     */
    public static boolean parksAtEnd(boolean parkAsked, boolean cutShort, boolean stillHeld, boolean sameScreen) {
        return parkAsked && !cutShort && stillHeld && sameScreen;
    }

    /**
     * @param expected the expected item's id, {@link #NO_ITEM} for a tooltip without one, or empty
     *                 for no expectation
     * @param seen     a tooltip was drawn through Forge's tooltip drawing during the hover
     * @param observed the item of the last tooltip seen, {@link #NO_ITEM} for one without an item;
     *                 ignored when none was seen
     * @return null when the hover passes, otherwise {@link #REASON_NO_TOOLTIP} or {@link #REASON_WRONG_ITEM}
     */
    public static String decide(String expected, boolean seen, String observed) {
        if (expected == null || expected.isEmpty()) {
            return null;
        }
        if (!seen) {
            return REASON_NO_TOOLTIP;
        }
        return expected.equals(observed) ? null : REASON_WRONG_ITEM;
    }

    /**
     * What a hover that ran its course ends with: its result, its reason, and for a probe whether
     * what it saw matched the expected item.
     */
    public static final class Verdict {
        /** {@code done} or {@code failed}. */
        public final String result;
        /** Null, {@link #REASON_NO_TOOLTIP} or {@link #REASON_WRONG_ITEM}. */
        public final String reason;
        /** For a probe, whether what was seen matched; null for a hover that is no probe. */
        public final Boolean matched;

        private Verdict(String result, String reason, Boolean matched) {
            this.result = result;
            this.reason = reason;
            this.matched = matched;
        }
    }

    /**
     * Judges what a hover saw. A hover that is no probe fails on a mismatch, as {@link #decide}
     * says. A probe compares the same way but always ends {@code done}, so a waiting bundle goes
     * on, and says whether it matched instead: a probe exists to look at points that may hold
     * nothing. Only what was seen is judged here, so a probe still fails on a refusal that is not
     * about what was seen (no screen, a changed screen, a pointer that could not be written).
     *
     * @param probe the hover is a probe; then {@code expected} names an item or {@link #NO_ITEM}
     */
    public static Verdict judge(String expected, boolean seen, String observed, boolean probe) {
        String reason = decide(expected, seen, observed);
        if (probe) {
            return new Verdict("done", null, Boolean.valueOf(reason == null));
        }
        return new Verdict(reason == null ? "done" : "failed", reason, null);
    }

    /**
     * What every hover record and report says of how it judged: {@code watched} always, so
     * {@code tooltip=notObserved} is never read as no tooltip, and for a probe {@code probe=true}
     * with {@code matched} when it judged what it saw. A probe cut short, or refused, judged
     * nothing, so it names no match.
     *
     * @param matched the probe's verdict, from {@link #judge}; null when it judged nothing or is no probe
     */
    public static void putJudgedFields(Map<String, String> fields, boolean probe, Boolean matched) {
        if (probe) {
            fields.put("probe", "true");
            if (matched != null) {
                fields.put("matched", String.valueOf(matched.booleanValue()));
            }
        }
        fields.put("watched", WATCHED);
    }
}
