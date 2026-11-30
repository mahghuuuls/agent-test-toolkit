package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of the 1.11.0 screen steps: a hover, the pointer, and a click's route. */
class PointerStepOptionsTest {

    private static ScreenOptions parse(String line) {
        return ScreenOptions.parse(line.split(" "));
    }

    private static void assertRoundTrip(String line) {
        ScreenOptions first = parse(line);
        assertNotNull(first, line);
        ScreenOptions again = ScreenOptions.parse(first.toWords().toArray(new String[0]));
        assertNotNull(again, "read back: " + first.toWords());
        assertEquals(first.toWords(), again.toWords(), line);
    }

    @Test
    @DisplayName("a hover is a point, 20 ticks by default, with its own options")
    void hover() {
        ScreenOptions plain = parse("hover 30 41");
        assertEquals("hover", plain.getStep());
        assertEquals(30, plain.getX());
        assertEquals(41, plain.getY());
        assertEquals(ScreenOptions.DEFAULT_HOVER_TICKS, plain.getTicks());
        assertEquals("", plain.getItem());
        assertFalse(plain.isPark());
        assertEquals(Arrays.asList("hover", "30", "41"), plain.toWords());

        ScreenOptions full = parse("hover 30 41 ticks=200 item=minecraft:stone park=true screenshot=chest_tip "
                + "screenshotHide=chat expect=net.minecraft.client.gui.inventory.GuiChest delay=3");
        assertNotNull(full);
        assertEquals(200, full.getTicks());
        assertEquals("minecraft:stone", full.getItem());
        assertTrue(full.isPark());
        assertEquals("chest_tip", full.getScreenshot());
        assertEquals("chat", full.getScreenshotHide());
        assertEquals("net.minecraft.client.gui.inventory.GuiChest", full.getExpect());
        assertEquals(3, full.getDelay());
        assertEquals("none", parse("hover 1 1 item=none").getItem());
        assertRoundTrip("hover 30 41 ticks=5 item=none park=true screenshot=a");
        assertRoundTrip("hover 0 0");
    }

    @Test
    @DisplayName("a hover refuses what it cannot do")
    void hoverRefusals() {
        assertNull(parse("hover 30"), "one coordinate");
        assertNull(parse("hover -1 4"), "a negative point");
        assertNull(parse("hover 8193 4"), "past the farthest position");
        assertNull(parse("hover 1 1 ticks=0"));
        assertNull(parse("hover 1 1 ticks=201"));
        assertNull(parse("hover 1 1 ticks=05"), "a leading zero");
        assertNull(parse("hover 1 1 item=stone"), "an id without its namespace");
        assertNull(parse("hover 1 1 item=Minecraft:Stone"), "ids are lower case");
        assertNull(parse("hover 1 1 park=false"), "park is only asked for");
        assertNull(parse("hover 1 1 screenshot=a screenshotDelay=5"), "the picture is at the last tick");
        assertNull(parse("hover 1 1 route=queue"), "a hover has no route");
        assertNull(parse("hover 1 1 ticks=5 ticks=6"), "a key twice");
    }

    @Test
    @DisplayName("the pointer is parked or released, with at most a wait before it")
    void pointer() {
        assertEquals("park", parse("pointer park").getPointerAction());
        assertEquals("release", parse("pointer release").getPointerAction());
        assertEquals(4, parse("pointer park delay=4").getDelay());
        assertRoundTrip("pointer release delay=2");
        assertNull(parse("pointer"));
        assertNull(parse("pointer hold"));
        assertNull(parse("pointer park screenshot=a"));
        assertNull(parse("pointer park expect=a.B"));
    }

    @Test
    @DisplayName("a click names its route or leaves it to the client; the label ends at route=")
    void clickRoute() {
        assertEquals("", parse("click slot 0").getRoute());
        assertEquals("queue", parse("click slot 0 shift route=queue").getRoute());
        assertEquals("direct", parse("click at 4 5 right route=direct").getRoute());
        ScreenOptions label = parse("click button label=Open Backpack route=direct");
        assertEquals("Open Backpack", label.getLabel());
        assertEquals("direct", label.getRoute());
        assertRoundTrip("click slot 2 key=3 route=queue");
        assertRoundTrip("click button label=Done route=direct expect=a.B");
        assertNull(parse("click slot 0 route=event"), "the world click's other routes are not a screen's");
        assertNull(parse("scroll 2 route=queue"), "a scroll is always queued");
        assertEquals(Arrays.asList("click", "slot", "0"), parse("click slot 0").toWords(),
                "a click without a route is written as before");
    }

    @Test
    @DisplayName("hover and pointer are screen steps that a dead player may take, and they take a bundle's wait")
    void stepsAndWaits() {
        assertTrue(ScreenOptions.isStep("hover") && ScreenOptions.isStep("pointer"));
        assertFalse(ScreenOptions.needsLivingPlayer("hover"));
        assertFalse(ScreenOptions.needsLivingPlayer("pointer"));
        assertTrue(ScreenOptions.needsLivingPlayer("click"));
        ClientWaitOptions wait = ClientWaitOptions.split("hover 1 1 wait=done waitTicks=40".split(" "));
        assertNotNull(wait);
        assertEquals("done", wait.getWait());
        assertEquals(Arrays.asList("hover", "1", "1"), Arrays.asList(wait.getWords()));
        assertNotNull(ClientWaitOptions.split("pointer park wait=started".split(" ")));
    }
}
