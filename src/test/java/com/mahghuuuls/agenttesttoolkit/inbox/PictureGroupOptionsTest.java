package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of {@code screenshots}, and {@code client body}'s beside them. */
class PictureGroupOptionsTest {

    private static PictureGroupOptions parse(String line) {
        return PictureGroupOptions.parse(line.split(" "));
    }

    @Test
    @DisplayName("each player has its own camera or none")
    void members() {
        PictureGroupOptions read = parse("duel 10 Alex@90,-10,4.5 Bob hide=hud,chat waitTicks=60");
        assertEquals("duel", read.getLabel());
        assertEquals(10, read.getDelay());
        assertEquals("chat,hud", read.getHide());
        assertEquals(60, read.getWaitTicks());
        assertEquals("Alex", read.getMembers().get(0).getPlayer());
        assertEquals("90,-10,4.5", read.getMembers().get(0).getOptions().cameraText());
        assertTrue(read.getMembers().get(1).getOptions().isEmpty());
        assertEquals(200, parse("duel 0 Alex").getWaitTicks());
        assertEquals("duel-Alex", PictureGroupOptions.labelFor("duel", "Alex"));
    }

    @Test
    @DisplayName("1 to 8 different players, a label that leaves room for a name, and nothing unknown")
    void bounds() {
        assertNotNull(parse("a 0 a b c d e f g h"));
        for (String wrong : new String[] {"a 0", "a 0 a b c d e f g h i", "a 0 Alex alex", "a 601 Alex", "a x Alex",
                "a 0 Alex@90,0", "a 0 Alex@90,0,17", "a 0 Alex@", "a 0 @a", "a 0 Alex waitTicks=0",
                "a 0 Alex waitTicks=1201", "a 0 Alex hide=", "a 0 Alex hide=all", "a 0 Alex burst=4",
                "a 0 Alex hide=hud hide=chat", "a 0 Alex hide=hud Bob", "a 0 hide=hud", "a.b 0 Alex"}) {
            assertNull(parse(wrong), wrong);
        }
        String label = "0123456789012345678901234567890";
        assertNotNull(parse(label + " 0 Alex"), "31");
        assertNull(parse(label + "1 0 Alex"), "32");
    }

    @Test
    @DisplayName("the inbox answers it when its wait ends, and refuses the same lines")
    void inbox() {
        InboxRequest request = InboxRequest.parse("g1", "screenshots duel 0 Alex Bob@0,0,4");
        assertEquals("devtool screenshots duel 0 Alex Bob@0,0,4", request.getCommandLine());
        assertTrue(request.isWaited());
        assertNull(request.getWaitLine(), "the command waits itself");
        assertFalse(ServerInboxRules.needsPlayer(request), "it names its players");
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, InboxRequest.parse("g1", "screenshots duel 0").getRefusal());
    }

    @Test
    @DisplayName("client body takes a direction, a player, a delay and a picture")
    void body() {
        String[] words = "body -40.5 of=Alex delay=5 screenshot=turned".split(" ");
        InputOptions read = InputOptions.parse(words);
        assertEquals(-40.5, read.getYaw());
        assertEquals("Alex", read.getName());
        assertEquals(java.util.Arrays.asList(words), read.toWords());
        assertEquals("", InputOptions.parse(new String[] {"body", "40"}).getName());
        assertTrue(read.travelsAsInput());
        for (String wrong : new String[] {"body", "body north", "body 361", "body 40 Alex", "body 40 of=", "body 40 raw=true",
                "look 0 0 of=Alex"}) {
            assertNull(InputOptions.parse(wrong.split(" ")), wrong);
        }
    }
}
