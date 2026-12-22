package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When {@code focus gained force=true} is refused or forces nothing, and why a forced focus ends. */
class ForcedFocusRuleTest {

    private static String tick(boolean worldOpen, boolean screenOpen, boolean gameFocus, boolean windowActive) {
        return ForcedFocusRule.endReason(true, ForcedFocusRule.Event.TICK, false, worldOpen, screenOpen, gameFocus,
                windowActive);
    }

    @Test
    @DisplayName("refused without a world, then with a screen open, then with the pause on lost focus on")
    void refusals() {
        assertEquals(PlayerActionGate.REASON_NO_WORLD, ForcedFocusRule.refusal(false, true, true));
        assertEquals(PlayerActionGate.REASON_SCREEN_OPEN, ForcedFocusRule.refusal(true, true, true));
        assertEquals("pauseOnLostFocus", ForcedFocusRule.refusal(true, false, true));
        assertNull(ForcedFocusRule.refusal(true, false, false));
    }

    @Test
    @DisplayName("a game that already has its focus is left alone; otherwise the focus is forced")
    void start() {
        assertEquals(ForcedFocusRule.Start.ALREADY_FOCUSED, ForcedFocusRule.start(true, false, false, true));
        assertEquals(ForcedFocusRule.Start.FORCE, ForcedFocusRule.start(true, false, false, false));
        assertEquals(ForcedFocusRule.Start.REFUSED, ForcedFocusRule.start(true, true, false, false));
        assertEquals(ForcedFocusRule.Start.REFUSED, ForcedFocusRule.start(false, false, false, true),
                "a refusal comes before the game's focus");
        assertEquals(ForcedFocusRule.Start.REFUSED, ForcedFocusRule.start(true, false, true, true));
    }

    @Test
    @DisplayName("focus lost and a screen opening end it with their reasons; a closing screen ends nothing")
    void endReasons() {
        assertEquals("focusLost",
                ForcedFocusRule.endReason(true, ForcedFocusRule.Event.FOCUS_LOST, false, true, false, true, false));
        assertEquals("screenOpened",
                ForcedFocusRule.endReason(true, ForcedFocusRule.Event.SCREEN_OPENING, true, true, false, true, false));
        assertNull(ForcedFocusRule.endReason(true, ForcedFocusRule.Event.SCREEN_OPENING, false, true, false, true,
                false), "a screen closing ends nothing");
    }

    @Test
    @DisplayName("a screen opening with no world is the leave: leftWorld, not screenOpened")
    void screenAfterLeaving() {
        assertEquals("leftWorld",
                ForcedFocusRule.endReason(true, ForcedFocusRule.Event.SCREEN_OPENING, true, false, false, true, false));
    }

    @Test
    @DisplayName("at a tick: no world, then a screen open, then a focus cleared by someone else, then the window's focus")
    void tickOrder() {
        assertEquals("leftWorld", tick(false, true, false, true));
        assertEquals("screenOpened", tick(true, true, false, true));
        assertEquals("focusCleared", tick(true, false, false, true));
        assertEquals("windowFocused", tick(true, false, true, true));
        assertNull(tick(true, false, true, false), "an unfocused window keeps the force");
    }

    @Test
    @DisplayName("nothing ends when no focus is forced")
    void notForced() {
        for (ForcedFocusRule.Event event : ForcedFocusRule.Event.values()) {
            assertNull(ForcedFocusRule.endReason(false, event, true, false, true, false, true), event.name());
        }
    }

    @Test
    @DisplayName("the field is cleared only while the toolkit's own setting of it stands")
    void clearsField() {
        assertTrue(ForcedFocusRule.clearsField(true, true));
        assertFalse(ForcedFocusRule.clearsField(true, false), "someone else already cleared it");
        assertFalse(ForcedFocusRule.clearsField(false, true), "the game's own focus is never the toolkit's to clear");
    }

    @Test
    @DisplayName("the game takes its focus its own way only after the window gained it with no screen open")
    void takeover() {
        assertEquals(ForcedFocusRule.Takeover.GAME, ForcedFocusRule.takeover("windowFocused", false, false));
        for (boolean attackHeld : new boolean[] {false, true}) {
            assertEquals(ForcedFocusRule.Takeover.NONE, ForcedFocusRule.takeover("windowFocused", true, attackHeld));
            assertEquals(ForcedFocusRule.Takeover.NONE, ForcedFocusRule.takeover("focusLost", false, attackHeld));
            assertEquals(ForcedFocusRule.Takeover.NONE, ForcedFocusRule.takeover("leftWorld", false, attackHeld));
            assertEquals(ForcedFocusRule.Takeover.NONE, ForcedFocusRule.takeover(null, false, attackHeld));
        }
    }

    @Test
    @DisplayName("a held attack digs on when the window gains focus: the game's own call would block it")
    void keepsDigging() {
        assertEquals(ForcedFocusRule.Takeover.KEEP_DIGGING, ForcedFocusRule.takeover("windowFocused", false, true));
    }
}
