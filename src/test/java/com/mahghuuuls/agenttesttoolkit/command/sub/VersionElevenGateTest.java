package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Facts;
import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Refusal;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The 1.11.0 gate, from the words a person types to the refusal: a hover, the pointer and a click
 * that names its route need a 1.11.0 client, and the refusal names both versions; a click
 * without a route still goes to a 1.9.0 client, which clicks its own way.
 */
class VersionElevenGateTest {

    private static Facts client(String version) {
        return new Facts(false, false, true, Boolean.TRUE, version);
    }

    private static ClientRequestGate.Step gateStep(String line) {
        ClientStepRoute route = ClientStepRoute.of(line.split(" "));
        assertNotNull(route, line);
        assertEquals(ClientStepRoute.Message.SCREEN, route.message, line);
        return route.gateStep(false);
    }

    private static Refusal refusal(String line, String version) {
        return ClientRequestGate.refusal(gateStep(line), client(version));
    }

    @Test
    @DisplayName("hover, pointer and a click with route= are refused to a 1.10.0 client and sent to a 1.11.0 one")
    void newWordsNeed1110() {
        for (String line : new String[] {"hover 10 10", "hover 10 10 item=minecraft:stone wait=done",
                "pointer park", "pointer release", "click slot 0 route=direct", "click at 5 5 route=queue"}) {
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.10.0"), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.9.0"), line);
            assertNull(refusal(line, "1.11.0"), line);
            assertArrayEquals(ToolkitChannel.VERSION_1_11_0, ClientRequestGate.neededVersion(gateStep(line)), line);
        }
    }

    @Test
    @DisplayName("a click without route= keeps the 1.9.0 gate: an older client keeps its own way of clicking")
    void plainClickKeeps190() {
        for (String line : new String[] {"click slot 0", "click button label=Done", "click at 5 5 right", "scroll 2",
                "screen", "tooltip container 0"}) {
            assertNull(refusal(line, "1.10.0"), line);
            assertNull(refusal(line, "1.9.0"), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.8.0"), line);
        }
    }

    @Test
    @DisplayName("the refusal of a hover to a 1.10.0 client names its version and 1.11.0")
    void refusalNamesBothVersions() {
        Object[] arguments = ClientRequestGate.arguments(Refusal.CLIENT_TOO_OLD, "Alex", "1.10.0",
                gateStep("hover 10 10"));
        assertEquals("Alex (client toolkit 1.10.0, this step needs 1.11.0)", arguments[0]);
        assertEquals("1.10.0", arguments[1]);
        assertEquals("1.11.0", arguments[2]);
        assertEquals(ClientSubCommand.KEY_NO_CLIENT, Refusal.CLIENT_TOO_OLD.key);
    }

    @Test
    @DisplayName("a hover and the pointer go to a dead player, whose death screen is a screen like any other")
    void deadPlayer() {
        Facts dead = new Facts(true, false, true, Boolean.TRUE, "1.11.0");
        assertNull(ClientRequestGate.refusal(gateStep("hover 1 1"), dead));
        assertNull(ClientRequestGate.refusal(gateStep("pointer release"), dead));
        assertEquals(Refusal.DEAD, ClientRequestGate.refusal(gateStep("click slot 0"), dead));
    }

    @Test
    @DisplayName("a hover's and the pointer's wait is the server's, and their own words go to the client")
    void waitsOnTheNewSteps() {
        ClientStepRoute hover = ClientStepRoute.of("hover 3 4 item=none wait=done waitTicks=60".split(" "));
        assertNotNull(hover);
        assertEquals("done", hover.wait.getWait());
        assertEquals(60, hover.wait.getWaitTicks());
        assertEquals(java.util.Arrays.asList("hover", "3", "4", "item=none"), hover.screen.toWords());
        ClientStepRoute park = ClientStepRoute.of("pointer park wait=started".split(" "));
        assertNotNull(park);
        assertEquals("started", park.wait.getWait());
        assertNull(ClientStepRoute.of("hover 3 4 expect=@e[type=cow]".split(" ")),
                "a hover's expect names a screen class, not an entity");
    }

    @Test
    @DisplayName("type and config need a 1.11.0 client, take the server's wait, and send their own words")
    void typeAndConfig() {
        for (String line : new String[] {"type hello", "type hello world route=direct", "type key=enter times=2",
                "config intrinsicbackpack", "config jei wait=done"}) {
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.10.0"), line);
            assertNull(refusal(line, "1.11.0"), line);
            assertArrayEquals(ToolkitChannel.VERSION_1_11_0, ClientRequestGate.neededVersion(gateStep(line)), line);
        }
        ClientStepRoute type = ClientStepRoute.of("type hello world wait=done waitTicks=80".split(" "));
        assertNotNull(type);
        assertEquals("done", type.wait.getWait());
        assertEquals(80, type.wait.getWaitTicks());
        assertEquals(java.util.Arrays.asList("type", "hello world"), type.screen.toWords());
        assertEquals("type", type.step);
        assertNull(ClientStepRoute.of("type key=space".split(" ")), "an unknown key is the usage");
    }

    @Test
    @DisplayName("a type's wait without waitTicks lasts its characters plus 40 ticks, at least the usual 200; a given waitTicks stands")
    void typeWaitDefault() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 256; i++) {
            text.append('a');
        }
        assertEquals(256 + 40, ClientStepRoute.of(("type " + text + " wait=done").split(" ")).wait.getWaitTicks());
        assertEquals(256 + 10 + 40,
                ClientStepRoute.of(("type " + text + " delay=10 wait=done").split(" ")).wait.getWaitTicks());
        assertEquals(200, ClientStepRoute.of("type hello wait=done".split(" ")).wait.getWaitTicks());
        assertEquals(200, ClientStepRoute.of("type key=backspace times=100 wait=done".split(" ")).wait.getWaitTicks(),
                "100 presses and 40 are under the usual 200");
        assertEquals(30, ClientStepRoute.of(("type " + text + " wait=done waitTicks=30").split(" ")).wait.getWaitTicks());
        assertEquals(200, ClientStepRoute.of("click slot 0 wait=done".split(" ")).wait.getWaitTicks(),
                "only typing has its own default");
    }

    @Test
    @DisplayName("typing and a config screen are refused to a dead player, as a click is")
    void typeAndConfigDead() {
        Facts dead = new Facts(true, false, true, Boolean.TRUE, "1.11.0");
        assertEquals(Refusal.DEAD, ClientRequestGate.refusal(gateStep("type a"), dead));
        assertEquals(Refusal.DEAD, ClientRequestGate.refusal(gateStep("config jei"), dead));
    }
}
