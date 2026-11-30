package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An inbox request that sends a client step to another player's client: {@code client for
 * <player> <step>} takes the same steps as the operator's own, with a plain player name, never a
 * selector, and nothing else after {@code for}.
 */
class InboxForwardedStepTest {

    @Test
    @DisplayName("client for <player> takes every step the operator's own client takes")
    void accepted() {
        String[] steps = {"look 90 0 wait=done", "close", "respawn", "quit", "reconnect 5 logout", "select 3",
                "key key.sneak hold 200 wait=done", "await key.sneak", "hover 10 10", "screen",
                "respawn wait=done", "close wait=started waitTicks=40"};
        for (String step : steps) {
            InboxRequest request = InboxRequest.parse("a1", "client for Bob_2 " + step);
            assertTrue(request.isAccepted(), step + ": " + request.getRefusal());
            assertEquals("devtool client for Bob_2 " + step, request.getCommandLine());
        }
    }

    @Test
    @DisplayName("a selector, a missing player, a missing step or a bad step is refused as bad arguments")
    void refused() {
        String[] lines = {"client for @a close", "client for", "client for Bob", "client for Bob fly",
                "client for Bob reconnect 99", "client for a_name_longer_than_16 close", "client for Bob quit wait=done"};
        for (String line : lines) {
            InboxRequest request = InboxRequest.parse("a1", line);
            assertFalse(request.isAccepted(), line);
            assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, request.getRefusal(), line);
        }
    }
}
