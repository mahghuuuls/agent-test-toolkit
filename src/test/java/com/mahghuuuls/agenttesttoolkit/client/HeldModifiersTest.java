package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Modifier keys held across ticks and frames, as a hover and a queued click hold them: written into
 * a key state at the start, written again after the library refills that state, and put back as
 * they were at the end, never left down. Driven on LWJGL 2's own buffer form, in place of the
 * game's keyboard.
 */
class HeldModifiersTest {

    @Test
    @DisplayName("held keys go down, come back after a refill on rewrite, and are put back as they were on release")
    void holdRewriteRelease() {
        ByteBuffer buffer = ByteBuffer.allocate(256);
        buffer.put(Keyboard.KEY_LMENU, (byte) 1);
        HeldModifiers keys = new HeldModifiers(ModifierKeys.codes("shift,alt"), new RawKeys.Lwjgl2(buffer));
        assertTrue(keys.hold());
        assertTrue(keys.isHeld());
        assertEquals(1, buffer.get(Keyboard.KEY_LSHIFT));
        assertEquals(1, buffer.get(Keyboard.KEY_LMENU));

        // A frame refills the buffer from the real keyboard, where nothing is pressed.
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 0);
        buffer.put(Keyboard.KEY_LMENU, (byte) 0);
        RawHold.writeAll();
        assertEquals(1, buffer.get(Keyboard.KEY_LSHIFT), "written again");
        assertEquals(1, buffer.get(Keyboard.KEY_LMENU));

        keys.release();
        assertFalse(keys.isHeld());
        assertEquals(0, buffer.get(Keyboard.KEY_LSHIFT), "let go");
        assertEquals(1, buffer.get(Keyboard.KEY_LMENU), "a key down before the hold is put back down");
    }

    @Test
    @DisplayName("once released, a hold writes nothing again: a later rewrite or hold leaves the keys up")
    void releasedForGood() {
        ByteBuffer buffer = ByteBuffer.allocate(256);
        HeldModifiers keys = new HeldModifiers(ModifierKeys.codes("ctrl"), new RawKeys.Lwjgl2(buffer));
        keys.hold();
        assertEquals(1, buffer.get(Keyboard.KEY_LCONTROL));
        assertEquals(1, buffer.get(Keyboard.KEY_LMETA), "Ctrl holds the Command key too");
        keys.release();
        RawHold.writeAll();
        assertFalse(keys.hold(), "a hold that ended does not start again");
        assertEquals(0, buffer.get(Keyboard.KEY_LCONTROL));
        assertEquals(0, buffer.get(Keyboard.KEY_LMETA));
        keys.release();
        assertEquals(0, buffer.get(Keyboard.KEY_LCONTROL), "a second release changes nothing");
    }

    @Test
    @DisplayName("a long hold lets every key go up at its end, where a short one puts back a key that was down")
    void longHoldReleasesUp() {
        ByteBuffer buffer = ByteBuffer.allocate(256);
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 1);
        HeldModifiers longHold = new HeldModifiers(ModifierKeys.codes("shift"), new RawKeys.Lwjgl2(buffer), true);
        longHold.hold();
        longHold.release();
        assertEquals(0, buffer.get(Keyboard.KEY_LSHIFT), "up, though it was down before the hold");

        buffer.put(Keyboard.KEY_LSHIFT, (byte) 1);
        HeldModifiers shortHold = new HeldModifiers(ModifierKeys.codes("shift"), new RawKeys.Lwjgl2(buffer));
        shortHold.hold();
        shortHold.release();
        assertEquals(1, buffer.get(Keyboard.KEY_LSHIFT), "a short hold puts it back as it was");
        assertNull(HeldModifiers.pressing(""));
    }

    @Test
    @DisplayName("before a hold, a rewrite or release writes nothing; no words make no hold")
    void notHeldWritesNothing() {
        ByteBuffer buffer = ByteBuffer.allocate(256);
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 1);
        HeldModifiers keys = new HeldModifiers(ModifierKeys.codes("shift"), new RawKeys.Lwjgl2(buffer));
        keys.release();
        assertEquals(1, buffer.get(Keyboard.KEY_LSHIFT), "the person's own Shift is not let go");
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 0);
        RawHold.writeAll();
        assertEquals(0, buffer.get(Keyboard.KEY_LSHIFT));
        assertNull(HeldModifiers.of(""));
        assertNull(HeldModifiers.of(null));
    }
}
