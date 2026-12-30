package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import com.mahghuuuls.agenttesttoolkit.tour.TourPlace;
import net.minecraft.command.CommandException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TourSubCommandTest {

    private final TourSubCommand command = new TourSubCommand();

    private TourSubCommand.Request parse(String line) throws CommandException {
        return command.parse(line.split(" "));
    }

    private void wrong(String line) {
        assertThrows(CommandException.class, () -> parse(line), line);
    }

    private static String places(int count) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count; i++) {
            out.append(' ').append(i).append(",64,0,0,0");
        }
        return out.toString();
    }

    @Test
    @DisplayName("places are read as the game's teleport reads them, and labelled by name or number")
    void reads() throws CommandException {
        TourSubCommand.Request request = parse("hut 10,64,-20,90,0 top@10.25,80.5,-20.75,-45.5,30 player=Alex hide=hud landTicks=0");
        TourPlace first = request.places.get(0);
        assertEquals("hut-1", first.getLabel());
        assertEquals(10.5D, first.getX());
        assertEquals(64.0D, first.getY());
        assertEquals(-19.5D, first.getZ());
        TourPlace second = request.places.get(1);
        assertEquals("hut-top", second.getLabel());
        assertEquals(10.25D, second.getX());
        assertEquals(-20.75D, second.getZ());
        assertEquals(-45.5F, second.getYaw());
        assertEquals(30.0F, second.getPitch());
        assertEquals("Alex", request.player);
        assertEquals("hud", request.hide);
        assertEquals(0, request.landTicks);
        assertEquals(200, parse("hut 0,0,0,0,0").landTicks);
        assertNull(parse("stop").label);
        assertEquals("Alex", parse("stop player=Alex").player);
    }

    @Test
    @DisplayName("1 to 64 places; wrong places, names, labels and options are refused")
    void refuses() throws CommandException {
        assertEquals(64, parse("t" + places(64)).places.size());
        wrong("t" + places(65));
        wrong("t");
        wrong("t 1,2,3,4");
        wrong("t 1,2,3,4,5,6");
        wrong("t ~,64,0,0,0");
        wrong("t 0,~1,0,0,0");
        wrong("t 0,64,0,0,91");
        wrong("t 0,5000,0,0,0");
        wrong("t x,64,0,0,0");
        wrong("t @0,64,0,0,0");
        wrong("t a@0,64,0,0,0 A@1,64,0,0,0");
        wrong("t 2@0,64,0,0,0 1,64,0,0,0");
        wrong("t a.b@0,64,0,0,0");
        wrong("t " + new String(new char[47]).replace('\0', 'a') + "@0,64,0,0,0");
        wrong("t 0,64,0,0,0 landTicks=1201");
        wrong("t 0,64,0,0,0 hide=none");
        wrong("t 0,64,0,0,0 player=Alex 1,64,0,0,0");
        wrong("stop 0,64,0,0,0");
        wrong("stop landTicks=1");
    }

    @Test
    @DisplayName("the land waited for is one chunk less around than the server's view distance")
    void land() {
        TourPlace place = new TourPlace("t-1", 100.5D, 64, -0.5D, 0, 0);
        assertArrayEquals(new int[] {3, -4, 9, 2}, TourGround.landAround(place, 4, 60, false).getLandChunks());
        assertEquals(60, TourGround.landAround(place, 4, 60, false).getLandTicks());
        assertEquals(63, TourGround.landAround(place, 32, 1, false).getLandChunks()[2]
                - TourGround.landAround(place, 32, 1, false).getLandChunks()[0] + 1);
        assertTrue(TourGround.landAround(place, 10, 0, false).isEmpty());
        assertTrue(TourGround.landAround(place, 10, 0, true).isRefuseInBlock());
        assertFalse(TourGround.landAround(place, 4, 60, false).isRefuseInBlock());
    }

    @Test
    @DisplayName("an inbox takes a list of 64 places and answers when the tour is over; a stop is answered at once")
    void inbox() {
        StringBuilder line = new StringBuilder("tour castle");
        for (int i = 0; i < 64; i++) {
            line.append(" -1234.5,120.5,-1234.5,").append(100 + i).append(",30");
        }
        InboxRequest request = InboxRequest.parse("a", line.toString());
        assertTrue(line.length() > 512);
        assertTrue(request.isAccepted());
        assertTrue(request.isWaited());
        assertEquals("devtool " + line, request.getCommandLine());
        InboxRequest stop = InboxRequest.parse("b", "tour stop player=Alex");
        assertTrue(stop.isAccepted());
        assertFalse(stop.isWaited());
        assertEquals("badArguments", InboxRequest.parse("c", "tour castle").getRefusal());
        assertEquals("badArguments", InboxRequest.parse("d", "tour stop 1,2,3,4,5 player=Alex").getRefusal());
    }
}
