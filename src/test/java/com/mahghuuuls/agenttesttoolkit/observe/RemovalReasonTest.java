package com.mahghuuuls.agenttesttoolkit.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Why an entity left a world, from what it looks like as it goes. Each case is the one fact that
 * tells it apart from the next, so a reordered check fails here.
 */
class RemovalReasonTest {

    @Test
    @DisplayName("a removal without the dead flag is a chunk unload, whatever else is true")
    void unloaded() {
        assertEquals("unloaded", RemovalReason.of(false, false, true, 20.0F));
        assertEquals("unloaded", RemovalReason.of(false, true, false, 0.0F), "a travel mark does not matter unloaded");
    }

    @Test
    @DisplayName("a dead entity seen leaving for another dimension went to that dimension, even a living one at full health")
    void dimension() {
        assertEquals("dimension", RemovalReason.of(true, true, true, 20.0F));
        assertEquals("dimension", RemovalReason.of(true, true, false, 0.0F));
    }

    @Test
    @DisplayName("a living entity at zero health died; at any health above zero it was removed alive")
    void livingEntities() {
        assertEquals("died", RemovalReason.of(true, false, true, 0.0F));
        assertEquals("died", RemovalReason.of(true, false, true, -1.5F), "health below zero is still dead");
        assertEquals("removedAlive", RemovalReason.of(true, false, true, 0.5F));
    }

    @Test
    @DisplayName("any other dead entity (an arrow picked up, an item merged) was removed")
    void otherEntities() {
        assertEquals("removed", RemovalReason.of(true, false, false, 0.0F));
    }
}
