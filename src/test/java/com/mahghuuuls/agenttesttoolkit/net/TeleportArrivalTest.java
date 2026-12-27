package com.mahghuuuls.agenttesttoolkit.net;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Whose place the server is asked to note at the tick's end. That the released game has the method,
 * and that a far teleport then goes on, is shown by {@code v50_far_teleport} in a packaged game.
 */
class TeleportArrivalTest {

    private final List<String> noted = new ArrayList<>();
    private ReflectiveOperationException refusal;

    private final TeleportArrival.Notes<String> notes = new TeleportArrival.Notes<>(new TeleportArrival.Game<String>() {
        @Override
        public TeleportPending.State teleport(String player) {
            return player.startsWith("pending") ? TeleportPending.State.PENDING
                    : player.startsWith("unknown") ? TeleportPending.State.UNKNOWN : TeleportPending.State.NONE;
        }

        @Override
        public void note(String player) throws ReflectiveOperationException {
            noted.add(player);
            if (refusal != null) {
                throw refusal;
            }
        }
    });

    @Test
    void onlyPlayersWithAnUnconfirmedTeleportAreNoted() {
        assertNull(notes.tick(Arrays.asList("walks", "pending1", "unknown", "pending2")));
        assertEquals(Arrays.asList("pending1", "pending2"), noted);
    }

    @Test
    void aTeleportStillUnconfirmedIsNotedInEveryTick() {
        notes.tick(Collections.singletonList("pending1"));
        notes.tick(Collections.singletonList("pending1"));
        assertEquals(Arrays.asList("pending1", "pending1"), noted);
    }

    @Test
    void aGameThatRefusesIsAskedAndReportedOnce() {
        refusal = new NoSuchMethodException("gone");
        assertSame(refusal, notes.tick(Arrays.asList("pending1", "pending2")));
        assertNull(notes.tick(Arrays.asList("pending1", "pending2")));
        assertEquals(Collections.singletonList("pending1"), noted);
    }
}
