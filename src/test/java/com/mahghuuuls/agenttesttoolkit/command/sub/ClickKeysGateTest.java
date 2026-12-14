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
 * A button or point click holding modifier keys, from what a person types to the gate: it needs a
 * 1.13.0 client and is refused at once to an older one with both versions; the same click without
 * keys, and a slot click's shift, keep their versions; and a key written as an option is refused
 * with a detail naming the bare word.
 */
class ClickKeysGateTest {

    private static Facts client(String version) {
        return new Facts(false, false, true, Boolean.TRUE, version);
    }

    private static ClientRequestGate.Step gateStep(String line) {
        ClientStepRoute route = ClientStepRoute.of(line.split(" "));
        assertNotNull(route, line);
        return route.gateStep(false);
    }

    @Test
    @DisplayName("click button or click at with shift, ctrl or alt is refused to a 1.12.0 client naming 1.13.0, and sent to a 1.13.0 one")
    void keysNeed1130() {
        for (String line : new String[] {"click button 4 shift", "click button ctrl alt label=Select World", "click button shift 4",
                "click at 10 20 right alt route=queue", "click at 10 20 shift wait=done"}) {
            ClientRequestGate.Step step = gateStep(line);
            assertArrayEquals(ToolkitChannel.VERSION_1_13_0, ClientRequestGate.neededVersion(step), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, ClientRequestGate.refusal(step, client("1.12.0")), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, ClientRequestGate.refusal(step, client("1.9.0")), line);
            assertNull(ClientRequestGate.refusal(step, client("1.13.0")), line);
        }
        Object[] arguments = ClientRequestGate.arguments(Refusal.CLIENT_TOO_OLD, "Alex", "1.12.0",
                gateStep("click button 4 shift"));
        assertEquals("Alex (client toolkit 1.12.0, this step needs 1.13.0)", arguments[0]);
        assertEquals("1.13.0", arguments[2]);
        assertEquals(ClientSubCommand.KEY_NO_CLIENT, Refusal.CLIENT_TOO_OLD.key);
    }

    @Test
    @DisplayName("without keys a button or point click keeps its version, and a slot click's shift keeps its own")
    void otherClicksKeepTheirVersions() {
        assertArrayEquals(ToolkitChannel.VERSION_1_9_0, ClientRequestGate.neededVersion(gateStep("click button 4")));
        assertArrayEquals(ToolkitChannel.VERSION_1_9_0,
                ClientRequestGate.neededVersion(gateStep("click button label=Hold shift")), "a label ending in shift holds no keys");
        assertArrayEquals(ToolkitChannel.VERSION_1_9_0, ClientRequestGate.neededVersion(gateStep("click at 1 2 right")));
        assertArrayEquals(ToolkitChannel.VERSION_1_11_0,
                ClientRequestGate.neededVersion(gateStep("click at 1 2 route=direct")));
        assertArrayEquals(ToolkitChannel.VERSION_1_9_0, ClientRequestGate.neededVersion(gateStep("click slot 3 shift")));
        assertNull(ClientRequestGate.refusal(gateStep("click slot 3 shift"), client("1.9.0")));
    }

    @Test
    @DisplayName("the typed click button 4 shift=true is no step: badArguments with detail=bareWord:shift and the bare word named")
    void typedBareWord() {
        ClientStepRoute.Reading reading = ClientStepRoute.read("click button 4 shift=true".split(" "));
        assertNull(reading.route);
        assertEquals("bareWord:shift", reading.detail);
        assertEquals("/devtool client click: badArguments, detail=bareWord:shift"
                + " (write shift as a bare word, not shift=<value>)", ClientStepRoute.refusalText(reading));
        assertEquals("bareWord:ctrl", ClientStepRoute.read("click at 1 2 ctrl=true wait=done".split(" ")).detail);
        assertNull(ClientStepRoute.read("click slot 1 shift=true".split(" ")).detail, "a slot click is unchanged");
    }
}
