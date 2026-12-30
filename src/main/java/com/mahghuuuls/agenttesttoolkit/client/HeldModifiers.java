package com.mahghuuuls.agenttesttoolkit.client;

/**
 * Shift, Ctrl or Alt read as held across several ticks and frames, for a step that lasts longer
 * than one call: a queued click from its press to its release, a hover for its whole length.
 *
 * <p>The keys are written into the keyboard library's own key state ({@link RawKeys}), which
 * every modifier check of the game and of mods reads. LWJGL 2 refills that state from the real
 * keyboard once per frame, so a step written once would lose its keys at the next frame:
 * {@link RawHold} writes them again at each client tick start and each frame start, before other
 * mods or the game read them.
 *
 * <p>{@link #release} ends the hold one of two ways. A short hold ({@link #of}) puts back what the
 * state said before it. A long one ({@link #pressing}) lets every key go up: Cleanroom's window
 * keeps a key down until something changes it, so a key the person let go during a long hold,
 * put back as it was before, would stay down with nobody pressing it; up is what a real release
 * ends with, and on LWJGL 2 the next frame reads a key still held by the person again anyway.
 *
 * <p>One hold per object: once released, it writes nothing again. Client thread only.
 */
public final class HeldModifiers {

    private final int[] codes;
    /** A test's key state; null for the game's own, through {@link RawKeys.Choice}. */
    private final RawKeys keys;
    /** Whether the release lets every key go up rather than putting back the state before the hold. */
    private final boolean upAtEnd;
    private boolean[] before;
    private boolean held;
    private boolean over;
    private RawHold hold;

    /** For tests: the keys held in a key state the test reads, put back as they were at the end. */
    HeldModifiers(int[] codes, RawKeys keys) {
        this(codes, keys, false);
    }

    /** For tests: the same, let go up at the end when {@code upAtEnd}. */
    HeldModifiers(int[] codes, RawKeys keys, boolean upAtEnd) {
        this.codes = codes.clone();
        this.keys = keys;
        this.upAtEnd = upAtEnd;
    }

    /**
     * The keys of {@code shift,ctrl,alt} words, held in the game's own key state for a short hold
     * and put back as they were at its end; null for no words, so a step without modifier keys
     * carries nothing.
     */
    public static HeldModifiers of(String words) {
        int[] codes = ModifierKeys.codes(words);
        return codes.length == 0 ? null : new HeldModifiers(codes, null, false);
    }

    /**
     * The same keys for a long hold, such as a hover's, let go up at its end; null for no words.
     */
    public static HeldModifiers pressing(String words) {
        return pressing(words, null);
    }

    /** The same in a given key state, null for the game's own; for a caller whose tests bring their own state. */
    static HeldModifiers pressing(String words, RawKeys keys) {
        int[] codes = ModifierKeys.codes(words);
        return codes.length == 0 ? null : new HeldModifiers(codes, keys, true);
    }

    /** Whether this game's key state can be written, so modifier keys can be held at all. */
    public static boolean available() {
        return ModifierKeys.available();
    }

    /** Which of shift, ctrl, alt the game reads as held right now, comma separated. */
    public static String seen() {
        return ModifierKeys.seen();
    }

    /**
     * Holds the keys from now on, keeping what the state said of each first. False, and nothing
     * written, when the state cannot be written or this hold already ended.
     */
    public boolean hold() {
        RawKeys state = keys != null ? keys : RawKeys.Choice.get();
        if (state == null || held || over) {
            return false;
        }
        before = new boolean[codes.length];
        for (int i = 0; i < codes.length; i++) {
            before[i] = state.isDown(codes[i]);
        }
        held = true;
        hold = RawHold.start(codes, keys);
        return true;
    }

    /** What is known of the hold, into a record; nothing when it never started. See {@link RawHold#putFields}. */
    public void putFields(java.util.Map<String, String> fields) {
        if (hold != null) {
            hold.putFields(fields);
        }
    }

    /**
     * Ends the hold, last key first: every key up for a long hold, each put back as it was before
     * for a short one; nothing when not held.
     */
    public void release() {
        if (!held) {
            return;
        }
        held = false;
        over = true;
        hold.end();
        for (int i = codes.length - 1; i >= 0; i--) {
            write(codes[i], !upAtEnd && before[i]);
        }
    }

    public boolean isHeld() {
        return held;
    }

    private void write(int code, boolean down) {
        if (keys != null) {
            keys.setDown(code, down);
        } else {
            // A write that fails stops the route; a key is still let go through the backend that set it.
            RawKeys.Choice.write(code, down);
        }
    }
}
