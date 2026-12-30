package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import net.minecraft.command.CommandException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of {@code devtool walk}. */
class WalkSubCommandTest {

    private static WalkSubCommand.Request parse(String line) throws CommandException {
        return new WalkSubCommand().parse(line.split(" "));
    }

    @Test
    @DisplayName("add takes a named place and the rest of the line as its text, options or not")
    void add() throws CommandException {
        WalkSubCommand.Request request = parse("add ribs top@10,80.5,-20,90,30 Does player=x look like ribs?");
        assertEquals("ribs", request.label);
        assertEquals("top", request.place.getName());
        assertEquals("Does player=x look like ribs?", request.place.getText());
        assertEquals(10.5D, request.place.getX(), "a whole number is the middle of its block, as in tp");
        assertEquals(80.5D, request.place.getY());
        assertEquals(90.0F, request.place.getYaw());
        for (String bad : new String[] {"add ribs 1,2,3,0,0 text", "add ribs top@1,2,3,0,0", "add ribs top@1,2,3 text",
                "add ribs @1,2,3,0,0 text", "add a/b top@1,2,3,0,0 text", "add ribs top@~,2,3,0,0 text"}) {
            assertThrows(CommandException.class, () -> parse(bad), bad);
        }
        assertThrows(CommandException.class, () -> parse("add r t@1,2,3,0,0 " + new String(new char[201]).replace('\0', 'x')));
    }

    @Test
    @DisplayName("start reads its options and refuses what is out of range")
    void start() throws CommandException {
        WalkSubCommand.Request plain = parse("start ribs");
        assertEquals(72000, plain.limitTicks);
        assertEquals("", plain.keys);
        assertFalse(plain.waitDone);
        WalkSubCommand.Request all = parse("start ribs player=Alex keys=numpad limitTicks=1200 wait=done");
        assertEquals("Alex", all.player);
        assertEquals("numpad", all.keys);
        assertEquals(1200, all.limitTicks);
        assertTrue(all.waitDone);
        for (String bad : new String[] {"start", "start a b", "start a keys=wasd", "start a limitTicks=1199",
                "start a limitTicks=144001", "start a wait=arrived", "stop now", "go"}) {
            assertThrows(CommandException.class, () -> parse(bad), bad);
        }
    }

    @Test
    @DisplayName("the inbox takes the same words and waits only with wait=done")
    void inbox() {
        InboxRequest add = InboxRequest.parse("a", "walk add ribs top@1,2,3,0,0 Is it right?");
        assertEquals("devtool walk add ribs top@1,2,3,0,0 Is it right?", add.getCommandLine());
        assertFalse(InboxRequest.parse("b", "walk start ribs player=Alex").isWaited());
        assertTrue(InboxRequest.parse("c", "walk start ribs player=Alex wait=done").isWaited());
        for (String bad : new String[] {"walk", "walk add ribs", "walk start", "walk go x"}) {
            assertEquals("badArguments", InboxRequest.parse("d", bad).getRefusal(), bad);
        }
    }

    @Test
    void anOldClientIsRefusedAsAClientStepNamingBothVersions() {
        CommandException refused = WalkSubCommand.noClient("Alex", true, "1.16.0");
        assertEquals("devtool.client.noClient", refused.getMessage());
        assertEquals("Alex (client toolkit 1.16.0, a tour to answer needs 1.17.0)", refused.getErrorObjects()[0]);
        assertEquals("Alex", WalkSubCommand.noClient("Alex", false, null).getErrorObjects()[0]);
    }
}
