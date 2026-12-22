package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How far a body may be from the head, and the direction written so that nothing is seen turning. */
class BodyAnglesTest {

    @Test
    @DisplayName("50 degrees from the head stay, more does not, also across the half turn")
    void limit() {
        assertFalse(BodyAngles.tooFar(0.0F, 50.0));
        assertTrue(BodyAngles.tooFar(0.0F, 50.5));
        assertTrue(BodyAngles.tooFar(0.0F, 90.0));
        assertFalse(BodyAngles.tooFar(170.0F, -150.0));
        assertTrue(BodyAngles.tooFar(170.0F, -130.0));
        assertFalse(BodyAngles.tooFar(730.0F, 320.0), "a head that turned twice");
    }

    @Test
    @DisplayName("the body is written on the head's own turn")
    void beside() {
        assertEquals(40.0F, BodyAngles.beside(0.0F, 40.0), 0.001F);
        assertEquals(760.0F, BodyAngles.beside(730.0F, 40.0), 0.001F);
        assertEquals(190.0F, BodyAngles.beside(170.0F, -170.0), 0.001F);
    }

    @Test
    @DisplayName("between two ticks the short way is taken, and a rider follows its mount")
    void drawn() {
        assertEquals(180.0F, BodyAngles.between(170.0F, -170.0F, 0.5F), 0.001F);
        assertEquals(30.0F, BodyAngles.onMount(30.0F, 0.0F), 0.001F);
        assertEquals(68.0F, BodyAngles.onMount(120.0F, 0.0F), 0.001F, "85 back, then a fifth of it");
    }
}
