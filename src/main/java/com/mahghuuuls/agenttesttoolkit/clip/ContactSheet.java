package com.mahghuuuls.agenttesttoolkit.clip;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;

/**
 * A burst's pictures side by side on one image, each with its number and tick above it, for a
 * reader that takes pictures but no video.
 *
 * <p>The few letters it needs are drawn from its own small table: Java's text needs fonts, which
 * some systems the game runs on do not give it.
 */
public final class ContactSheet {

    /** The most pictures on one sheet; more go on further sheets. */
    public static final int PER_SHEET = 25;
    private static final int COLUMNS = 5;
    /** About what image readers take without scaling it down first. */
    private static final int MAX_WIDTH = 1560;
    private static final int GAP = 4;
    private static final int LETTER_SCALE = 2;
    private static final int LETTER_WIDTH = 6 * LETTER_SCALE;
    private static final int CAPTION = 7 * LETTER_SCALE + 2 * GAP;

    private static final String LETTERS = "0123456789tickmsng-";
    /** Seven rows of five dots a letter, the left dot the highest bit, in the order of {@link #LETTERS}. */
    private static final int[][] DOTS = {
            {14, 17, 19, 21, 25, 17, 14}, {4, 12, 4, 4, 4, 4, 14}, {14, 17, 1, 2, 4, 8, 31},
            {31, 2, 4, 2, 1, 17, 14}, {2, 6, 10, 18, 31, 2, 2}, {31, 16, 30, 1, 1, 17, 14},
            {6, 8, 16, 30, 17, 17, 14}, {31, 1, 2, 4, 8, 8, 8}, {14, 17, 17, 14, 17, 17, 14},
            {14, 17, 17, 15, 1, 2, 12}, {8, 8, 28, 8, 8, 9, 6}, {4, 0, 12, 4, 4, 4, 14},
            {0, 0, 14, 16, 16, 17, 14}, {16, 16, 18, 20, 24, 20, 18}, {0, 0, 26, 21, 21, 17, 17},
            {0, 0, 14, 16, 14, 1, 30}, {0, 0, 22, 25, 17, 17, 17}, {0, 15, 17, 17, 15, 1, 14},
            {0, 0, 0, 31, 0, 0, 0}};

    private ContactSheet() {
    }

    /** How many sheets this many pictures fill. */
    public static int sheets(int pictures) {
        return (pictures + PER_SHEET - 1) / PER_SHEET;
    }

    /**
     * Draws one sheet.
     *
     * @param sheet from 0
     * @param there for each picture of the burst whether it was saved; the place of a missing one stays empty
     * @param ticks for each picture the client tick it shows
     */
    public static BufferedImage draw(int sheet, boolean[] there, long[] ticks, ClipPictures.Source source,
                                     int pictureWidth, int pictureHeight) throws IOException {
        int first = sheet * PER_SHEET;
        int count = Math.min(PER_SHEET, there.length - first);
        int columns = Math.min(COLUMNS, count);
        int rows = (count + columns - 1) / columns;
        int[] size = ClipPlan.within(pictureWidth, pictureHeight, MAX_WIDTH / columns - GAP, Integer.MAX_VALUE);
        int stepX = size[0] + GAP;
        int stepY = size[1] + CAPTION;
        BufferedImage out = new BufferedImage(columns * stepX + GAP, rows * stepY + GAP, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = out.createGraphics();
        try {
            for (int i = 0; i < count; i++) {
                int number = first + i;
                int x = GAP + i % columns * stepX;
                int y = i / columns * stepY;
                String caption = String.format(java.util.Locale.ROOT, "%02d ", number + 1)
                        + (there[number] ? "tick " + ticks[number] : "missing");
                letters(out, caption, x, y + GAP, x + size[0]);
                if (there[number]) {
                    pen.drawImage(ClipPictures.fitted(source.read(number), size[0], size[1]), x, y + CAPTION, null);
                }
            }
        } finally {
            pen.dispose();
        }
        return out;
    }

    /** Draws text in white, up to this right edge; a letter the table lacks stays empty. */
    private static void letters(BufferedImage out, String text, int left, int top, int right) {
        for (int i = 0; i < text.length(); i++) {
            int letter = LETTERS.indexOf(text.charAt(i));
            int x = left + i * LETTER_WIDTH;
            if (letter < 0 || x + LETTER_WIDTH > right) {
                continue;
            }
            for (int row = 0; row < 7 * LETTER_SCALE; row++) {
                for (int column = 0; column < 5 * LETTER_SCALE; column++) {
                    if ((DOTS[letter][row / LETTER_SCALE] >> 4 - column / LETTER_SCALE & 1) != 0) {
                        out.setRGB(x + column, top + row, 0xFFFFFF);
                    }
                }
            }
        }
    }
}
