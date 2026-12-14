package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The words of {@code client await screen [class] [timeoutTicks]}, read before the hold form, and
 * the screen wait it sends: parsed from the network message, never from typed words.
 */
class ScreenWaitOptionsTest {

    private static String[] words(String line) {
        return line.split(" ");
    }

    @Test
    @DisplayName("await screen alone waits 200 ticks for any screen")
    void defaults() {
        ClientWaitOptions.ScreenAwait await = ClientWaitOptions.parseScreenAwait(words("await screen"));
        assertNotNull(await);
        assertEquals("", await.getScreenClass());
        assertEquals(200, await.getTicks());
        assertEquals(220, ClientWaitOptions.screenAwaitTimeout(await.getTicks()), "the run's time limit has room");
    }

    @Test
    @DisplayName("a class, ticks, or both, up to 12000 ticks")
    void classAndTicks() {
        ClientWaitOptions.ScreenAwait both = ClientWaitOptions.parseScreenAwait(
                words("await screen net.minecraft.client.gui.inventory.GuiChest 12000"));
        assertEquals("net.minecraft.client.gui.inventory.GuiChest", both.getScreenClass());
        assertEquals(12000, both.getTicks());
        assertEquals(40, ClientWaitOptions.parseScreenAwait(words("await screen 40")).getTicks());
        assertEquals("a.B$Inner", ClientWaitOptions.parseScreenAwait(words("await screen a.B$Inner")).getScreenClass());
    }

    @Test
    @DisplayName("wrong words are refused rather than read as anything else")
    void refused() {
        for (String line : new String[] {"await screen 12001", "await screen 0", "await screen 040",
                "await screen a.B 40 more", "await screen 40 a.B", "await screen not-a-class",
                "await screen a.B a.C"}) {
            assertNull(ClientWaitOptions.parseScreenAwait(words(line)), line);
        }
        assertNull(ClientWaitOptions.parseScreenAwait(words("await use 40")), "the hold form is not the screen wait");
    }

    @Test
    @DisplayName("await screen is the screen wait before any binding of that name")
    void beforeHoldForm() {
        assertTrue(ClientWaitOptions.isScreenAwait(words("await screen")));
        assertTrue(ClientWaitOptions.isScreenAwait(words("await screen 12001")),
                "bad screen-wait words stay the screen wait's, so the hold form never reads them");
        assertFalse(ClientWaitOptions.isScreenAwait(words("await use")));
        assertFalse(ClientWaitOptions.isScreenAwait(words("await")));
    }

    @Test
    @DisplayName("the screen wait's words go and come back the same, ticks always written")
    void messageRoundTrip() {
        ScreenOptions wait = ScreenOptions.screenWait("net.minecraft.client.gui.GuiChat", 40);
        assertEquals(Arrays.asList("screenWait", "net.minecraft.client.gui.GuiChat", "ticks=40"), wait.toWords());
        ScreenOptions back = ScreenOptions.parse(wait.toWords().toArray(new String[0]));
        assertNotNull(back);
        assertEquals("screenWait", back.getStep());
        assertEquals("net.minecraft.client.gui.GuiChat", back.getExpect());
        assertEquals(40, back.getTicks());
        ScreenOptions any = ScreenOptions.parse(words("screenWait ticks=200"));
        assertEquals("", any.getExpect());
        assertEquals(200, any.getTicks());
        assertEquals(Arrays.asList("screenWait", "ticks=200"), ScreenOptions.screenWait("", 200).toWords());
    }

    @Test
    @DisplayName("the message refuses what is out of bounds, and typed words never name the screen wait")
    void bounds() {
        assertNull(ScreenOptions.parse(words("screenWait ticks=12001")));
        assertNull(ScreenOptions.parse(words("screenWait ticks=0")));
        assertNull(ScreenOptions.parse(words("screenWait a.B ticks=40 delay=5")), "a wait takes no delay");
        assertNull(ScreenOptions.parse(words("screenWait not-a-class")));
        assertNull(ScreenOptions.screenWait("x y", 40));
        assertNull(ScreenOptions.screenWait("", 12001));
        assertTrue(ScreenOptions.isStep("screenWait"), "the client takes it from the message");
        assertFalse(ScreenOptions.STEPS.contains("screenWait"), "not listed among the typed steps");
        assertNull(ScreenOptions.read(words("screenWait ticks=40")).options, "never a typed step");
        assertFalse(ScreenOptions.needsLivingPlayer("screenWait"), "a dead player may wait for a screen");
    }
}
