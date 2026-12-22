package com.mahghuuuls.agenttesttoolkit.client.record;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The order of one tick's input events, and that nothing a person types is named. */
class InputLineTest {

    private static final long MS = 1000000L;

    private final InputLine line = new InputLine();
    private final KeyNaming naming = new KeyNaming();

    private void key(int code, boolean down, long ms, boolean inScreen) {
        line.key(code, name(code), down, "key.b" + code, ms * MS, false, ms, inScreen);
    }

    /** The library's names of the keys used here; the library itself is not there in a test. */
    private static String name(int code) {
        switch (code) {
            case Keyboard.KEY_W:
                return "W";
            case Keyboard.KEY_T:
                return "T";
            case Keyboard.KEY_J:
                return "J";
            case Keyboard.KEY_7:
                return "7";
            case Keyboard.KEY_RETURN:
                return "RETURN";
            case Keyboard.KEY_ESCAPE:
                return "ESCAPE";
            default:
                return "secret" + code;
        }
    }

    private void move(int dx, int dy, long ms) {
        line.move(dx, dy, ms * MS, false, ms, false);
    }

    private InputLine.Text end(boolean before, boolean after) {
        return line.end(naming, before, after);
    }

    @Test
    @DisplayName("a key held around a flick: the movement is between the press and the release, by their times")
    void byTime() {
        // The game reads the mouse first, then the keys.
        move(3, 1, 1);
        move(40, -2, 6);
        move(60, 0, 7);
        line.button(0, true, "key.attack", 8 * MS, false, 8, false);
        key(Keyboard.KEY_W, true, 5, false);
        key(Keyboard.KEY_W, false, 9, false);
        InputLine.Text text = end(false, false);
        assertEquals("1.00 move 3 1; 5.00 press W key.b17; 7.00 move 100 -2; 8.00 press mouse0 key.attack; "
                + "9.00 release W key.b17", text.events);
        assertEquals("known", text.order);
        assertEquals(0, text.omitted);
        assertTrue(line.isEmpty(), "the next tick starts empty");
    }

    @Test
    @DisplayName("equal times of a key and the mouse, or two clocks, are ambiguous; equal times of one queue are not")
    void ambiguous() {
        move(1, 0, 5);
        key(Keyboard.KEY_W, true, 5, false);
        InputLine.Text equal = end(false, false);
        assertEquals("ambiguous", equal.order);
        assertEquals("5.00 move 1 0; 5.00 press W key.b17", equal.events);

        line.button(0, true, "", 5 * MS, false, 5, false);
        line.button(0, false, "", 5 * MS, false, 5, false);
        assertEquals("known", end(false, false).order, "the queue itself gives their order");

        // The library's clock stands at 900, the toolkit's at 3: not comparable, so as the game read them.
        line.move(1, 0, 900 * MS, false, 2, false);
        line.key(Keyboard.KEY_W, "W", true, "key.forward", 3 * MS, true, 3, false);
        InputLine.Text clocks = end(false, false);
        assertEquals("ambiguous", clocks.order);
        assertEquals("2.00 move 1 0; 3.00 toolkit press W key.forward", clocks.events);

        line.button(0, true, "", 4 * MS, true, 4, false);
        line.key(Keyboard.KEY_W, "W", true, "", 3 * MS, true, 3, false);
        InputLine.Text own = end(false, false);
        assertEquals("known", own.order, "both are the toolkit's");
        assertEquals("3.00 toolkit press W; 4.00 toolkit press mouse0", own.events);
    }

    @Test
    @DisplayName("a binding without a key that the toolkit pressed is named, also when a screen opens: no person typed it")
    void bindingWithoutKey() {
        line.unboundKey(true, "key.mod.wheel", 3 * MS, 3, false);
        key(Keyboard.KEY_T, true, 4, false);
        line.unboundKey(false, "key.mod.wheel", 5 * MS, 5, true);
        key(Keyboard.KEY_J, true, 6, true);
        assertEquals("3.00 toolkit press key.mod.wheel; 4.00 press typed; 5.00 toolkit release key.mod.wheel; 6.00 press typed",
                end(false, true).events);
    }

    @Test
    @DisplayName("a library clock below zero still sorts")
    void negativeClock() {
        line.move(1, 0, -4 * MS, false, 1, false);
        line.key(Keyboard.KEY_W, "W", true, "", -5 * MS, false, 0, false);
        assertEquals("0.00 press W; 1.00 move 1 0", end(false, false).events);
    }

    @Test
    @DisplayName("at most 64 events are listed; the rest are counted")
    void limit() {
        for (int i = 0; i < 70; i++) {
            line.button(0, i % 2 == 0, "", i * MS, false, i, false);
        }
        InputLine.Text text = end(false, false);
        assertEquals(64, text.events.split("; ").length);
        assertEquals(6, text.omitted);
    }

    @Test
    @DisplayName("behind a screen only keys that type nothing are named, without a binding")
    void inScreen() {
        key(Keyboard.KEY_H, true, 1, true);
        key(Keyboard.KEY_H, false, 2, true);
        key(Keyboard.KEY_7, true, 3, true);
        key(Keyboard.KEY_RETURN, true, 4, true);
        line.button(0, true, "key.attack", 5 * MS, false, 5, true);
        assertEquals("1.00 press typed; 2.00 release typed; 3.00 press typed; 4.00 press RETURN; 5.00 press mouse0",
                end(true, true).events);
    }

    @Test
    @DisplayName("in the tick that opens a screen keys are named up to the first press, and none after it")
    void openingTick() {
        key(Keyboard.KEY_W, true, 0, false);
        assertEquals("0.00 press W key.b17", end(false, false).events);
        key(Keyboard.KEY_J, true, 0, false);
        end(false, false);
        key(Keyboard.KEY_J, false, 1, false);
        key(Keyboard.KEY_T, true, 1, false);
        key(Keyboard.KEY_H, true, 2, false);
        key(Keyboard.KEY_W, false, 3, false);
        key(Keyboard.KEY_E, true, 4, false);
        assertEquals("1.00 release J key.b36; 1.00 press T key.b20; 2.00 press typed; 3.00 release typed; "
                + "4.00 press typed", end(false, true).events);
        key(Keyboard.KEY_T, false, 5, true);
        assertEquals("5.00 release typed", end(true, true).events, "pressed in the world, let go in the screen");
    }

    @Test
    @DisplayName("a tick that began with a screen names no key the world still read, not even the first")
    void beganWithScreen() {
        line.screenSeen();
        key(Keyboard.KEY_H, true, 1, false);
        assertEquals("1.00 press typed", end(true, false).events);
        key(Keyboard.KEY_J, true, 2, false);
        assertEquals("2.00 press typed", end(true, true).events);
    }

    @Test
    @DisplayName("each key event says whether it was named, by which its click is written or not")
    void namedKeys() {
        // Use on R with a book in hand: the press opens the book in the same tick and is still a click.
        key(Keyboard.KEY_R, true, 1, false);
        assertEquals(0, line.lastKey());
        key(Keyboard.KEY_R, false, 2, false);
        key(Keyboard.KEY_R, true, 3, false);
        assertEquals(2, line.lastKey());
        assertArrayEquals(new boolean[] {true, false, false}, end(false, true).keyNamed);
    }

    @Test
    @DisplayName("a screen opened and closed inside one tick hides what it may have taken")
    void openedAndClosed() {
        key(Keyboard.KEY_ESCAPE, true, 1, false);
        line.screenSeen();
        key(Keyboard.KEY_H, true, 2, false);
        assertEquals("1.00 press ESCAPE key.b1; 2.00 press typed", end(false, false).events);
        key(Keyboard.KEY_J, true, 3, false);
        assertEquals("3.00 press J key.b36", end(false, false).events, "the next tick is free again");
    }

    @Test
    @DisplayName("a key typed in a screen and let go in the world is not named; pressed again it is")
    void letGoAfterScreen() {
        key(Keyboard.KEY_7, true, 1, true);
        end(true, false);
        key(Keyboard.KEY_7, false, 2, false);
        assertEquals("2.00 release typed", end(false, false).events);
        key(Keyboard.KEY_7, true, 3, false);
        key(Keyboard.KEY_7, false, 4, false);
        assertEquals("3.00 press 7 key.b8; 4.00 release 7 key.b8", end(false, false).events);
    }

    @Test
    @DisplayName("a key named in the world, typed in a screen and let go after it is not named at its release")
    void namedThenTyped() {
        key(Keyboard.KEY_W, true, 1, false);
        end(false, false);
        key(Keyboard.KEY_W, true, 2, true);
        end(true, true);
        key(Keyboard.KEY_W, false, 3, false);
        assertEquals("3.00 release typed", end(false, false).events);
    }

    @Test
    @DisplayName("the naming rule for every key code: 42 keys behind a screen, all but 0 in the world")
    void everyCode() {
        int shown = 0;
        for (int code = 0; code < Keyboard.KEYBOARD_SIZE; code++) {
            KeyNaming fresh = new KeyNaming();
            boolean inScreen = fresh.shows(code, true, true);
            assertEquals(KeyNaming.SHOWN_IN_SCREEN.contains(code), inScreen, "code " + code);
            assertEquals(code != 0, new KeyNaming().shows(code, true, false), "code " + code);
            assertFalse(!inScreen && fresh.shows(code, false, false), "its release, code " + code);
            shown += inScreen ? 1 : 0;
        }
        assertEquals(42, shown);
        for (int code : new int[] {Keyboard.KEY_A, Keyboard.KEY_0, Keyboard.KEY_SPACE, Keyboard.KEY_NUMPAD5,
                Keyboard.KEY_DECIMAL, Keyboard.KEY_SLASH, Keyboard.KEY_SUBTRACT, Keyboard.KEY_AT, Keyboard.KEY_YEN}) {
            assertFalse(KeyNaming.SHOWN_IN_SCREEN.contains(code), "types a character: " + code);
        }
    }

    @Test
    @DisplayName("the library's clock is tied at its first event, the toolkit's is the system's")
    void clock() {
        EventClock clock = new EventClock(1000 * MS);
        assertEquals(5.0, clock.millis(1005 * MS, true, 1006 * MS), 1e-9);
        assertEquals(20.0, clock.millis(77 * MS, false, 1020 * MS), 1e-9);
        assertEquals(23.0, clock.millis(80 * MS, false, 1099 * MS), 1e-9, "exact within the library's clock");
        assertEquals(30.0, clock.millis(1030 * MS, true, 1031 * MS), 1e-9);
    }
}
