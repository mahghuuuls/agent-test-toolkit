package com.mahghuuuls.agenttesttoolkit.client.mouse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MousePolicyTest {

    private static MousePolicy held() {
        MousePolicy policy = new MousePolicy();
        policy.taken(true);
        return policy;
    }

    @Test
    @DisplayName("only a person's click in the active window, in a world, with no screen, takes the mouse")
    void takes() {
        assertTrue(MousePolicy.takes(false, true, false, true));
        assertFalse(MousePolicy.takes(true, true, false, true), "a click the toolkit made");
        assertFalse(MousePolicy.takes(false, false, false, true), "no world");
        assertFalse(MousePolicy.takes(false, true, true, true), "a screen is open");
        assertFalse(MousePolicy.takes(false, true, false, false), "another window is in front");
    }

    @Test
    @DisplayName("a mouse nobody took is never let go, whatever opens or closes, and never turns the player")
    void freeMouse() {
        MousePolicy policy = new MousePolicy();
        for (int i = 0; i < 16; i++) {
            assertFalse(policy.giveBack((i & 1) == 0));
            assertFalse(policy.tick((i & 2) == 0, (i & 4) == 0, (i & 8) == 0));
            assertFalse(policy.turnsPlayer());
        }
    }

    @Test
    @DisplayName("a held mouse turns the player and is let go once when a screen opens")
    void screenOpens() {
        MousePolicy policy = held();
        assertTrue(policy.turnsPlayer());
        assertFalse(policy.tick(true, false, true), "play goes on");
        assertTrue(policy.giveBack(true));
        assertFalse(policy.turnsPlayer());
        assertFalse(policy.giveBack(true), "once");
        assertFalse(policy.tick(true, true, true), "once");
    }

    @Test
    @DisplayName("a screen or a leave that the game did not tell of lets it go at the next tick")
    void tickNotices() {
        assertTrue(held().tick(true, true, true), "a screen");
        assertTrue(held().tick(false, false, true), "no world");
    }

    @Test
    @DisplayName("while another window is in front the mouse is not let go, and is once the window is back")
    void otherWindow() {
        MousePolicy policy = held();
        assertFalse(policy.tick(true, false, false));
        assertFalse(policy.giveBack(false), "a screen opened behind the other window");
        assertFalse(policy.turnsPlayer());
        assertFalse(policy.tick(true, true, false));
        assertTrue(policy.tick(true, true, true), "the window is active again");
        assertFalse(policy.tick(true, true, true), "once");
    }

    @Test
    @DisplayName("a click that brings the window back keeps the mouse for play")
    void clickBack() {
        MousePolicy policy = held();
        policy.tick(true, false, false);
        policy.taken(true);
        assertFalse(policy.tick(true, false, true));
        assertTrue(policy.turnsPlayer());
    }

    @Test
    @DisplayName("a click while the library holds the mouse does not take it again, which would lose waiting clicks")
    void clickWhileHeld() {
        MousePolicy policy = new MousePolicy();
        assertTrue(policy.click(false, true, false, true, false), "the first click");
        policy.taken(true);
        assertFalse(policy.click(false, true, false, true, true), "a click in play");
        assertTrue(policy.turnsPlayer());
        // The window went to the back and a click brings it to the front: still held, so kept.
        policy.tick(true, false, false);
        assertFalse(policy.click(false, true, false, true, true));
        assertFalse(policy.tick(true, false, true));
        assertTrue(policy.turnsPlayer());
        assertFalse(policy.click(true, true, false, true, false), "a click the toolkit made");
    }

    @Test
    @DisplayName("once another mod's helper is in the place, clicks take nothing and ticks let nothing go")
    void replaced() {
        MousePolicy policy = held();
        policy.tick(true, false, false);
        policy.inPlace(false);
        assertFalse(policy.click(false, true, false, true, false));
        assertFalse(policy.tick(true, false, true), "the window is back");
        assertFalse(policy.tick(true, true, true), "a screen");
        policy.inPlace(true);
        assertTrue(policy.tick(true, true, true), "the toolkit's own is back");
        assertTrue(policy.click(false, true, false, true, false));
    }

    @Test
    @DisplayName("a library that did not take the mouse leaves nothing to give back")
    void notReally() {
        MousePolicy policy = new MousePolicy();
        policy.taken(false);
        assertFalse(policy.turnsPlayer());
        assertFalse(policy.giveBack(true));
    }
}
