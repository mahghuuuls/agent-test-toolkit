package com.mahghuuuls.agenttesttoolkit.wait;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What {@code await client} says of a client's readiness, and when it passes. */
class ClientReadinessTest {

    @Test
    @DisplayName("the fields come in their order, with none and unknown before a hello")
    void fieldsBeforeHello() {
        ClientReadiness joining = new ClientReadiness("Bob", true, true, null, null);
        assertEquals(Arrays.asList("player", "online", "toolkitClient", "hello", "clientVersion", "allowActions"),
                new ArrayList<String>(joining.fields().keySet()));
        assertEquals("player=Bob online=true toolkitClient=true hello=false clientVersion=none allowActions=unknown",
                joining.text());
        assertFalse(joining.ready(), "still joining");
    }

    @Test
    @DisplayName("a hello that does not allow actions passes, and says allowActions=false")
    void helloWithoutActions() {
        ClientReadiness ready = new ClientReadiness("Bob", true, true, "1.13.0", Boolean.FALSE);
        assertTrue(ready.ready());
        assertEquals("player=Bob online=true toolkitClient=true hello=true clientVersion=1.13.0 allowActions=false",
                ready.text());
        assertEquals("true", new ClientReadiness("Bob", true, true, "1.4.0", Boolean.TRUE).fields().get("allowActions"));
    }

    @Test
    @DisplayName("passes only for a player online whose client said hello, with any toolkit version")
    void passRule() {
        assertTrue(new ClientReadiness("Bob", true, true, "1.10.0", Boolean.TRUE).ready());
        assertTrue(new ClientReadiness("Bob", true, true, "1.4.0", null).ready(), "any toolkit version that says hello");
        assertFalse(new ClientReadiness("Bob", true, true, null, null).ready(), "online, still joining");
        assertFalse(new ClientReadiness("Bob", false, true, null, null).ready(), "not online");
    }

    @Test
    @DisplayName("a client without the toolkit never passes and says toolkitClient=false")
    void noToolkit() {
        ClientReadiness vanilla = new ClientReadiness("Bob", true, false, null, null);
        assertFalse(vanilla.ready());
        assertEquals("false", vanilla.fields().get("toolkitClient"));
    }

    @Test
    @DisplayName("an offline player has no client facts, whatever was last known")
    void offline() {
        ClientReadiness gone = new ClientReadiness("Bob", false, true, "1.13.0", Boolean.TRUE);
        assertFalse(gone.ready());
        assertEquals("player=Bob online=false toolkitClient=false hello=false clientVersion=none allowActions=unknown",
                gone.text());
    }
}
