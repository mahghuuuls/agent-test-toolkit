package com.mahghuuuls.agenttesttoolkit.command.sub;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code wait=server}: taken by the turns and the selection only, taken off the words the client is
 * sent like every wait option, kept beside an expected target, and refused as bad usage elsewhere.
 */
class ServerWaitRouteTest {

    private static ClientStepRoute route(String line) {
        return ClientStepRoute.of(line.split(" "));
    }

    @Test
    @DisplayName("look, face and select take wait=server, and the client is sent their words without it")
    void takenByTurnsAndSelect() {
        ClientStepRoute look = route("look 0 -90 wait=server waitTicks=40");
        assertTrue(look.wait.waitsForServer());
        assertEquals("server", look.wait.getWait());
        assertEquals(40, look.wait.getWaitTicks());
        assertEquals(Arrays.asList("look", "0", "-90"), look.input.toWords());
        assertTrue(route("face block 1 2 3 wait=server").wait.waitsForServer());
        ClientStepRoute select = route("select 3 wait=server");
        assertEquals(ClientStepRoute.Message.PLAYER_ACTION, select.message);
        assertTrue(select.wait.waitsForServer());
        assertFalse(route("look 0 -90 wait=done").wait.waitsForServer(), "wait=done keeps its meaning");
    }

    @Test
    @DisplayName("an expected target keeps wait=server, which waits for the finished turn first")
    void expectKeepsServer() {
        ClientStepRoute face = route("face @e[c=1] expect=@e[c=1] wait=server");
        assertEquals("server", face.wait.getWait());
        assertEquals("@e[c=1]", face.wait.getExpect());
        assertEquals("done", route("face @e[c=1] expect=@e[c=1]").wait.getWait());
    }

    @Test
    @DisplayName("any other step with wait=server is no step, so the usage is due")
    void refusedElsewhere() {
        assertNull(route("use wait=server"));
        assertNull(route("key key.sneak hold 20 wait=server"));
        assertNull(route("view back wait=server"));
        assertNull(route("look 0 0 wait=seen"));
        assertTrue(ClientSubCommand.isTurn("look") && ClientSubCommand.isTurn("face"));
        assertFalse(ClientSubCommand.isTurn("select"));
    }
}
