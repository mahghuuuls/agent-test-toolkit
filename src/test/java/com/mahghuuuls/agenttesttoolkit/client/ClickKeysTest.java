package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A button or point click's modifier keys, made by {@link ClickKeys#of} as the game's are but
 * driven on LWJGL 2's own key buffer in place of the game's keyboard: down while the click's call
 * runs and up right after it, also when the call throws or a screen opens or closes during it,
 * with what was read kept for {@code keysSeen}; and on the queued route down from the press,
 * written again after a refill, read once the press's tick ends, and up at the end or when
 * another screen opens. Always up at the end, never put back down.
 */
class ClickKeysTest {

    private static final Object SCREEN = new Object();

    private final ByteBuffer buffer = ByteBuffer.allocate(256);

    private boolean down(int code) {
        return buffer.get(code) != 0;
    }

    /** What the game reads as held, as {@code HeldModifiers.seen} reads it, from the test's buffer. */
    private String seen() {
        StringBuilder out = new StringBuilder();
        if (down(Keyboard.KEY_LSHIFT)) {
            out.append("shift");
        }
        if (down(Keyboard.KEY_LCONTROL)) {
            out.append(out.length() == 0 ? "" : ",").append("ctrl");
        }
        if (down(Keyboard.KEY_LMENU)) {
            out.append(out.length() == 0 ? "" : ",").append("alt");
        }
        return out.toString();
    }

    /** The keys as the click makes them, with its own choice of how they end, in the test's buffer. */
    private ClickKeys keys(String words) {
        return ClickKeys.of(words, SCREEN, new RawKeys.Lwjgl2(buffer), this::seen);
    }

    private static Map<String, String> seenField(ClickKeys keys) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        keys.putSeen(fields);
        return fields;
    }

    @Test
    @DisplayName("the direct click: keys down while the call runs, read then, and up after it")
    void directHoldAndRelease() throws Exception {
        ClickKeys keys = keys("shift,alt");
        final String[] inCall = new String[1];
        keys.during(() -> {
            inCall[0] = seen();
            return null;
        });
        assertEquals("shift,alt", inCall[0], "the screen's handler reads both keys");
        assertEquals("shift,alt", seenField(keys).get("keysSeen"));
        assertFalse(down(Keyboard.KEY_LSHIFT));
        assertFalse(down(Keyboard.KEY_LMENU));
    }

    @Test
    @DisplayName("the keys the click makes end up, not back as they were: a key the person held before is let go too")
    void endsUpNotPutBack() throws Exception {
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 1);
        ClickKeys direct = keys("shift");
        direct.during(() -> null);
        assertFalse(down(Keyboard.KEY_LSHIFT), "a put-back release would leave it down");

        buffer.put(Keyboard.KEY_LCONTROL, (byte) 1);
        ClickKeys queued = keys("ctrl");
        queued.press();
        queued.release();
        assertFalse(down(Keyboard.KEY_LCONTROL), "the queued route ends the same way");
    }

    @Test
    @DisplayName("a call that throws still lets the keys go up, and what it read is kept")
    void directThrows() {
        ClickKeys keys = keys("ctrl");
        IOException thrown = assertThrows(IOException.class, () -> keys.during(() -> {
            throw new IOException("handler failed");
        }));
        assertEquals("handler failed", thrown.getMessage());
        assertFalse(down(Keyboard.KEY_LCONTROL), "up after the failure");
        assertFalse(down(Keyboard.KEY_LMETA));
        assertEquals("ctrl", seenField(keys).get("keysSeen"), "read while still down");
    }

    @Test
    @DisplayName("the direct click: a screen the button opens or closes finds the keys up, the clicked screen's reading kept")
    void directScreenChange() throws Exception {
        ClickKeys keys = keys("shift");
        final boolean[] afterOwnScreen = new boolean[1];
        final boolean[] afterClose = new boolean[1];
        keys.during(() -> {
            keys.screenOpening(SCREEN);
            afterOwnScreen[0] = down(Keyboard.KEY_LSHIFT);
            // The button closes the screen: the game is about to open none and take its focus back.
            keys.screenOpening(null);
            afterClose[0] = down(Keyboard.KEY_LSHIFT);
            return null;
        });
        assertTrue(afterOwnScreen[0], "the clicked screen opening again keeps them");
        assertFalse(afterClose[0], "up before the game sets its key bindings from the keyboard");
        assertEquals("shift", seenField(keys).get("keysSeen"), "what the clicked screen read, not the state after");
        assertFalse(down(Keyboard.KEY_LSHIFT));

        ClickKeys opens = keys("alt");
        final boolean[] inNewScreen = new boolean[1];
        opens.during(() -> {
            opens.screenOpening(new Object());
            inNewScreen[0] = down(Keyboard.KEY_LMENU);
            return null;
        });
        assertFalse(inNewScreen[0], "a screen the button opens does not see the key in its initGui");
        assertEquals("alt", seenField(opens).get("keysSeen"));
    }

    @Test
    @DisplayName("each direct call holds anew, so a queued click that fell back still holds its keys for the direct call")
    void directAfterQueuedRelease() throws Exception {
        ClickKeys keys = keys("shift");
        keys.press();
        keys.release();
        assertFalse(down(Keyboard.KEY_LSHIFT));
        final boolean[] heldInCall = new boolean[1];
        keys.during(() -> {
            heldInCall[0] = down(Keyboard.KEY_LSHIFT);
            return null;
        });
        assertTrue(heldInCall[0]);
        assertFalse(down(Keyboard.KEY_LSHIFT));
    }

    @Test
    @DisplayName("the queued click: down at the press, written again after a refill, read once at the press's tick end, up at the end")
    void queuedHold() {
        ClickKeys keys = keys("shift");
        keys.pressHandled();
        assertNull(seenField(keys).get("keysSeen"), "nothing read before the press");
        RawHold.writeAll();
        assertFalse(down(Keyboard.KEY_LSHIFT), "nothing written before the press");

        keys.press();
        assertTrue(down(Keyboard.KEY_LSHIFT));
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 0);
        RawHold.writeAll();
        assertTrue(down(Keyboard.KEY_LSHIFT), "written again after the library refilled its state");
        keys.pressHandled();
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 0);
        keys.pressHandled();
        assertEquals("shift", seenField(keys).get("keysSeen"), "the first reading counts");

        keys.release();
        assertFalse(down(Keyboard.KEY_LSHIFT));
        RawHold.writeAll();
        assertFalse(down(Keyboard.KEY_LSHIFT), "a released hold writes nothing again");
    }

    @Test
    @DisplayName("the queued click: another screen opening lets the keys go up, keeping what was read; its own screen keeps them")
    void queuedScreenOpening() {
        ClickKeys keys = keys("alt");
        keys.press();
        keys.screenOpening(SCREEN);
        assertTrue(down(Keyboard.KEY_LMENU), "the clicked screen keeps them");
        assertNull(seenField(keys).get("keysSeen"));

        keys.screenOpening(new Object());
        assertFalse(down(Keyboard.KEY_LMENU), "up before the new screen reads a key");
        assertEquals("alt", seenField(keys).get("keysSeen"), "read before they went up");
        RawHold.writeAll();
        assertFalse(down(Keyboard.KEY_LMENU));
    }

    @Test
    @DisplayName("no words, no keys")
    void noWords() {
        assertNull(ClickKeys.of("", SCREEN));
        assertNull(ClickKeys.of(null, SCREEN));
    }
}
