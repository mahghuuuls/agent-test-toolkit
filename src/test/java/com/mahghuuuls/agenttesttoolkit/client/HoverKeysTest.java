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
 * A hover's modifier keys: kept down for the hover, let go up when its screen goes, when another
 * screen opens, when focus the window had at the start is lost, or when {@code client focus lost}
 * runs; a hover started in a window in the back keeps them, as a held input does. Driven on
 * LWJGL 2's own buffer form, in place of the game's keyboard.
 */
class HoverKeysTest {

    private final Object screen = new Object();
    private final Object other = new Object();
    private final ByteBuffer buffer = ByteBuffer.allocate(256);

    private HoverKeys shift() {
        return new HoverKeys(new HeldModifiers(ModifierKeys.codes("shift"), new RawKeys.Lwjgl2(buffer), true), screen);
    }

    private int shiftState() {
        return buffer.get(Keyboard.KEY_LSHIFT);
    }

    @Test
    @DisplayName("the release decision: only a loss of focus the hover started with, a focus-lost step or a gone screen")
    void decision() {
        assertFalse(HoverKeys.letsGo(true, true, true, false), "focused throughout");
        assertTrue(HoverKeys.letsGo(true, true, false, false), "focus it had at the start was lost");
        assertFalse(HoverKeys.letsGo(true, false, false, false), "started in a window in the back");
        assertTrue(HoverKeys.letsGo(true, false, false, true), "client focus lost came during the hover");
        assertTrue(HoverKeys.letsGo(false, true, true, false), "its screen is no longer the open one");
    }

    @Test
    @DisplayName("a hover started in a window in the back keeps its keys down through every tick and frame")
    void startedUnfocusedStaysHeld() {
        HoverKeys keys = shift();
        assertTrue(keys.hold(false, 0));
        for (int frame = 0; frame < 5; frame++) {
            buffer.put(Keyboard.KEY_LSHIFT, (byte) 0); // the library refills from the real keyboard
            RawHold.writeAll();
            keys.keep(screen, false, 0);
            assertEquals(1, shiftState(), "written again at frame " + frame);
        }
        assertTrue(keys.isHeld());
    }

    @Test
    @DisplayName("a hover started with focus lets its keys go up when the window loses it, and writes nothing after")
    void startedFocusedThenLost() {
        HoverKeys keys = shift();
        keys.hold(true, 0);
        keys.keep(screen, true, 0);
        assertEquals(1, shiftState());
        keys.keep(screen, false, 0);
        assertFalse(keys.isHeld());
        assertEquals(0, shiftState(), "let go");
        keys.keep(screen, true, 0);
        assertEquals(0, shiftState(), "focus coming back does not take them back");
    }

    @Test
    @DisplayName("client focus lost lets the keys go, also for a hover started in a window in the back")
    void focusLostStep() {
        HoverKeys keys = shift();
        keys.hold(false, 3);
        keys.keep(screen, false, 3);
        assertEquals(1, shiftState());
        keys.keep(screen, false, 4);
        assertFalse(keys.isHeld());
        assertEquals(0, shiftState());
    }

    @Test
    @DisplayName("the keys go when the hover's screen is no longer the open one")
    void screenGone() {
        HoverKeys keys = shift();
        keys.hold(true, 0);
        keys.keep(other, true, 0);
        assertFalse(keys.isHeld());
        assertEquals(0, shiftState());
    }

    @Test
    @DisplayName("a screen about to open lets the keys go; the hover's own screen opening again does not")
    void screenOpening() {
        HoverKeys keys = shift();
        keys.hold(true, 0);
        keys.screenOpening(screen);
        assertTrue(keys.isHeld(), "its own screen");
        assertEquals(1, shiftState());
        keys.screenOpening(other);
        assertFalse(keys.isHeld());
        assertEquals(0, shiftState());
        keys.keep(screen, true, 0);
        assertEquals(0, shiftState(), "nothing written after the release");
    }

    @Test
    @DisplayName("at the end a key the hover held goes up, even one that was down before it started")
    void releasedUp() {
        buffer.put(Keyboard.KEY_LSHIFT, (byte) 1); // the person held Shift when the hover started
        HoverKeys keys = shift();
        keys.hold(true, 0);
        keys.release();
        assertEquals(0, shiftState(), "up, not put back down: the person may have let it go meanwhile");
        assertNull(HoverKeys.of("", screen));
    }
}
