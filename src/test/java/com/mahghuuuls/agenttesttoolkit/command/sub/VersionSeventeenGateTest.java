package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words that need a 1.17.0 client, and how they are read. */
class VersionSeventeenGateTest {

    private static PictureOptions picture(String words) {
        return PictureOptions.parseText(words);
    }

    private static InputOptions step(String line) {
        return InputOptions.parse(line.split(" "));
    }

    @Test
    @DisplayName("a picture that refuses a block's view is refused to a 1.16.0 client by both versions")
    void refuseInBlock() {
        Object[] refused = ScreenshotSubCommand.tooOld("Steve", "1.16.0", "", picture("refuseInBlock=true"));
        assertTrue(Arrays.toString(refused).contains("1.16.0") && Arrays.toString(refused).contains("1.17.0"));
        assertNull(ScreenshotSubCommand.tooOld("Steve", "1.17.0", "", picture("refuseInBlock=true")));
        assertNull(ScreenshotSubCommand.tooOld("Steve", "1.16.0", "", picture("land=0,0")));
        assertEquals("land=5,6 refuseInBlock=true", picture("refuseInBlock=true land=5,6").toText());
        assertFalse(picture("refuseInBlock=true").isEmpty());
        for (String wrong : new String[] {"refuseInBlock=false", "refuseInBlock=", "refuseInBlock=true refuseInBlock=true"}) {
            assertNull(picture(wrong), wrong);
        }
    }

    @Test
    @DisplayName("distance takes 2 to 32 or reset, and is sent as it was asked")
    void distance() {
        assertEquals(16, step("distance 16").getDistance());
        assertEquals(Arrays.asList("distance", "32"), step("distance 32").toWords());
        assertEquals(Arrays.asList("distance", "reset"), step("distance reset").toWords());
        for (String line : new String[] {"distance 2 wait=done", "distance reset wait=done waitTicks=40"}) {
            assertNotNull(ClientStepRoute.of(line.split(" ")).input, line);
        }
        for (String wrong : new String[] {"distance", "distance 1", "distance 33", "distance 04", "distance 3.5",
                "distance -4", "distance far", "distance 8 8", "distance 8 delay=4", "distance 8 screenshot=a"}) {
            assertNull(step(wrong), wrong);
        }
        assertArrayEquals(ToolkitChannel.VERSION_1_17_0,
                ClientRequestGate.neededVersion(ClientRequestGate.Step.inputStep(step("distance 8"))));
        assertFalse(InputOptions.needsLivingPlayer(InputOptions.DISTANCE));
    }

    @Test
    @DisplayName("a tour that refuses a block's view needs a 1.17.0 client; another one 1.16.0")
    void tour() throws Exception {
        String place = "1.5,64,2.5,0,0";
        assertArrayEquals(ToolkitChannel.VERSION_1_16_0,
                new TourSubCommand().parse(new String[] {"t", place}).neededVersion());
        assertArrayEquals(ToolkitChannel.VERSION_1_17_0,
                new TourSubCommand().parse(new String[] {"t", place, "refuseInBlock=true"}).neededVersion());
    }

    @Test
    @DisplayName("a slot named by its item needs a 1.17.0 client; by its number it does not")
    void slotByItem() {
        for (String line : new String[] {"click slot item=minecraft:bone", "tooltip container item=minecraft:bone"}) {
            assertArrayEquals(ToolkitChannel.VERSION_1_17_0, ClientRequestGate.neededVersion(
                    ClientRequestGate.Step.screenStep(ScreenOptions.parse(line.split(" ")))), line);
        }
        assertFalse(Arrays.equals(ToolkitChannel.VERSION_1_17_0, ClientRequestGate.neededVersion(
                ClientRequestGate.Step.screenStep(ScreenOptions.parse("click slot 5".split(" "))))));
    }
}
