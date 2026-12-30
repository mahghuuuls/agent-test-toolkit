package com.mahghuuuls.agenttesttoolkit.net;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the server adds to a client's report of its view distance. */
class ServerViewTest {

    private static Map<String, String> of(String step, String result, String now, int server, boolean owner) {
        return ClientCapabilities.serverView(new ClientActionReport(step, result, "", "", "", "t", 1L)
                .withFields(Collections.singletonMap("now", now)), server, owner);
    }

    @Test
    @DisplayName("a server that sends less than the client shows says so, with its own number")
    void limited() {
        assertEquals("4", of("distance", "done", "16", 4, false).get("serverViewDistance"));
        assertEquals("true", of("distance", "done", "16", 4, false).get("limitedByServer"));
        assertEquals("16", of("distance", "done", "16", 16, false).get("serverViewDistance"));
        assertFalse(of("distance", "done", "16", 16, false).containsKey("limitedByServer"));
    }

    @Test
    @DisplayName("nothing is added in single player, to a step that changed nothing, to other steps or to a broken number")
    void nothing() {
        assertTrue(of("distance", "done", "16", 4, true).isEmpty());
        assertTrue(of("distance", "refused", "16", 4, false).isEmpty());
        assertTrue(of("pose", "done", "16", 4, false).isEmpty());
        assertFalse(of("distance", "done", "many", 4, false).containsKey("limitedByServer"));
    }
}
