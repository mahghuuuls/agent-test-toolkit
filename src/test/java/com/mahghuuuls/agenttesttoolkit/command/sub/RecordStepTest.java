package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of {@code client record}, who may get them, and what its answer carries. */
class RecordStepTest {

    private static InputOptions parse(String line) {
        return InputOptions.parse(line.split(" "));
    }

    @Test
    @DisplayName("every kind starts and ends, all end together, and seconds go from 1 to 600 with 60 by default")
    void words() {
        for (String kind : InputOptions.RECORD_KINDS) {
            InputOptions on = parse("record " + kind + " on");
            assertEquals(kind, on.getName());
            assertEquals("on", on.getMode());
            assertEquals(60, on.getSeconds());
            assertEquals("off", parse("record " + kind + " off").getMode());
        }
        InputOptions all = parse("record off");
        assertEquals("", all.getName());
        assertEquals("off", all.getMode());
        assertEquals(1, parse("record sounds on seconds=1").getSeconds());
        assertEquals(599, parse("record sounds on seconds=599").getSeconds());
        assertEquals(600, parse("record sounds on seconds=600").getSeconds());
        for (String line : new String[] {"record", "record on", "record sounds", "record music on", "record sounds maybe",
                "record sounds on seconds=0", "record sounds on seconds=601", "record sounds on seconds=05",
                "record sounds off seconds=5", "record off seconds=5", "record sounds on delay=5",
                "record sounds on screenshot=a", "record off sounds"}) {
            assertNull(parse(line), line);
        }
    }

    @Test
    @DisplayName("pose takes one player name or none, and no option")
    void pose() {
        assertEquals("", parse("pose").getName());
        assertEquals("Player_2", parse("pose Player_2").getName());
        assertEquals(Arrays.asList("pose", "Player_2"), parse("pose Player_2").toWords());
        assertEquals(Arrays.asList("pose"), parse("pose").toWords());
        for (String line : new String[] {"pose @a", "pose a b", "pose delay=5", "pose A screenshot=x",
                "pose ThisNameIsTooLong17"}) {
            assertNull(parse(line), line);
        }
        ClientStepRoute route = ClientStepRoute.of("pose wait=done".split(" "));
        assertArrayEquals(ToolkitChannel.VERSION_1_14_0,
                ClientRequestGate.neededVersion(ClientRequestGate.Step.inputStep(route.input)));
    }

    @Test
    @DisplayName("the words the server sends are read back the same")
    void roundTrip() {
        for (String line : new String[] {"record off", "record sounds off", "record frames on", "record sounds on seconds=5"}) {
            assertEquals(Arrays.asList(line.split(" ")), parse(line).toWords());
        }
        assertEquals(Arrays.asList("record", "sounds", "on"), parse("record sounds on seconds=60").toWords());
    }

    @Test
    @DisplayName("it goes to a 1.14.0 client, a dead player's too, and an older one is refused with the version needed")
    void gate() {
        ClientStepRoute route = ClientStepRoute.of("record sounds on seconds=5 wait=done".split(" "));
        assertNotNull(route);
        assertEquals(ClientStepRoute.Message.INPUT, route.message);
        ClientRequestGate.Step step = ClientRequestGate.Step.inputStep(route.input);
        assertArrayEquals(ToolkitChannel.VERSION_1_14_0, ClientRequestGate.neededVersion(step));
        assertEquals(ClientRequestGate.Refusal.CLIENT_TOO_OLD, ClientRequestGate.refusal(step,
                new ClientRequestGate.Facts(false, false, true, Boolean.TRUE, "1.13.0")));
        assertNull(ClientRequestGate.refusal(step,
                new ClientRequestGate.Facts(true, false, true, Boolean.TRUE, "1.14.0")), "it changes nothing in the world");
    }

    @Test
    @DisplayName("an older server gets none of the answer's new fields")
    void answer() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("kind", "sounds");
        fields.put("seconds", "5");
        fields.put("stopped", "0");
        fields.put("poseOf", "Player2");
        assertEquals(fields, ClientActionReport.fieldsFor("1.14.0", fields));
        assertTrue(ClientActionReport.fieldsFor("1.13.0", fields).isEmpty());
    }
}
