package com.mahghuuuls.agenttesttoolkit.client;

import org.lwjgl.input.Keyboard;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Keys held down in the keyboard library's own state across ticks, and what is known of it.
 *
 * <p>LWJGL 2 reads that state again from the real keyboard once a frame, after the drawing, so a
 * held key must be written again before anything reads it. The next thing a mod sees is the start
 * of the client tick, whose listeners run by priority and then in the order they were registered:
 * so {@link HeldKeyListener} writes every hold as the first of them. A step asks for a hold here and
 * never writes a key down itself.
 *
 * <p>Whoever starts a hold puts its keys as they must be when it ends; the hold only stops writing.
 * Client thread only.
 */
final class RawHold {

    private static final Set<RawHold> HELD = new LinkedHashSet<RawHold>();
    /** How many tick listeners of other mods run before the holds are written; null when nobody can say. */
    private static Supplier<String> before = () -> null;

    private final int[] codes;
    /** A test's key state; null for the game's own. */
    private final RawKeys keys;
    private final String listenersBefore;
    private int downTicks;

    private RawHold(int[] codes, RawKeys keys) {
        this.codes = codes.clone();
        this.keys = keys;
        this.listenersBefore = before.get();
    }

    static void listenersBefore(Supplier<String> count) {
        before = count;
    }

    /** The keys go down now, and are written at each tick's and frame's start until {@link #end}. */
    static RawHold start(int[] codes, RawKeys keys) {
        RawHold hold = new RawHold(codes, keys);
        HELD.add(hold);
        hold.write();
        return hold;
    }

    static void writeAll() {
        for (RawHold hold : HELD) {
            hold.write();
        }
    }

    /** After every listener of a tick's start: which holds still read as down. */
    static void readAll() {
        for (RawHold hold : HELD) {
            if (hold.readsDown()) {
                hold.downTicks++;
            }
        }
    }

    /** Whether a running hold has this key in the game's own state. */
    static boolean holds(int keyCode) {
        for (RawHold hold : HELD) {
            for (int code : hold.codes) {
                if (hold.keys == null && code == keyCode) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Writes nothing any more; false when it had ended before. */
    boolean end() {
        return HELD.remove(this);
    }

    /**
     * {@code downTicks}, the ticks at whose start the keys read as down after every mod had run,
     * and {@code listenersBefore}, the listeners that ran before the keys were written and so may
     * have read them as up.
     */
    void putFields(Map<String, String> fields) {
        fields.put("downTicks", String.valueOf(downTicks));
        if (listenersBefore != null) {
            fields.put("listenersBefore", listenersBefore);
        }
    }

    private void write() {
        for (int code : codes) {
            if (keys != null) {
                keys.setDown(code, true);
            } else {
                RawKeys.Choice.write(code, true);
            }
        }
    }

    private boolean readsDown() {
        for (int code : codes) {
            if (!(keys != null ? keys.isDown(code) : isKeyDown(code))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isKeyDown(int code) {
        try {
            return Keyboard.isKeyDown(code);
        } catch (RuntimeException noKeyboard) {
            return false;
        }
    }
}
