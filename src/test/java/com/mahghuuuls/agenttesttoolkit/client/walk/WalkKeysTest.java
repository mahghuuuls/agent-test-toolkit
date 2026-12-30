package com.mahghuuuls.agenttesttoolkit.client.walk;

import com.mahghuuuls.agenttesttoolkit.walk.WalkRun.Press;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which keys answer the owner's tour. */
class WalkKeysTest {

    @Test
    @DisplayName("the arrows, unless only they are in use")
    void choice() {
        assertEquals("arrows", WalkKeys.choose("", code -> false).name);
        WalkKeys pad = WalkKeys.choose("", code -> code == Keyboard.KEY_UP);
        assertEquals("numpad", pad.name);
        assertFalse(pad.taken);
        WalkKeys both = WalkKeys.choose("", code -> code == Keyboard.KEY_UP || code == Keyboard.KEY_NUMPAD5);
        assertEquals("arrows", both.name);
        assertTrue(both.taken, "said in the record");
    }

    @Test
    @DisplayName("the set the agent asks for is taken, and it is said when it is in use")
    void asked() {
        assertEquals("numpad", WalkKeys.choose("numpad", code -> false).name);
        WalkKeys arrows = WalkKeys.choose("arrows", code -> code == Keyboard.KEY_END);
        assertEquals("arrows", arrows.name);
        assertTrue(arrows.taken);
    }

    @Test
    @DisplayName("each key means what the panel says")
    void meanings() {
        WalkKeys arrows = WalkKeys.choose("arrows", code -> false);
        assertEquals(Press.GOOD, arrows.meaning(Keyboard.KEY_UP));
        assertEquals(Press.WRONG, arrows.meaning(Keyboard.KEY_DOWN));
        assertEquals(Press.NEXT, arrows.meaning(Keyboard.KEY_RIGHT));
        assertEquals(Press.BACK, arrows.meaning(Keyboard.KEY_LEFT));
        assertEquals(Press.STOP, arrows.meaning(Keyboard.KEY_END));
        assertNull(arrows.meaning(Keyboard.KEY_NUMPAD8));
        WalkKeys pad = WalkKeys.choose("numpad", code -> false);
        assertEquals(Press.GOOD, pad.meaning(Keyboard.KEY_NUMPAD8));
        assertEquals(Press.WRONG, pad.meaning(Keyboard.KEY_NUMPAD2));
        assertEquals(Press.NEXT, pad.meaning(Keyboard.KEY_NUMPAD6));
        assertEquals(Press.BACK, pad.meaning(Keyboard.KEY_NUMPAD4));
        assertEquals(Press.STOP, pad.meaning(Keyboard.KEY_NUMPAD5));
        assertNull(pad.meaning(Keyboard.KEY_UP));
    }
}
