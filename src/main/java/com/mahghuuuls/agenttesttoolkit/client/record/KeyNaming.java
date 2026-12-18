package com.mahghuuuls.agenttesttoolkit.client.record;

import org.lwjgl.input.Keyboard;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Whether a recording may name a key. What a person types in a chat, on a sign or in a search
 * field must never reach a log, so behind a screen only keys that type nothing are named, and
 * everything else is {@link #TYPED}. A key let go in the world after it was typed in a screen is
 * not named either: a release names its key only when its press was named and no
 * screen took the release. Pure.
 */
final class KeyNaming {

    static final String TYPED = "typed";

    /** The keys that type no character. */
    static final Set<Integer> SHOWN_IN_SCREEN = Collections.unmodifiableSet(new HashSet<Integer>(Arrays.asList(
            Keyboard.KEY_ESCAPE, Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER, Keyboard.KEY_TAB, Keyboard.KEY_BACK,
            Keyboard.KEY_DELETE, Keyboard.KEY_INSERT, Keyboard.KEY_HOME, Keyboard.KEY_END, Keyboard.KEY_PRIOR,
            Keyboard.KEY_NEXT, Keyboard.KEY_UP, Keyboard.KEY_DOWN, Keyboard.KEY_LEFT, Keyboard.KEY_RIGHT,
            Keyboard.KEY_F1, Keyboard.KEY_F2, Keyboard.KEY_F3, Keyboard.KEY_F4, Keyboard.KEY_F5, Keyboard.KEY_F6,
            Keyboard.KEY_F7, Keyboard.KEY_F8, Keyboard.KEY_F9, Keyboard.KEY_F10, Keyboard.KEY_F11, Keyboard.KEY_F12,
            Keyboard.KEY_F13, Keyboard.KEY_F14, Keyboard.KEY_F15, Keyboard.KEY_F16, Keyboard.KEY_F17,
            Keyboard.KEY_F18, Keyboard.KEY_F19,
            Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT, Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL,
            Keyboard.KEY_LMENU, Keyboard.KEY_RMENU, Keyboard.KEY_LMETA, Keyboard.KEY_RMETA)));

    /** The keys whose press was named and whose release has not come yet. */
    private final Set<Integer> named = new HashSet<Integer>();

    /**
     * Whether this event may name its key. Called once for each key event, in the order the game
     * read them.
     *
     * @param keyCode the game's key code; 0 for an event that carries only a character
     * @param hidden  a screen took this event, or may have
     */
    boolean shows(int keyCode, boolean down, boolean hidden) {
        if (keyCode <= 0) {
            return false;
        }
        boolean wasNamed = down ? named.contains(keyCode) : named.remove(keyCode);
        if (SHOWN_IN_SCREEN.contains(keyCode)) {
            return true;
        }
        if (!down) {
            return wasNamed && !hidden;
        }
        if (hidden) {
            // Typed now, so its release is no longer that of the press named before.
            named.remove(keyCode);
            return false;
        }
        named.add(keyCode);
        return true;
    }
}
