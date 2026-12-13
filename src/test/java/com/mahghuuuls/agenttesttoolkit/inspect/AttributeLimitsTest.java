package com.mahghuuuls.agenttesttoolkit.inspect;

import net.minecraft.entity.SharedMonsterAttributes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * How an attribute's limits are written: none for an infinite one, in full for one too small for
 * two decimals, two decimals otherwise; and the game's own clamp read for the vanilla limits, so
 * {@code generic.maxHealth}'s lower limit is not written {@code 0.00}.
 */
class AttributeLimitsTest {

    @Test
    @DisplayName("an infinite limit is none, a tiny one is written in full, any other has two decimals")
    void format() {
        assertEquals("none", AttributeLimits.format(Double.POSITIVE_INFINITY));
        assertEquals("none", AttributeLimits.format(Double.NEGATIVE_INFINITY));
        assertEquals("1.401298464324817E-45", AttributeLimits.format(Float.MIN_VALUE));
        assertEquals("0.004", AttributeLimits.format(0.004));
        assertEquals("-0.001", AttributeLimits.format(-0.001));
        assertEquals("0.00", AttributeLimits.format(0.0));
        assertEquals("0.01", AttributeLimits.format(0.005), "from 0.005 two decimals show it");
        assertEquals("1024.00", AttributeLimits.format(1024.0));
        assertEquals("-30.00", AttributeLimits.format(-30.0));
    }

    @Test
    @DisplayName("an attribute is ranged when either limit is finite")
    void ranged() {
        assertTrue(AttributeLimits.ranged(0.0, 30.0));
        assertTrue(AttributeLimits.ranged(Double.NEGATIVE_INFINITY, 30.0));
        assertTrue(AttributeLimits.ranged(0.0, Double.POSITIVE_INFINITY));
        assertFalse(AttributeLimits.ranged(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY));
    }

    @Test
    @DisplayName("the vanilla clamp gives generic.maxHealth 1024 and the smallest float, and generic.armor 0 to 30")
    void vanillaClamp() {
        double healthMin = SharedMonsterAttributes.MAX_HEALTH.clampValue(Double.NEGATIVE_INFINITY);
        double healthMax = SharedMonsterAttributes.MAX_HEALTH.clampValue(Double.POSITIVE_INFINITY);
        assertEquals("1.401298464324817E-45", AttributeLimits.format(healthMin));
        assertEquals("1024.00", AttributeLimits.format(healthMax));
        assertEquals("0.00", AttributeLimits.format(SharedMonsterAttributes.ARMOR.clampValue(Double.NEGATIVE_INFINITY)));
        assertEquals("30.00", AttributeLimits.format(SharedMonsterAttributes.ARMOR.clampValue(Double.POSITIVE_INFINITY)));
    }
}
