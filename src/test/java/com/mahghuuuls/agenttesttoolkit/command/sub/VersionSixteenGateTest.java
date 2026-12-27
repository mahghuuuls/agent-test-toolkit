package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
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

/** The words that need a 1.16.0 client, how they are read, and that all else still needs only what it did. */
class VersionSixteenGateTest {

    private static PictureOptions picture(String words) {
        return PictureOptions.parseText(words);
    }

    private static InputOptions step(String line) {
        return InputOptions.parse(line.split(" "));
    }

    @Test
    @DisplayName("a picture that waits for land is refused to a 1.15.0 client by both versions; others are not")
    void land() {
        Object[] refused = ScreenshotSubCommand.tooOld("Steve", "1.15.0", "", picture("land=0,0"));
        assertTrue(Arrays.toString(refused).contains("1.15.0") && Arrays.toString(refused).contains("1.16.0"));
        assertNull(ScreenshotSubCommand.tooOld("Steve", "1.16.0", "", picture("land=0,0")));
        assertNull(ScreenshotSubCommand.tooOld("Steve", "1.15.0", "hud", picture("camera=0,0,4")));
    }

    @Test
    @DisplayName("land is a point or two corners in any order, at most 65 chunks across, and is sent as it was asked")
    void landWords() {
        assertArrayEquals(new int[] {-1, 6, -1, 6}, picture("land=-1,100").getLandChunks());
        assertArrayEquals(new int[] {-1, 0, 3, 2}, picture("land=50,-0,-9,40".replace("-0", "0")).getLandChunks());
        assertEquals(200, picture("land=0,0").getLandTicks());
        assertEquals("burst=3 every=2 land=5,6,7,8 landTicks=40", picture("landTicks=40 land=5,6,7,8 every=2 burst=3").toText());
        assertFalse(picture("land=0,0").isEmpty());
        assertNotNull(picture("land=0,0,1039,1039"));
        for (String wrong : new String[] {"land=0", "land=0,0,1", "land=a,0", "land=0,0 land=1,1", "landTicks=20",
                "land=0,0 landTicks=0", "land=0,0 landTicks=1201", "land=0,0,1040,0", "land=30000001,0", "land=01,0"}) {
            assertNull(picture(wrong), wrong);
        }
        assertTrue(new ScreenshotRequest("a", 0, 1, "", picture("land=-5,6")).isValid());
    }

    @Test
    @DisplayName("a frames recording that waits for players needs 1.16.0; without them 1.14.0")
    void players() {
        assertArrayEquals(ToolkitChannel.VERSION_1_16_0, ClientRequestGate.neededVersion(
                ClientRequestGate.Step.inputStep(step("record frames on players=3"))));
        assertArrayEquals(ToolkitChannel.VERSION_1_14_0, ClientRequestGate.neededVersion(
                ClientRequestGate.Step.inputStep(step("record frames on seconds=5"))));
        InputOptions read = step("record frames on playersTicks=40 seconds=9 players=200");
        assertEquals(Arrays.asList("record", "frames", "on", "seconds=9", "players=200", "playersTicks=40"), read.toWords());
        assertEquals(200, step("record frames on players=1").getPlayersTicks());
        for (String wrong : new String[] {"record frames on players=0", "record frames on players=201",
                "record frames on playersTicks=20", "record input on players=1", "record frames off players=1",
                "record frames on players=1 playersTicks=1201"}) {
            assertNull(step(wrong), wrong);
        }
    }
}
