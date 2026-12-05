package com.mahghuuuls.agenttesttoolkit.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The departures a removal reads: where a travelling entity left from, since the trip moves it to
 * its arrival coordinates before the old world removes it.
 */
class TravelMemoryTest {

    @Test
    @DisplayName("the removal gets the dimension and position the entity left from, not where it arrived")
    void departureIsKept() {
        TravelMemory memory = new TravelMemory(4);
        memory.departed("a", 0, 10.5, 64.0, -3.5);
        TravelMemory.Departure departure = memory.take("a");
        assertNotNull(departure);
        assertEquals(0, departure.getDimension());
        assertEquals(10.5, departure.getX());
        assertEquals(64.0, departure.getY());
        assertEquals(-3.5, departure.getZ());
    }

    @Test
    @DisplayName("a departure is used once: a later removal of the same UUID is not a trip")
    void takenOnce() {
        TravelMemory memory = new TravelMemory(4);
        memory.departed("a", -1, 1, 2, 3);
        assertNotNull(memory.take("a"));
        assertNull(memory.take("a"));
        assertEquals(0, memory.size());
    }

    @Test
    @DisplayName("an entity that never left has no departure")
    void unknown() {
        assertNull(new TravelMemory(4).take("never"));
    }

    @Test
    @DisplayName("a second trip before the removal keeps the latest departure")
    void latestWins() {
        TravelMemory memory = new TravelMemory(4);
        memory.departed("a", 0, 1, 1, 1);
        memory.departed("a", -1, 2, 2, 2);
        assertEquals(-1, memory.take("a").getDimension());
    }

    @Test
    @DisplayName("a full memory drops its oldest departure, so a removal that never comes cannot grow it")
    void bounded() {
        TravelMemory memory = new TravelMemory(2);
        memory.departed("a", 0, 0, 0, 0);
        memory.departed("b", 0, 0, 0, 0);
        memory.departed("c", 0, 0, 0, 0);
        assertEquals(2, memory.size());
        assertNull(memory.take("a"));
        assertNotNull(memory.take("b"));
        assertNotNull(memory.take("c"));
    }
}
