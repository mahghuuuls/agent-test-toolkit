package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Facts;
import com.mahghuuuls.agenttesttoolkit.command.sub.ClientRequestGate.Refusal;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The 1.13.0 words of the client steps, from what a person types to the gate: a hover holding
 * modifier keys needs a 1.13.0 client and is refused at once to an older one with both versions;
 * a modifier key written as an option is refused with a detail naming the bare word; and the
 * picture label each kind of step carries, which the server keeps for {@code await screenshot}.
 */
class VersionThirteenGateTest {

    private static Facts client(String version) {
        return new Facts(false, false, true, Boolean.TRUE, version);
    }

    private static ClientRequestGate.Step gateStep(String line) {
        ClientStepRoute route = ClientStepRoute.of(line.split(" "));
        assertNotNull(route, line);
        return route.gateStep(false);
    }

    @Test
    @DisplayName("a hover with shift, ctrl or alt is refused to a 1.12.0 client and sent to a 1.13.0 one")
    void hoverKeysNeed1130() {
        for (String line : new String[] {"hover 10 10 shift", "hover 10 10 ctrl alt ticks=40",
                "hover 10 10 shift item=minecraft:stone probe=true wait=done"}) {
            assertEquals(Refusal.CLIENT_TOO_OLD, ClientRequestGate.refusal(gateStep(line), client("1.12.0")), line);
            assertEquals(Refusal.CLIENT_TOO_OLD, ClientRequestGate.refusal(gateStep(line), client("1.11.0")), line);
            assertNull(ClientRequestGate.refusal(gateStep(line), client("1.13.0")), line);
            assertArrayEquals(ToolkitChannel.VERSION_1_13_0, ClientRequestGate.neededVersion(gateStep(line)), line);
        }
        assertArrayEquals(ToolkitChannel.VERSION_1_11_0, ClientRequestGate.neededVersion(gateStep("hover 10 10")),
                "a hover without keys keeps its version");
        assertArrayEquals(ToolkitChannel.VERSION_1_9_0,
                ClientRequestGate.neededVersion(gateStep("tooltip container 3 shift")),
                "the container tooltip's keys keep theirs");
        Object[] arguments = ClientRequestGate.arguments(Refusal.CLIENT_TOO_OLD, "Alex", "1.12.0",
                gateStep("hover 10 10 shift"));
        assertEquals("Alex (client toolkit 1.12.0, this step needs 1.13.0)", arguments[0]);
        assertEquals("1.13.0", arguments[2]);
        assertEquals(ClientSubCommand.KEY_NO_CLIENT, Refusal.CLIENT_TOO_OLD.key);
    }

    @Test
    @DisplayName("the typed tooltip 0 shift=true is no step: badArguments with detail=bareWord:shift, and a message naming the bare word")
    void typedBareWordRefusal() {
        ClientStepRoute.Reading reading = ClientStepRoute.read("tooltip 0 shift=true".split(" "));
        assertNull(reading.route);
        assertEquals("tooltip", reading.step);
        assertEquals("bareWord:shift", reading.detail);
        assertEquals("/devtool client tooltip: badArguments, detail=bareWord:shift"
                + " (write shift as a bare word, not shift=<value>)", ClientStepRoute.refusalText(reading));
        LogRecord record = ClientStepRoute.refusalRecord(reading);
        assertEquals("bareWord:shift", record.getFields().get("detail"));

        for (String line : new String[] {"Tooltip container 3 ctrl=true wait=done", "hover 10 10 alt=true wait=done"}) {
            ClientStepRoute.Reading other = ClientStepRoute.read(line.split(" "));
            assertNull(other.route, line);
            assertNotNull(other.detail, line);
        }
        assertNotNull(ClientStepRoute.of("tooltip 0 shift".split(" ")), "the bare word is a step");
    }

    @Test
    @DisplayName("each kind of step names the picture it takes, and a lifecycle step none")
    void screenshotLabels() {
        assertEquals("s1", ClientStepRoute.of("click slot 0 screenshot=s1 screenshotDelay=5 wait=done".split(" "))
                .screenshot());
        assertEquals("h1", ClientStepRoute.of("hover 10 10 screenshot=h1 wait=done".split(" ")).screenshot());
        assertEquals("u1", ClientStepRoute.of("use screenshot=u1".split(" ")).screenshot());
        assertEquals("k1", ClientStepRoute.of("key key.jump press screenshot=k1".split(" ")).screenshot());
        assertEquals("", ClientStepRoute.of("use".split(" ")).screenshot());
        assertEquals("", ClientStepRoute.of("respawn".split(" ")).screenshot());
    }
}
