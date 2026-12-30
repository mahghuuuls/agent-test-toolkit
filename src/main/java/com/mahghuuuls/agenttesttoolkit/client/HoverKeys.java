package com.mahghuuuls.agenttesttoolkit.client;

/**
 * A hover's modifier keys: held from the hover's start to its end, and let go up early when the
 * hover's screen is no longer the open one, when a screen is about to open over it, or when focus
 * is lost, so no key stays down while another screen or the person has the keyboard.
 *
 * <p>Focus follows the rule of the held inputs: only a loss counts. A hover started while the
 * window had focus lets go when the window loses it; one started in a window in the back keeps its
 * keys, since that is how a test runs with the window behind others. {@code client focus lost}
 * lets go whenever it comes during the hover, as it ends every hold.
 *
 * <p>Client thread only.
 */
public final class HoverKeys {

    private final HeldModifiers keys;
    /** The screen the hover is over, compared by identity with the open one. */
    private final Object screen;
    /** The window had focus when the keys were first held. */
    private boolean focusedAtStart;
    /** How many times {@code client focus lost} had run when the keys were first held. */
    private int lossesAtStart;

    HoverKeys(HeldModifiers keys, Object screen) {
        this.keys = keys;
        this.screen = screen;
    }

    /** The keys of {@code shift,ctrl,alt} words over this screen; null for no words. */
    public static HoverKeys of(String words, Object screen) {
        HeldModifiers held = HeldModifiers.pressing(words);
        return held == null ? null : new HoverKeys(held, screen);
    }

    /**
     * Whether the keys are let go now.
     *
     * @param sameScreen      the hover's screen is still the open one
     * @param focusedAtStart  the window had focus when the keys were first held
     * @param focusedNow      the window has focus now, and no step took it
     * @param focusLostByStep {@code client focus lost} ran since the keys were first held
     */
    static boolean letsGo(boolean sameScreen, boolean focusedAtStart, boolean focusedNow, boolean focusLostByStep) {
        return !sameScreen || focusLostByStep || (focusedAtStart && !focusedNow);
    }

    /**
     * Holds the keys from now on, remembering whether the window has focus and how many focus
     * losses a step made so far; false when they cannot be held.
     *
     * @param focusLosses how many times {@code client focus lost} has run on this client
     */
    public boolean hold(boolean focusedNow, int focusLosses) {
        focusedAtStart = focusedNow;
        lossesAtStart = focusLosses;
        return keys.hold();
    }

    /**
     * A client tick or a frame is about to start: the keys stay held, or are let go for good by
     * {@link #letsGo}.
     *
     * @param openScreen  the screen open now
     * @param focusLosses how many times {@code client focus lost} has run on this client
     */
    public void keep(Object openScreen, boolean focusedNow, int focusLosses) {
        if (!keys.isHeld()) {
            return;
        }
        if (letsGo(openScreen == screen, focusedAtStart, focusedNow, focusLosses != lossesAtStart)) {
            keys.release();
        }
    }

    /** A screen is about to open: the keys are let go unless it is the hover's own screen. */
    public void screenOpening(Object opening) {
        if (opening != screen) {
            keys.release();
        }
    }

    /** The hover ends: the keys go up. */
    public void release() {
        keys.release();
    }

    /** What is known of the hold, into the hover's record. */
    public void putFields(java.util.Map<String, String> fields) {
        keys.putFields(fields);
    }

    public boolean isHeld() {
        return keys.isHeld();
    }
}
