package com.mahghuuuls.agenttesttoolkit.observe.damage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The projectile impacts a hit reads its unnamed projectile from: used by the first attack on the
 * victim after the impact, in the same tick, and then gone.
 */
class ImpactMemoryTest {

    @Test
    @DisplayName("the first attack after a skull's impact gets the skull")
    void firstAttackGetsIt() {
        ImpactMemory memory = new ImpactMemory();
        memory.struck("victim", "minecraft:wither_skull", "skull-1", 100L);
        ImpactMemory.Impact impact = memory.take("victim", 100L);
        assertNotNull(impact);
        assertEquals("minecraft:wither_skull", impact.type);
        assertEquals("skull-1", impact.uuid);
    }

    @Test
    @DisplayName("a second attack on the same victim in the same tick gets nothing: the impact was used")
    void consumed() {
        ImpactMemory memory = new ImpactMemory();
        memory.struck("victim", "minecraft:wither_skull", "skull-1", 100L);
        assertNotNull(memory.take("victim", 100L));
        assertNull(memory.take("victim", 100L));
    }

    @Test
    @DisplayName("an impact from another tick is not credited, and is forgotten by the attack")
    void otherTick() {
        ImpactMemory memory = new ImpactMemory();
        memory.struck("victim", "minecraft:arrow", "arrow-1", 99L);
        assertNull(memory.take("victim", 100L));
        assertNull(memory.take("victim", 99L), "the stale impact was forgotten by the attack, not kept for its own tick");
        memory.struck("victim", "minecraft:arrow", "arrow-1", 100L);
        memory.clear();
        assertNull(memory.take("victim", 100L));
    }

    @Test
    @DisplayName("an attack on one victim leaves another victim's impact for its own hit")
    void perVictim() {
        ImpactMemory memory = new ImpactMemory();
        memory.struck("a", "minecraft:wither_skull", "skull-a", 100L);
        memory.struck("b", "minecraft:wither_skull", "skull-b", 100L);
        assertEquals("skull-a", memory.take("a", 100L).uuid);
        assertEquals("skull-b", memory.take("b", 100L).uuid);
    }
}
