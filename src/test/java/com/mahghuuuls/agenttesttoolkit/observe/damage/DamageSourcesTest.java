package com.mahghuuuls.agenttesttoolkit.observe.damage;

import net.minecraft.util.DamageSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * The 20 names a hurt may give, each the game's own static source object: the game compares sources
 * by identity, so a source with the same name but another object would be refused where the real
 * one is not.
 */
class DamageSourcesTest {

    private static final List<String> NAMES = Arrays.asList("generic", "magic", "inFire", "onFire", "lava", "fall",
            "outOfWorld", "starve", "drown", "wither", "cactus", "inWall", "hotFloor", "lightningBolt", "cramming",
            "flyIntoWall", "anvil", "fallingBlock", "dragonBreath", "fireworks");

    private static final DamageSource[] OBJECTS = {DamageSource.GENERIC, DamageSource.MAGIC, DamageSource.IN_FIRE,
            DamageSource.ON_FIRE, DamageSource.LAVA, DamageSource.FALL, DamageSource.OUT_OF_WORLD, DamageSource.STARVE,
            DamageSource.DROWN, DamageSource.WITHER, DamageSource.CACTUS, DamageSource.IN_WALL, DamageSource.HOT_FLOOR,
            DamageSource.LIGHTNING_BOLT, DamageSource.CRAMMING, DamageSource.FLY_INTO_WALL, DamageSource.ANVIL,
            DamageSource.FALLING_BLOCK, DamageSource.DRAGON_BREATH, DamageSource.FIREWORKS};

    @Test
    @DisplayName("the 20 names in their listed order, each mapped to the static object itself")
    void namesAndIdentity() {
        assertEquals(NAMES, DamageSources.names());
        for (int i = 0; i < NAMES.size(); i++) {
            DamageSource found = DamageSources.byName(NAMES.get(i));
            assertSame(OBJECTS[i], found, NAMES.get(i));
            assertEquals(NAMES.get(i), found.getDamageType());
        }
    }

    @Test
    @DisplayName("the default is generic, case is ignored, and an unknown name has no source")
    void lookups() {
        assertSame(DamageSource.GENERIC, DamageSources.byName(DamageSources.DEFAULT));
        assertSame(DamageSource.OUT_OF_WORLD, DamageSources.byName("OUTOFWORLD"));
        assertSame(DamageSource.IN_FIRE, DamageSources.byName("infire"));
        for (String unknown : new String[] {"fire", "player", "mob", "arrow", "explosion", "", " generic", null}) {
            assertNull(DamageSources.byName(unknown), String.valueOf(unknown));
        }
    }

    @Test
    @DisplayName("the refusal's list is every name joined by a comma and a space")
    void namesText() {
        assertEquals("generic, magic, inFire, onFire, lava, fall, outOfWorld, starve, drown, wither, cactus, inWall,"
                + " hotFloor, lightningBolt, cramming, flyIntoWall, anvil, fallingBlock, dragonBreath, fireworks",
                DamageSources.namesText());
    }
}
