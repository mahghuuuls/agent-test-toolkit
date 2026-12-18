package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a picture request may ask, and that both sides read the same from the words between them. */
class PictureOptionsTest {

    @Test
    @DisplayName("the words come back the same, in one order, with colours in capitals")
    void roundTrip() {
        PictureOptions options = PictureOptions.parse(Arrays.asList("region=1,2,30,4", "tolerance=8",
                "find=#ff0000,#00Ff7f"));
        assertEquals("find=#FF0000,#00FF7F tolerance=8 region=1,2,30,4", options.toText());
        PictureOptions read = PictureOptions.parseText(options.toText());
        assertEquals(Arrays.asList(0xFF0000, 0x00FF7F), read.getColors());
        assertEquals(8, read.getTolerance());
        assertArrayEquals(new int[] {1, 2, 30, 4}, read.getRegion());
        assertEquals("region=0,0,16384,1", PictureOptions.parseText("region=0,0,16384,1").toText());
        assertTrue(PictureOptions.parseText("").isEmpty());
        assertEquals("", PictureOptions.parseText("").toText());
        assertFalse(read.isEmpty());
    }

    @Test
    @DisplayName("a region is counted from its anchor, at each of the nine points and at any size")
    void anchors() {
        PictureOptions options = PictureOptions.parseText("region=90,-35,40,20 anchor=bottom_center");
        assertEquals("region=90,-35,40,20 anchor=bottom_center", options.toText());
        assertEquals("region=90,-35,40,20 anchor=bottom_center",
                PictureOptions.parseText("anchor=bottom_center region=90,-35,40,20").toText());
        assertArrayEquals(new int[] {90, -35, 40, 20}, options.getRegion(), "as asked");
        assertArrayEquals(new int[] {303, 205, 40, 20}, options.regionIn(427, 240), "427 halved is 213");
        assertArrayEquals(new int[] {330, 235, 40, 20}, options.regionIn(480, 270));
        int[][] at = {{0, 0}, {50, 0}, {101, 0}, {0, 30}, {50, 30}, {101, 30}, {0, 60}, {50, 60}, {101, 60}};
        String[] names = {"top_left", "top_center", "top_right", "center_left", "center", "center_right",
                "bottom_left", "bottom_center", "bottom_right"};
        for (int i = 0; i < names.length; i++) {
            assertArrayEquals(new int[] {at[i][0] - 1, at[i][1] + 2, 3, 4},
                    PictureOptions.parseText("region=-1,2,3,4 anchor=" + names[i]).regionIn(101, 60), names[i]);
        }
        assertArrayEquals(new int[] {1, 2, 3, 4}, PictureOptions.parseText("region=1,2,3,4").regionIn(101, 60));
        assertNull(PictureOptions.parseText("find=#000001").regionIn(101, 60));
        for (String text : new String[] {"anchor=center", "find=#000001 anchor=center", "region=1,2,3,4 anchor=middle",
                "region=1,2,3,4 anchor=", "region=1,2,3,4 anchor=center anchor=center", "region=1,-2,3,4",
                "region=-0,2,3,4 anchor=center", "region=1,2,-3,4 anchor=center", "region=-16385,2,3,4 anchor=center"}) {
            assertNull(PictureOptions.parseText(text), text);
        }
    }

    @Test
    @DisplayName("burst, camera and clip come back the same, and only the first two kinds of words measure")
    void burstWords() {
        String text = "region=1,2,3,4 burst=14 every=2 camera=90,-12.5,4 clip=mp4,gif,sheet slow=10";
        PictureOptions options = PictureOptions.parseText(text);
        assertEquals(text, options.toText());
        assertEquals(14, options.getBurst());
        assertEquals(2, options.getEvery());
        assertArrayEquals(new double[] {90, -12.5, 4}, options.getCamera());
        assertEquals(Arrays.asList("mp4", "gif", "sheet"), options.getClips());
        assertEquals(1000, options.shownMillis(), "two ticks, ten times as long");
        assertTrue(options.measures());
        PictureOptions side = PictureOptions.parseText("camera=-0,90.00,1.50");
        assertEquals("camera=0,90,1.5", side.toText());
        assertFalse(side.measures());
        assertFalse(side.isEmpty());
        assertEquals(50, PictureOptions.parseText("burst=2 every=1 clip=gif").shownMillis());
    }

    @Test
    @DisplayName("words out of their limits or without the one they need are refused")
    void burstRefused() {
        assertNotNull(PictureOptions.parseText("burst=100 every=20 clip=sheet slow=20"));
        assertNotNull(PictureOptions.parseText("camera=-180,-90,1"));
        assertNotNull(PictureOptions.parseText("camera=180,90,16"));
        for (String text : new String[] {"burst=5", "every=5", "burst=1 every=1", "burst=101 every=1",
                "burst=5 every=0", "burst=5 every=21", "burst=05 every=1", "burst=5 every=1 burst=5",
                "clip=mp4", "slow=2", "burst=5 every=1 slow=2", "burst=5 every=1 clip=mp4 slow=21",
                "burst=5 every=1 clip=", "burst=5 every=1 clip=mp4,mp4", "burst=5 every=1 clip=avi",
                "camera=181,0,4", "camera=0,91,4", "camera=0,0,0.5", "camera=0,0,17", "camera=0,0",
                "camera=0,0,4,5", "camera=a,0,4", "camera=0,0,NaN", "camera=1e1,0,4", "camera=0,0,4 camera=0,0,4"}) {
            assertNull(PictureOptions.parseText(text), text);
        }
    }

    @Test
    @DisplayName("eight colours are the most; repeated, wrong and unknown words are refused")
    void refused() {
        String eight = "find=#000001,#000002,#000003,#000004,#000005,#000006,#000007,#000008";
        assertNotNull(PictureOptions.parseText(eight));
        assertNotNull(PictureOptions.parseText("find=#000001 tolerance=64"));
        for (String text : new String[] {eight + ",#000009", "find=#000001,#000001", "find=", "find=000001",
                "find=#00001", "find=#000001 find=#000002", "find=#000001 tolerance=65", "find=#000001 tolerance=-1",
                "find=#000001 tolerance=08", "tolerance=0", "tolerance=5", "region=1,2,3,4 tolerance=5",
                "region=1,2,3", "region=1,2,0,4", "region=-1,2,3,4", "region=1,2,3,4,5", "region=1,2,16385,4",
                "region=1,2,3,4 region=1,2,3,4", "color=#000001", "find", "=x", " find=#000001", "find=#000001  region=1,2,3,4"}) {
            assertNull(PictureOptions.parseText(text), text);
        }
    }
}
