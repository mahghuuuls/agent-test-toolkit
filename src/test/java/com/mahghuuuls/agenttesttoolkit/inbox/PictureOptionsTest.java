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
