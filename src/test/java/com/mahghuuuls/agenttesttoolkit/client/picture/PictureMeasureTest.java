package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Counts, boxes, the mean and the hash over made pictures. */
class PictureMeasureTest {

    private static final int BAR = 0xCC3300;

    /** A picture of this size in GUI points with a 20 by 5 bar at 7, 3; the highest byte is set, as Java gives it. */
    private static int[] withBar(int guiWidth, int guiHeight, int scale) {
        int[] pixels = new int[guiWidth * scale * guiHeight * scale];
        Arrays.fill(pixels, 0xFF102030);
        for (int y = 3 * scale; y < 8 * scale; y++) {
            for (int x = 7 * scale; x < 27 * scale; x++) {
                pixels[y * guiWidth * scale + x] = 0xFF000000 | BAR;
            }
        }
        return pixels;
    }

    private static PictureMeasure measure(int[] pixels, int width, int height, int scale, String options) {
        return new PictureMeasure(pixels, width, height, scale, PictureOptions.parseText(options));
    }

    @Test
    @DisplayName("a 20 by 5 bar at scales 1 to 4: 100 pixels a scale squared, solid, the box in pixels")
    void barAtEachScale() {
        for (int scale = 1; scale <= 4; scale++) {
            PictureMeasure.Found bar = measure(withBar(40, 20, scale), 40 * scale, 20 * scale, scale,
                    "find=#CC3300").found.get(0);
            assertEquals(100 * scale * scale, bar.count);
            assertTrue(bar.isSolid());
            assertArrayEquals(new int[] {7, 3, 26, 7},
                    new int[] {bar.left / scale, bar.top / scale, bar.right / scale, bar.bottom / scale});
            assertEquals(27 * scale - 1, bar.right, "the last pixel itself");
        }
    }

    @Test
    @DisplayName("the same anchored region finds the same bar at two sizes and two scales, and may leave the picture")
    void anchored() {
        // The bar's left top corner, 7 and 3, is 13 left of the middle and 17 above the bottom of 40 by 20.
        String asked = "find=#CC3300 region=-13,-17,20,5 anchor=bottom_center";
        PictureMeasure small = measure(withBar(40, 20, 1), 40, 20, 1, asked);
        assertArrayEquals(new int[] {7, 3, 20, 5}, small.region);
        assertTrue(small.found.get(0).isSolid());
        assertEquals(100, small.found.get(0).count);
        PictureMeasure large = measure(withBar(40, 20, 3), 120, 60, 3, asked);
        assertArrayEquals(new int[] {21, 9, 60, 15}, large.area);
        assertEquals(900, large.found.get(0).count);
        assertEquals(120, large.width);
        assertEquals(60, large.height);
        for (String out : new String[] {"region=-1,0,5,5 anchor=top_left", "region=0,-1,5,5 anchor=top_left",
                "region=-4,0,5,5 anchor=center_right", "region=0,0,1,1 anchor=bottom_left"}) {
            assertTrue(measure(withBar(40, 20, 1), 40, 20, 1, out).outside, out);
        }
        assertFalse(measure(withBar(40, 20, 1), 40, 20, 1, "region=-5,-5,5,5 anchor=bottom_right").outside);
    }

    @Test
    @DisplayName("a hole makes it not solid, an absent colour has no box, and only the region is searched")
    void holesAndRegion() {
        int[] pixels = withBar(40, 20, 2);
        pixels[8 * 80 + 20] = 0;
        PictureMeasure whole = measure(pixels, 80, 40, 2, "find=#CC3300,#FFFFFF");
        assertEquals(399, whole.found.get(0).count);
        assertFalse(whole.found.get(0).isSolid());
        assertEquals(0, whole.found.get(1).count);
        assertFalse(whole.found.get(1).isSolid());
        assertNull(whole.hash, "no region asked");
        PictureMeasure part = measure(pixels, 80, 40, 2, "find=#CC3300 region=20,0,10,20");
        assertEquals(7 * 5 * 4, part.found.get(0).count);
        assertEquals(40, part.found.get(0).left, "places are those of the whole picture");
    }

    @Test
    @DisplayName("the tolerance holds for red, green and blue each, both ways, its edge included")
    void tolerance() {
        int[] pixels = {0x646464, 0x6E5A64, 0x6F6464, 0x64645A, 0x646459};
        assertEquals(3, measure(pixels, 5, 1, 1, "find=#646464 tolerance=10").found.get(0).count);
        assertEquals(1, measure(pixels, 5, 1, 1, "find=#646464").found.get(0).count);
    }

    @Test
    @DisplayName("the hash follows size and pixels of the region alone; the mean is rounded")
    void hashAndMean() {
        int[] pixels = {1, 2, 3, 4, 5, 6};
        PictureMeasure wide = measure(pixels, 3, 2, 1, "region=0,0,3,2");
        assertEquals(wide.hash, measure(pixels.clone(), 3, 2, 1, "region=0,0,3,2").hash);
        assertNotEquals(wide.hash, measure(pixels, 2, 3, 1, "region=0,0,2,3").hash, "same pixels, another size");
        assertEquals("#000004", PictureOptions.colorText(wide.average), "3.5 rounds up");
        int[] changed = pixels.clone();
        changed[5] = 7;
        assertNotEquals(wide.hash, measure(changed, 3, 2, 1, "region=0,0,3,2").hash, "one pixel");
        assertEquals(measure(pixels, 3, 2, 1, "region=0,0,2,2").hash, measure(changed, 3, 2, 1, "region=0,0,2,2").hash,
                "outside the region");
        int[] opaque = {0xFF000001, 2, 3, 4, 5, 6};
        assertEquals(wide.hash, measure(opaque, 3, 2, 1, "region=0,0,3,2").hash, "the highest byte is no colour");
    }

    @Test
    @DisplayName("a region may end with the picture's cut last GUI point, and not beyond it")
    void edge() {
        // 5 pixels at scale 2 are 3 GUI points, the last one half.
        PictureMeasure cut = measure(new int[5], 5, 1, 2, "region=2,0,1,1");
        assertFalse(cut.outside);
        assertArrayEquals(new int[] {4, 0, 1, 1}, cut.area);
        PictureMeasure outside = measure(new int[5], 5, 1, 2, "find=#000000 region=2,0,2,1");
        assertTrue(outside.outside);
        assertEquals(3, outside.guiWidth);
        assertEquals(1, outside.guiHeight);
        assertTrue(outside.found.isEmpty(), "nothing is counted then");
    }
}
