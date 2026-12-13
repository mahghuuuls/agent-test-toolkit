package com.mahghuuuls.agenttesttoolkit.inspect;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The parts of the inspectors that are decided without a player: the spawn protection's ticks
 * left from the game's counter. Reading the counter itself needs a player and is checked in the
 * game.
 */
class InspectorsTest {

    @Test
    @DisplayName("the spawn protection's counter below zero means none left")
    void spawnProtectionTicksLeft() {
        assertEquals(60, Inspectors.ticksLeft(60));
        assertEquals(1, Inspectors.ticksLeft(1));
        assertEquals(0, Inspectors.ticksLeft(0));
        assertEquals(0, Inspectors.ticksLeft(-300));
    }
}
