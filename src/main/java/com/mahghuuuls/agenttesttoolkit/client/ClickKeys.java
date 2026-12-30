package com.mahghuuuls.agenttesttoolkit.client;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

/**
 * The modifier keys a click on a button or a point holds: down while the screen handles the
 * click, so {@code GuiScreen.isShiftKeyDown()} and the like read them in its
 * {@code mouseClicked} or {@code actionPerformed}, and let go up after it, however it ends; and
 * what the game read of them while it handled the click, for the record's {@code keysSeen}.
 *
 * <p>The keys go up at the end rather than back to what they were, as a hover's do: Cleanroom's
 * window keeps a key down until something changes it, so a key put back down would stay down
 * with nobody pressing it.
 *
 * <p>On either route the keys also go up the moment another screen is about to open
 * ({@link #screenOpening}), what was read kept first. The game opens a screen, or closes one, in
 * the middle of the click when a button asks it to, and a key still down then would be read
 * where no click asked for it: the new screen's {@code initGui} would see it, and closing the
 * screen takes the game's focus back, which sets every key binding from the keyboard's state, so
 * a held Shift or Ctrl would leave sneaking or sprinting on with no key-up to end it.
 *
 * <p>Two routes. The direct click is one call into the screen's handlers, so {@link #during}
 * holds the keys around that call only. A queued click is handled by the game when it reads its
 * mouse queue, in the tick its press went in: the keys go down just before the press
 * ({@link #press}), are written again at each tick and frame start until the release (by
 * {@link RawHold}), are read at the end of the press's tick ({@link #pressHandled}), and go up
 * at the click's end ({@link #release}). A queued click that falls back to the direct route holds
 * them anew for the direct call, since each hold ends for good once released.
 *
 * <p>Client thread only.
 */
final class ClickKeys {

    /** The screen clicked, compared by identity with a screen about to open. */
    private final Object screen;
    /** A fresh hold of the keys each time one is needed. */
    private final Supplier<HeldModifiers> holds;
    /** Which of shift, ctrl, alt the game reads as held right now. */
    private final Supplier<String> reader;
    /** The hold under way, from the press or the direct call's start; null before either. */
    private HeldModifiers held;
    /** What the game read of the keys while it handled the click; null until read. */
    private String seen;
    /** Held across ticks, not for one call only. */
    private boolean queued;

    private ClickKeys(Object screen, Supplier<HeldModifiers> holds, Supplier<String> reader) {
        this.screen = screen;
        this.holds = holds;
        this.reader = reader;
    }

    /**
     * The keys of {@code shift,ctrl,alt} words for a click on this screen, in the game's own key
     * state; null for no words.
     */
    static ClickKeys of(String words, Object screen) {
        return of(words, screen, null, HeldModifiers::seen);
    }

    /**
     * The same in a given key state, read back the given way; for tests. The release mode, up at
     * the end, is chosen here for every caller.
     *
     * @param keys the key state; null for the game's own
     */
    static ClickKeys of(final String words, Object screen, final RawKeys keys, Supplier<String> reader) {
        if (words == null || words.isEmpty()) {
            return null;
        }
        return new ClickKeys(screen, () -> HeldModifiers.pressing(words, keys), reader);
    }

    /**
     * The direct route: the click's call with the keys down, and the keys let go up after it,
     * also when the call throws, or earlier when another screen is about to open during it. What
     * the game reads of them is taken just before they go up.
     */
    <T> T during(Callable<T> click) throws Exception {
        held = holds.get();
        seen = null;
        queued = false;
        held.hold();
        try {
            return click.call();
        } finally {
            try {
                pressHandled();
            } finally {
                release();
            }
        }
    }

    /** The queued route: the press is about to go into the queue, so the keys go down now. */
    void press() {
        queued = true;
        if (held == null) {
            held = holds.get();
            held.hold();
        }
    }

    /**
     * The screen has handled the press, or is about to give way to another: what the game reads
     * of the keys now, with nothing refilled since, is what the screen read. Only the first
     * reading of a hold counts.
     */
    void pressHandled() {
        if (held != null && seen == null) {
            seen = reader.get();
        }
    }

    /**
     * A screen is about to open, or the open one to close: unless it is the clicked screen, the
     * keys go up before the game changes screens, what the clicked screen read of them kept first.
     */
    void screenOpening(Object opening) {
        if (opening != screen) {
            pressHandled();
            release();
        }
    }

    /** The click ends, however: the keys go up; nothing when they never went down. */
    void release() {
        if (held != null) {
            held.release();
        }
    }

    /** {@code keysSeen} into the record once the keys were read; the asked keys are the caller's {@code keys}. */
    void putSeen(Map<String, String> fields) {
        if (seen != null) {
            fields.put("keysSeen", seen);
        }
        if (queued && held != null) {
            held.putFields(fields);
        }
    }
}
