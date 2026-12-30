package com.mahghuuuls.agenttesttoolkit.client.walk;

import com.mahghuuuls.agenttesttoolkit.walk.WalkRun.Press;

import java.util.function.IntPredicate;

/** The five keys of the owner's tour, as the key library numbers them. Pure. */
final class WalkKeys {

    static final String ARROWS = "arrows";
    static final String NUMPAD = "numpad";

    /** By meaning: start and next, back, good, wrong, stop. */
    private static final Press[] MEANINGS = {Press.NEXT, Press.BACK, Press.GOOD, Press.WRONG, Press.STOP};
    /** Right, left, up, down, End. */
    private static final int[] ARROW_CODES = {205, 203, 200, 208, 207};
    /** 6, 4, 8, 2, 5 on the number pad. */
    private static final int[] NUMPAD_CODES = {77, 75, 72, 80, 76};

    final String name;
    /** Another key binding has one of these keys too, so both things happen. */
    final boolean taken;
    private final int[] codes;

    private WalkKeys(String name, int[] codes, boolean taken) {
        this.name = name;
        this.codes = codes;
        this.taken = taken;
    }

    /**
     * @param asked the set the agent asked for; empty takes the arrows, or the number pad when only the
     *              arrows are in use
     */
    static WalkKeys choose(String asked, IntPredicate inUse) {
        boolean arrows = anyOf(ARROW_CODES, inUse);
        boolean numpad = anyOf(NUMPAD_CODES, inUse);
        boolean pad = NUMPAD.equals(asked) || asked.isEmpty() && arrows && !numpad;
        return pad ? new WalkKeys(NUMPAD, NUMPAD_CODES, numpad) : new WalkKeys(ARROWS, ARROW_CODES, arrows);
    }

    private static boolean anyOf(int[] codes, IntPredicate inUse) {
        for (int code : codes) {
            if (inUse.test(code)) {
                return true;
            }
        }
        return false;
    }

    /** What this key means; null for any other key. */
    Press meaning(int code) {
        for (int i = 0; i < codes.length; i++) {
            if (codes[i] == code) {
                return MEANINGS[i];
            }
        }
        return null;
    }
}
