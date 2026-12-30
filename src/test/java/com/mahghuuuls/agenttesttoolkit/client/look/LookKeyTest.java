package com.mahghuuuls.agenttesttoolkit.client.look;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Which key marks what the person looks at. */
class LookKeyTest {

    private static final int F9 = 67;
    private static final int F7 = 65;

    private static int code(String name) {
        return "F9".equals(name) ? F9 : "F7".equals(name) ? F7 : 0;
    }

    private static LookKey choose(int controls, String setting, boolean prepared) {
        return LookKey.choose(controls, setting, prepared, LookKeyTest::code, code -> null);
    }

    @Test
    @DisplayName("auto is F9 in a game prepared for requests, and no key in any other")
    void auto() {
        assertEquals(F9, choose(0, "auto", true).code);
        assertEquals(0, choose(0, "auto", false).code);
        assertNull(choose(0, "auto", false).reason, "nothing was asked, so nothing is said");
    }

    @Test
    @DisplayName("a key's name works in any game and any case; none and nothing are no key")
    void named() {
        assertEquals(F7, choose(0, "F7", false).code);
        assertEquals(F7, choose(0, " f7 ", true).code);
        assertEquals(0, choose(0, "none", true).code);
        assertEquals(0, choose(0, "", true).code);
    }

    @Test
    @DisplayName("a key under Controls is the only one")
    void controls() {
        assertEquals(0, choose(30, "auto", true).code);
        assertEquals(0, choose(30, "F7", true).code);
        assertEquals(0, choose(-98, "auto", true).code, "a mouse button counts too");
        assertNull(choose(30, "auto", true).reason);
    }

    @Test
    @DisplayName("a key that another binding has is not taken, and the choice says whose it is")
    void inUse() {
        LookKey choice = LookKey.choose(0, "auto", true, LookKeyTest::code, code -> code == F9 ? "key.other" : null);
        assertEquals(0, choice.code);
        assertEquals("keyInUse", choice.reason);
        assertEquals("key.other", choice.usedBy);
        assertEquals("F9", choice.name);
    }

    @Test
    @DisplayName("a name that is no key is said")
    void unknown() {
        assertEquals("unknownKey", choose(0, "F99", true).reason);
        assertEquals(0, choose(0, "F99", true).code);
    }
}
