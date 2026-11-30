package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The pointer's conversion from a screen's GUI units to the mouse library's pixels: the game,
 * rounding as it does, reads back every point asked for, at GUI scales 1 to 4 and at a screen's
 * own scale that does not divide the window.
 */
class PointerPixelsTest {

    /** Every point of a screen of that size on a window of that size reads back as itself. */
    private static void assertRoundTrip(int width, int height, int displayWidth, int displayHeight) {
        for (int x = 0; x < width; x++) {
            int pixel = PointerPixels.pixelX(x, width, displayWidth);
            assertEquals(x, PointerPixels.guiX(pixel, width, displayWidth),
                    "x " + x + " on " + width + " units over " + displayWidth + " pixels");
        }
        for (int y = 0; y < height; y++) {
            int pixel = PointerPixels.pixelY(y, height, displayHeight);
            assertEquals(y, PointerPixels.guiY(pixel, height, displayHeight),
                    "y " + y + " on " + height + " units over " + displayHeight + " pixels");
        }
    }

    @Test
    @DisplayName("at GUI scales 1 to 4 every point reads back as itself")
    void wholeScales() {
        for (int scale = 1; scale <= 4; scale++) {
            assertRoundTrip(1920 / scale, 1080 / scale, 1920, 1080);
            assertRoundTrip(854 / scale, 480 / scale, 854 / scale * scale, 480 / scale * scale);
        }
    }

    @Test
    @DisplayName("a screen's own scale, which leaves pixels over, reads back every point too")
    void screenScale() {
        // Scaling GUIs gives a screen its own size, so the window need not be a whole multiple of it.
        assertRoundTrip(800, 450, 1920, 1080);
        assertRoundTrip(683, 384, 1366, 768);
        assertRoundTrip(427, 240, 854, 481);
        assertRoundTrip(1000, 700, 1200, 800);
    }

    @Test
    @DisplayName("the pixel is in the middle of the unit, and the y axis is counted from the bottom")
    void middleAndFlip() {
        assertEquals(5, PointerPixels.pixelX(1, 480, 1920), "scale 4: unit 1 is pixels 4 to 7");
        assertEquals(1, PointerPixels.pixelX(0, 480, 1920));
        // The top row of a 270 unit high screen at scale 4 is the window's top four pixels, 1076 to 1079.
        assertEquals(1077, PointerPixels.pixelY(0, 270, 1080));
        assertEquals(1, PointerPixels.pixelY(269, 270, 1080), "the bottom row");
        assertEquals(0, PointerPixels.pixelX(0, 0, 1920), "no screen size is no point, not a division by zero");
    }
}
