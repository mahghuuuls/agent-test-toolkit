package com.mahghuuuls.agenttesttoolkit.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When a hit says {@code owner=unknown}: only for an indirect source whose shooter the game could
 * not name, never for melee, which names the attacker as both sources by design.
 */
class OwnerRuleTest {

    private static final String ZOMBIE = "00000000-0000-0000-0000-0000000000a1";
    private static final String ARROW = "00000000-0000-0000-0000-0000000000a2";
    private static final String PLAYER = "00000000-0000-0000-0000-0000000000a3";
    private static final String POTION = "00000000-0000-0000-0000-0000000000a4";

    @Test
    @DisplayName("a melee hit names the attacker as both sources and is never unknown")
    void melee() {
        assertFalse(OwnerRule.ownerUnknown(false, ZOMBIE, ZOMBIE));
    }

    @Test
    @DisplayName("an arrow with a shooter has a known owner")
    void arrowWithShooter() {
        assertFalse(OwnerRule.ownerUnknown(true, ARROW, PLAYER));
    }

    @Test
    @DisplayName("an arrow without a shooter (a dispenser's) names itself as both sources: unknown")
    void arrowWithoutShooter() {
        assertTrue(OwnerRule.ownerUnknown(true, ARROW, ARROW));
    }

    @Test
    @DisplayName("a thrown potion with a thrower is known; without one it has no true source: unknown")
    void potion() {
        assertFalse(OwnerRule.ownerUnknown(true, POTION, PLAYER));
        assertTrue(OwnerRule.ownerUnknown(true, POTION, null));
    }

    @Test
    @DisplayName("a plain source (a fall, lava) has no entity and no owner to miss")
    void plainSource() {
        assertFalse(OwnerRule.ownerUnknown(false, null, null));
    }
}
