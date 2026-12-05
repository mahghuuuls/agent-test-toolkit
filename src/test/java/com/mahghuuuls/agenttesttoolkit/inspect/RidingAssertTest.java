package com.mahghuuuls.agenttesttoolkit.inspect;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * What a riding assertion concludes: a player riding the named vehicle passes, a player on foot
 * passes {@code none}, and a player who is not online is observed {@code offline}, which matches
 * nothing, {@code none} included. A passenger assertion finds a UUID among the passengers.
 */
class RidingAssertTest {

    private static final String HORSE = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String BOAT = "7c9e6679-7425-40de-944b-e07fc1f90ae7";

    @Test
    @DisplayName("riding the named vehicle passes, without regard to the UUID's case; another vehicle fails")
    void riding() {
        Assertions.Result result = Assertions.riding(HORSE.toUpperCase(), true, HORSE);
        assertEquals(Assertions.Outcome.PASS, result.getOutcome());
        assertEquals(HORSE, result.getObserved());
        result = Assertions.riding(BOAT, true, HORSE);
        assertEquals(Assertions.Outcome.FAIL, result.getOutcome());
        assertEquals(BOAT, result.getExpected());
        assertEquals(HORSE, result.getObserved());
    }

    @Test
    @DisplayName("a player on foot passes none and fails a vehicle")
    void none() {
        assertEquals(Assertions.Outcome.PASS, Assertions.riding("none", true, Riding.NONE).getOutcome());
        assertEquals(Assertions.Outcome.PASS, Assertions.riding("NONE", true, null).getOutcome());
        Assertions.Result result = Assertions.riding(HORSE, true, Riding.NONE);
        assertEquals(Assertions.Outcome.FAIL, result.getOutcome());
        assertEquals("none", result.getObserved());
        assertEquals(Assertions.Outcome.FAIL, Assertions.riding("none", true, HORSE).getOutcome());
    }

    @Test
    @DisplayName("a player who is not online is observed offline and fails, none included")
    void offline() {
        Assertions.Result result = Assertions.riding("none", false, null);
        assertEquals(Assertions.Outcome.FAIL, result.getOutcome());
        assertEquals(Assertions.OFFLINE, result.getObserved());
        assertEquals("player not online", result.getNote());
        assertEquals(Assertions.Outcome.FAIL, Assertions.riding(HORSE, false, HORSE).getOutcome());
    }

    @Test
    @DisplayName("a passenger is found among the passengers; with none, nothing is found, not even none")
    void passenger() {
        String both = HORSE + "," + BOAT;
        assertEquals(Assertions.Outcome.PASS, Assertions.passenger(BOAT.toUpperCase(), both).getOutcome());
        assertEquals(Assertions.Outcome.FAIL, Assertions.passenger(BOAT, HORSE).getOutcome());
        Assertions.Result empty = Assertions.passenger("none", "");
        assertEquals(Assertions.Outcome.FAIL, empty.getOutcome());
        assertEquals("none", empty.getObserved());
        assertEquals(Assertions.Outcome.FAIL, Assertions.passenger(HORSE, null).getOutcome());
        assertNull(Assertions.passenger(HORSE, both).getNote());
    }
}
