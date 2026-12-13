package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Facts;
import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Refusal;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.12.0 gate, from the words a person types to the refusal: a probe hover, the camera read and
 * the HUD heights' switch need a 1.12.0 client and are refused at once to an older one, naming both
 * versions; what a 1.11.0 client already takes keeps going to it.
 */
class VersionTwelveGateTest {

    private static Facts client(String version) {
        return new Facts(false, false, true, Boolean.TRUE, version);
    }

    private static ClientRequestGate.Step gateStep(String line) {
        ClientStepRoute route = ClientStepRoute.of(line.split(" "));
        assertNotNull(route, line);
        return route.gateStep(false);
    }

    private static Refusal refusal(String line, String version) {
        return ClientRequestGate.refusal(gateStep(line), client(version));
    }

    @Test
    @DisplayName("probe=, camera and hud are refused to a 1.11.0 client and sent to a 1.12.0 one")
    void newWordsNeed1120() {
        for (String line : new String[] {"hover 10 10 item=minecraft:stone probe=true",
                "hover 10 10 item=none probe=true wait=done", "camera", "camera wait=done", "hud on", "hud off"}) {
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.11.0"), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.9.0"), line);
            assertNull(refusal(line, "1.12.0"), line);
            assertNull(refusal(line, "1.12.1"), line);
            assertArrayEquals(ToolkitChannel.VERSION_1_12_0, ClientRequestGate.neededVersion(gateStep(line)), line);
        }
    }

    @Test
    @DisplayName("a hover without probe= keeps the 1.11.0 gate")
    void plainHoverKeeps1110() {
        for (String line : new String[] {"hover 10 10", "hover 10 10 item=minecraft:stone wait=done"}) {
            assertNull(refusal(line, "1.11.0"), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, refusal(line, "1.10.0"), line);
            assertArrayEquals(ToolkitChannel.VERSION_1_11_0, ClientRequestGate.neededVersion(gateStep(line)), line);
        }
    }

    @Test
    @DisplayName("the refusal of a camera read to a 1.11.0 client names its version and 1.12.0, under the noClient key")
    void refusalNamesBothVersions() {
        Object[] arguments = ClientRequestGate.arguments(Refusal.CLIENT_TOO_OLD, "Alex", "1.11.0", gateStep("camera"));
        assertEquals("Alex (client toolkit 1.11.0, this step needs 1.12.0)", arguments[0]);
        assertEquals("1.11.0", arguments[1]);
        assertEquals("1.12.0", arguments[2]);
        assertEquals(ClientSubCommand.KEY_NO_CLIENT, Refusal.CLIENT_TOO_OLD.key);
        Object[] probe = ClientRequestGate.arguments(Refusal.CLIENT_TOO_OLD, "Alex", "1.11.0",
                gateStep("hover 10 10 item=minecraft:stone probe=true"));
        assertEquals("1.12.0", probe[2]);
        Object[] hud = ClientRequestGate.arguments(Refusal.CLIENT_TOO_OLD, "Alex", "1.11.0", gateStep("hud off"));
        assertEquals("Alex (client toolkit 1.11.0, this step needs 1.12.0)", hud[0]);
        assertEquals("1.12.0", hud[2]);
    }

    @Test
    @DisplayName("the version text and comparison of 1.12.0")
    void versionConstant() {
        assertEquals("1.12.0", ToolkitChannel.versionText(ToolkitChannel.VERSION_1_12_0));
        assertEquals(true, ToolkitChannel.saidAtLeast("1.12.0", ToolkitChannel.VERSION_1_12_0));
        assertEquals(false, ToolkitChannel.saidAtLeast("1.11.0", ToolkitChannel.VERSION_1_12_0));
        assertEquals(false, ToolkitChannel.saidAtLeast(null, ToolkitChannel.VERSION_1_12_0));
    }

    @Test
    @DisplayName("camera and hud travel in the input message, go to a dead player, and take the bundle's wait")
    void cameraAndHudRoute() {
        ClientStepRoute camera = ClientStepRoute.of("camera wait=done waitTicks=40".split(" "));
        assertNotNull(camera);
        assertEquals(ClientStepRoute.Message.INPUT, camera.message);
        assertEquals("done", camera.wait.getWait());
        assertEquals(40, camera.wait.getWaitTicks());
        assertEquals(java.util.Arrays.asList("camera"), camera.input.toWords());
        ClientStepRoute hud = ClientStepRoute.of("hud off".split(" "));
        assertNotNull(hud);
        assertEquals(ClientStepRoute.Message.INPUT, hud.message);
        assertEquals(java.util.Arrays.asList("hud", "off"), hud.input.toWords());
        Facts dead = new Facts(true, false, true, Boolean.TRUE, "1.12.0");
        assertNull(ClientRequestGate.refusal(gateStep("camera"), dead), "a read changes nothing in the world");
        assertNull(ClientRequestGate.refusal(gateStep("hud on"), dead));
        for (String line : new String[] {"camera now", "camera delay=5", "camera screenshot=a", "hud", "hud maybe",
                "hud on delay=5"}) {
            assertNull(ClientStepRoute.of(line.split(" ")), line);
        }
    }

    @Test
    @DisplayName("probe=true without item= is no step, and the reading names why: probeNeedsItem")
    void probeNeedsItem() {
        for (String line : new String[] {"hover 10 10 probe=true", "Hover 10 10 probe=true wait=done"}) {
            ClientStepRoute.Reading reading = ClientStepRoute.read(line.split(" "));
            assertNull(reading.route, line);
            assertNull(ClientStepRoute.of(line.split(" ")), line);
            assertEquals(ScreenOptions.DETAIL_PROBE_NEEDS_ITEM, reading.detail, line);
            assertEquals("hover", reading.step, line);
        }
        assertNull(ClientStepRoute.read("hover 10 10 probe=false".split(" ")).detail, "a bad value is the usage");
        ClientStepRoute.Reading good = ClientStepRoute.read("hover 10 10 item=minecraft:stone probe=true".split(" "));
        assertNotNull(good.route);
        assertNull(good.detail, "a well-formed probe has nothing to name");
        assertNull(ClientStepRoute.read("click slot 0 probe=true".split(" ")).detail, "only a hover takes probe=");
        assertNull(ClientStepRoute.read(new String[0]).route);
    }

    @Test
    @DisplayName("the typed command's refusal ERROR leads with side, as every ERROR does")
    void refusalCarriesSide() {
        ClientStepRoute.Reading reading = ClientStepRoute.read("hover 10 10 probe=true wait=done".split(" "));
        LogRecord record = ClientStepRoute.refusalRecord(reading);
        assertEquals("SERVER", record.getFields().get("side"));
        assertTrue(record.render().startsWith("[DevToolkit][ERROR] side=SERVER message="), record.render());
    }

    @Test
    @DisplayName("the typed command's refusal of a probe without item=: an ERROR record with detail=probeNeedsItem alone, and a message from that detail")
    void typedRefusal() {
        ClientStepRoute.Reading reading = ClientStepRoute.read("hover 10 10 probe=true wait=done".split(" "));
        LogRecord record = ClientStepRoute.refusalRecord(reading);
        assertEquals(EventType.ERROR, record.getEventType());
        assertEquals("probeNeedsItem", record.getFields().get("detail"));
        assertEquals("Client step refused: badArguments (hover)", record.getFields().get("message"));
        String line = record.render();
        assertTrue(line.contains(" detail=probeNeedsItem"), line);
        assertFalse(line.contains("detail=detail="), line);
        assertEquals("/devtool client hover: badArguments, detail=probeNeedsItem"
                + " (probe=true needs item=<id> or item=none)", ClientStepRoute.refusalText(reading));
    }
}
