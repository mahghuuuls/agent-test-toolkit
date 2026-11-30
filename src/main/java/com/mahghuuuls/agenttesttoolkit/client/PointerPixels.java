package com.mahghuuuls.agenttesttoolkit.client;

/**
 * A point of the open screen in its GUI units, as the mouse library's pixels, and back.
 *
 * <p>The game reads the pointer as the library gives it, in pixels of the window with the y axis
 * from the bottom, and turns it into GUI units with the open screen's own size:
 * {@code x * width / displayWidth} and {@code height - y * height / displayHeight - 1}. The way
 * there is the inverse of that rounding, so the game reads back exactly the GUI point asked for,
 * at any GUI scale, a screen's own scale (Scaling GUIs) included. Pure, so the round trip is
 * tested without a game.
 */
public final class PointerPixels {

    private PointerPixels() {
    }

    /**
     * The library's x in pixels that the game reads as this GUI x: the middle of the pixels that
     * all round down to it, so the point is not on the edge of the next unit.
     */
    public static int pixelX(int guiX, int guiWidth, int displayWidth) {
        return middle(guiX, guiWidth, displayWidth);
    }

    /** The library's y in pixels, from the bottom of the window, that the game reads as this GUI y. */
    public static int pixelY(int guiY, int guiHeight, int displayHeight) {
        // The game reads y from the top: the units counted from the bottom are height - 1 - y.
        return middle(guiHeight - 1 - guiY, guiHeight, displayHeight);
    }

    /** The GUI x the game reads from the library's x, as the game itself rounds it. */
    public static int guiX(int pixelX, int guiWidth, int displayWidth) {
        return pixelX * guiWidth / displayWidth;
    }

    /** The GUI y the game reads from the library's y, as the game itself rounds it. */
    public static int guiY(int pixelY, int guiHeight, int displayHeight) {
        return guiHeight - pixelY * guiHeight / displayHeight - 1;
    }

    /**
     * The middle pixel of those whose {@code pixel * units / pixels} rounds down to {@code unit}:
     * from the smallest, {@code ceil(unit * pixels / units)}, to the one before the next unit's.
     * When the window has fewer pixels than units (never in a real game), the smallest is used.
     */
    private static int middle(int unit, int units, int pixels) {
        if (units <= 0 || pixels <= 0) {
            return 0;
        }
        long first = ((long) unit * pixels + units - 1) / units;
        long last = ((long) (unit + 1) * pixels + units - 1) / units - 1;
        return (int) (last < first ? first : (first + last) / 2);
    }
}
