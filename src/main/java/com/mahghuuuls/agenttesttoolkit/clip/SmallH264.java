package com.mahghuuuls.agenttesttoolkit.clip;

/**
 * A small H.264 encoder for the toolkit's clips, so no library is needed. Of the standard's baseline
 * profile it uses only what makes each picture complete by itself (IDR pictures), so a player can start
 * anywhere and a viewer that samples a few frames gets whole pictures.
 *
 * <p>A block of 16 x 16 pixels is guessed from the row above it and the column left of it, in the best
 * of four ways; what the guess is wrong by is transformed, rounded, and written with
 * {@link LevelCodes}. The rounding is the only loss. The encoder rebuilds each block as a player will,
 * since the next guesses start from that.
 *
 * <p>Colours are BT.709 in the video range, written into the stream's own description.
 */
final class SmallH264 {

    static final int MAX_WIDTH = 1920;
    static final int MAX_HEIGHT = 1080;
    static final int BLOCK = 16;

    /**
     * How coarse the rounding is, 0 to 51; six more doubles its step. Chosen by measuring: a picture of
     * 960 x 540 of a busy world takes 70 to 130 kB, and small text stays readable.
     */
    static final int COARSENESS = 24;
    private static final int PROFILE_BASELINE = 66;
    /** The stream keeps to the parts of the standard the baseline and main profiles share. */
    private static final int CONSTRAINTS = 0xC0;
    private static final int LEVEL_5_1 = 51;
    private static final int NAL_PICTURE = 0x65;
    private static final int NAL_SEQUENCE = 0x67;
    private static final int NAL_PICTURE_SETTINGS = 0x68;
    private static final int MIDDLE_COARSENESS = 26;

    private static final int VERTICAL = 0;
    private static final int HORIZONTAL = 1;
    private static final int MEAN = 2;
    private static final int SLOPE = 3;
    /** For each way above, its number for the colours, which the standard counts in another order. */
    private static final int[] COLOUR_WAY = {2, 1, 0, 3};

    // The standard's rounding factors, by coarseness modulo 6 and by the place in the 4 x 4 block:
    // both even, both odd, other.
    private static final int[][] DOWN = {{13107, 5243, 8066}, {11916, 4660, 7490}, {10082, 4194, 6554},
            {9362, 3647, 5825}, {8192, 3355, 5243}, {7282, 2893, 4559}};
    private static final int[][] UP = {{10, 16, 13}, {11, 18, 14}, {13, 20, 16}, {14, 23, 18}, {16, 25, 20},
            {18, 29, 23}};
    /** The place in a 4 x 4 block of each level, in the order they are written. */
    private static final int[] ZIGZAG = {0, 1, 4, 8, 5, 2, 3, 6, 9, 12, 13, 10, 7, 11, 14, 15};
    /** The colours' coarseness from 30 on; below, the same as the brightness's. */
    private static final int[] COLOUR_COARSENESS = {29, 30, 31, 32, 32, 33, 34, 34, 35, 35, 36, 36, 37, 37, 37, 38, 38,
            38, 39, 39, 39, 39};

    private final int width;
    private final int height;
    private final int blocksWide;
    private final int blocksHigh;
    private final int coarseness;

    /** The picture as it is, and as a player will show it: brightness, then the two colours at half size. */
    private final int[][] wanted;
    private final int[][] shown;
    /** For each 4 x 4 block of each of the three, how many levels it has. */
    private final int[][] levelCounts;

    private final int[] guess = new int[256];
    private final int[] best = new int[256];
    private final int[] four = new int[16];
    private final int[][] levels = new int[16][16];
    private final int[] averages = new int[16];
    private final int[] rebuilt = new int[16];

    /** @param width even, since two pixels share one colour sample; so is {@code height} */
    SmallH264(int width, int height) {
        this(width, height, COARSENESS);
    }

    SmallH264(int width, int height, int coarseness) {
        if (!fits(width, height)) {
            throw new IllegalArgumentException("clip size " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
        this.blocksWide = (width + BLOCK - 1) / BLOCK;
        this.blocksHigh = (height + BLOCK - 1) / BLOCK;
        this.coarseness = coarseness;
        int blocks = blocksWide * blocksHigh;
        this.wanted = new int[][] {new int[blocks * 256], new int[blocks * 64], new int[blocks * 64]};
        this.shown = new int[][] {new int[blocks * 256], new int[blocks * 64], new int[blocks * 64]};
        this.levelCounts = new int[][] {new int[blocks * 16], new int[blocks * 4], new int[blocks * 4]};
    }

    /** Whether pictures of this size can be stored: even sides, and no larger than players show. */
    static boolean fits(int width, int height) {
        return width >= 2 && height >= 2 && width % 2 == 0 && height % 2 == 0
                && width <= MAX_WIDTH && height <= MAX_HEIGHT;
    }

    /** The sequence settings: profile, size in blocks, what is cut off at the right and bottom, and the colours. */
    byte[] sequence() {
        Bits bits = new Bits();
        bits.add(PROFILE_BASELINE, 8);
        bits.add(CONSTRAINTS, 8);
        bits.add(LEVEL_5_1, 8);
        bits.unsigned(0); // settings id
        bits.unsigned(0); // a picture number has 4 bits
        bits.unsigned(2); // pictures are shown in the order they are stored
        bits.unsigned(0); // no picture refers to another
        bits.add(0, 1);
        bits.unsigned(blocksWide - 1);
        bits.unsigned(blocksHigh - 1);
        bits.add(1, 1); // whole frames, no interlacing
        bits.add(1, 1);
        boolean cut = blocksWide * BLOCK != width || blocksHigh * BLOCK != height;
        bits.add(cut ? 1 : 0, 1);
        if (cut) {
            bits.unsigned(0);
            bits.unsigned((blocksWide * BLOCK - width) / 2);
            bits.unsigned(0);
            bits.unsigned((blocksHigh * BLOCK - height) / 2);
        }
        bits.add(1, 1); // a description follows
        bits.add(0, 2); // no pixel shape: square
        bits.add(1, 1); // the colours are described
        bits.add(5, 3);
        bits.add(0, 1); // the video range, 16 to 235
        bits.add(1, 1);
        bits.add(0x010101, 24); // BT.709 primaries, transfer and matrix
        bits.add(0, 6);
        return bits.unit(NAL_SEQUENCE);
    }

    /** The picture settings: the plain variable-length code, and a slice may switch its edge smoothing off. */
    byte[] pictureSettings() {
        Bits bits = new Bits();
        bits.unsigned(0);
        bits.unsigned(0);
        bits.add(0, 2);
        bits.unsigned(0);
        bits.unsigned(0);
        bits.unsigned(0);
        bits.add(0, 3);
        bits.signed(0); // the coarseness starts from the middle
        bits.signed(0);
        bits.signed(0); // the colours' coarseness is not moved
        bits.add(1, 1);
        bits.add(0, 2);
        return bits.unit(NAL_PICTURE_SETTINGS);
    }

    /**
     * One picture of the stream.
     *
     * @param number two pictures after each other must have different ones, or a player may take them for parts of one
     * @param rgb    {@code 0xRRGGBB} pixels, row by row from the top, at least width times height
     */
    byte[] picture(int number, int[] rgb) {
        if (rgb.length < width * height) {
            throw new IllegalArgumentException("picture has " + rgb.length + " pixels");
        }
        split(rgb);
        Bits bits = new Bits();
        bits.unsigned(0);
        bits.unsigned(7); // only blocks that refer to nothing outside the picture
        bits.unsigned(0);
        bits.add(0, 4);
        bits.unsigned(number % 2);
        bits.add(0, 2);
        bits.signed(coarseness - MIDDLE_COARSENESS);
        bits.unsigned(1); // no edge smoothing: a game's edges are sharp
        for (int by = 0; by < blocksHigh; by++) {
            for (int bx = 0; bx < blocksWide; bx++) {
                block(bits, bx, by);
            }
        }
        return bits.unit(NAL_PICTURE);
    }

    /** The brightness a player will show, a whole number of blocks wide; for tests. */
    int[] shownBrightness() {
        return shown[0];
    }

    int[] wantedBrightness() {
        return wanted[0];
    }

    private void split(int[] rgb) {
        int wide = blocksWide * BLOCK;
        int high = blocksHigh * BLOCK;
        for (int y = 0; y < high; y++) {
            for (int x = 0; x < wide; x++) {
                wanted[0][y * wide + x] = luma(pixel(rgb, x, y));
            }
        }
        for (int y = 0; y < high; y += 2) {
            for (int x = 0; x < wide; x += 2) {
                int r = 0;
                int g = 0;
                int b = 0;
                for (int i = 0; i < 4; i++) {
                    int p = pixel(rgb, x + i % 2, y + i / 2);
                    r += p >> 16 & 0xFF;
                    g += p >> 8 & 0xFF;
                    b += p & 0xFF;
                }
                int at = y / 2 * (wide / 2) + x / 2;
                wanted[1][at] = chroma(-0.1006 * r - 0.3386 * g + 0.4392 * b);
                wanted[2][at] = chroma(0.4392 * r - 0.3989 * g - 0.0403 * b);
            }
        }
    }

    /** A pixel; past the right or bottom edge the last one again, so what is cut off blends in. */
    private int pixel(int[] rgb, int x, int y) {
        return rgb[Math.min(y, height - 1) * width + Math.min(x, width - 1)];
    }

    static int luma(int rgb) {
        double value = 16 + 0.1826 * (rgb >> 16 & 0xFF) + 0.6142 * (rgb >> 8 & 0xFF) + 0.0620 * (rgb & 0xFF);
        return Math.max(16, Math.min(235, (int) Math.round(value)));
    }

    /** @param sumOfFour the weighted colour summed over four pixels */
    private static int chroma(double sumOfFour) {
        return Math.max(16, Math.min(240, (int) Math.round(128 + sumOfFour / 4)));
    }

    private void block(Bits bits, int bx, int by) {
        int way = guess(new int[] {0}, 16, bx, by);
        boolean details = transform(0, 16, bx, by, coarseness);
        int[] brightAverages = averages.clone();
        int[][] bright = new int[16][];
        for (int i = 0; i < 16; i++) {
            bright[i] = levels[i].clone();
        }

        int colourWay = guess(new int[] {1, 2}, 8, bx, by);
        int[][] colourAverages = new int[2][];
        int[][][] colours = new int[2][4][];
        int kept = 0;
        for (int c = 0; c < 2; c++) {
            fillGuess(colourWay, 1 + c, 8, bx, by);
            System.arraycopy(guess, 0, best, 0, 64);
            int colourCoarseness = coarseness < 30 ? coarseness : COLOUR_COARSENESS[coarseness - 30];
            if (transform(1 + c, 8, bx, by, colourCoarseness)) {
                kept = 2;
            }
            colourAverages[c] = averages.clone();
            for (int i = 0; i < 4; i++) {
                kept = averages[i] != 0 ? Math.max(kept, 1) : kept;
                colours[c][i] = levels[i].clone();
            }
        }

        bits.unsigned(1 + way + 4 * kept + (details ? 12 : 0));
        bits.unsigned(COLOUR_WAY[colourWay]);
        bits.signed(0); // the same coarseness as the block before
        LevelCodes.write(bits, brightAverages, 0, 16, around(0, 4, bx * 4, by * 4));
        for (int i = 0; i < 16; i++) {
            // Four by four in the order of the standard: each quarter of the block, and in it each quarter.
            int x = i & 1 | i >> 1 & 2;
            int y = i >> 1 & 1 | i >> 2 & 2;
            count(0, 4, bx * 4 + x, by * 4 + y, !details ? 0
                    : LevelCodes.write(bits, bright[y * 4 + x], 1, 15, around(0, 4, bx * 4 + x, by * 4 + y)));
        }
        for (int c = 0; c < 2 && kept > 0; c++) {
            LevelCodes.write(bits, colourAverages[c], 0, 4, LevelCodes.COLOUR_AVERAGES);
        }
        for (int c = 0; c < 2; c++) {
            for (int i = 0; i < 4; i++) {
                int x = bx * 2 + i % 2;
                int y = by * 2 + i / 2;
                count(1 + c, 2, x, y, kept < 2 ? 0 : LevelCodes.write(bits, colours[c][i], 1, 15, around(1 + c, 2, x, y)));
            }
        }
    }

    private void count(int part, int perBlock, int x, int y, int levels) {
        levelCounts[part][y * blocksWide * perBlock + x] = levels;
    }

    /** The mean number of levels left and above, or the one there is. */
    private int around(int part, int perBlock, int x, int y) {
        int[] counts = levelCounts[part];
        int at = y * blocksWide * perBlock + x;
        if (x == 0) {
            return y == 0 ? 0 : counts[at - blocksWide * perBlock];
        }
        return y == 0 ? counts[at - 1] : counts[at - 1] + counts[at - blocksWide * perBlock] + 1 >> 1;
    }

    /** The way whose guess is wrong by least, over all these parts; its guess for the last part is in {@code best}. */
    private int guess(int[] parts, int size, int bx, int by) {
        int least = Integer.MAX_VALUE;
        int found = MEAN;
        for (int way : new int[] {MEAN, VERTICAL, HORIZONTAL, SLOPE}) {
            if (by == 0 && way != MEAN && way != HORIZONTAL || bx == 0 && way != MEAN && way != VERTICAL) {
                continue;
            }
            int cost = 0;
            for (int part : parts) {
                fillGuess(way, part, size, bx, by);
                cost += cost(part, size, bx, by);
            }
            if (cost < least) {
                least = cost;
                found = way;
                System.arraycopy(guess, 0, best, 0, size * size);
            }
        }
        return found;
    }

    /** How much there is to write for this guess: the size of its error after a simple transform. */
    private int cost(int part, int size, int bx, int by) {
        int[] from = wanted[part];
        int stride = blocksWide * size;
        int start = by * size * stride + bx * size;
        int cost = 0;
        for (int y = 0; y < size; y += 4) {
            for (int x = 0; x < size; x += 4) {
                for (int i = 0; i < 16; i++) {
                    int row = y + i / 4;
                    int column = x + i % 4;
                    four[i] = from[start + row * stride + column] - guess[row * size + column];
                }
                sums(four);
                // The average is written apart, with fewer bits.
                cost += Math.abs(four[0]) >> 2;
                for (int i = 1; i < 16; i++) {
                    cost += Math.abs(four[i]);
                }
            }
        }
        return cost;
    }

    private void fillGuess(int way, int part, int size, int bx, int by) {
        int[] seen = shown[part];
        int stride = blocksWide * size;
        int start = by * size * stride + bx * size;
        int above = start - stride;
        if (way == VERTICAL) {
            for (int i = 0; i < size * size; i++) {
                guess[i] = seen[above + i % size];
            }
        } else if (way == HORIZONTAL) {
            for (int i = 0; i < size * size; i++) {
                guess[i] = seen[start + i / size * stride - 1];
            }
        } else if (way == SLOPE) {
            slope(seen, start, stride, size);
        } else if (size == 16) {
            fillMean(seen, start, stride, 0, 0, 16, by > 0, bx > 0);
        } else {
            fillMean(seen, start, stride, 0, 0, 4, by > 0, bx > 0);
            fillMean(seen, start, stride, 4, 0, 4, by > 0, bx > 0 && by == 0);
            fillMean(seen, start, stride, 0, 4, 4, by > 0 && bx == 0, bx > 0);
            fillMean(seen, start, stride, 4, 4, 4, by > 0, bx > 0);
        }
    }

    /** The mean of what is above and left of a square in the block; the colours have one for each quarter. */
    private void fillMean(int[] seen, int start, int stride, int x, int y, int side, boolean above, boolean left) {
        int sum = 0;
        for (int i = 0; i < side; i++) {
            sum += (above ? seen[start - stride + x + i] : 0) + (left ? seen[start + (y + i) * stride - 1] : 0);
        }
        int samples = (above ? side : 0) + (left ? side : 0);
        int mean = samples == 0 ? 128 : (sum + samples / 2) / samples;
        int size = side == 16 ? 16 : 8;
        for (int i = 0; i < side * side; i++) {
            guess[(y + i / side) * size + x + i % side] = mean;
        }
    }

    private void slope(int[] seen, int start, int stride, int size) {
        int half = size / 2;
        int across = 0;
        int down = 0;
        for (int i = 1; i <= half; i++) {
            across += i * (seen[start - stride + half - 1 + i] - seen[start - stride + half - 1 - i]);
            down += i * (seen[start + (half - 1 + i) * stride - 1] - seen[start + (half - 1 - i) * stride - 1]);
        }
        int factor = size == 16 ? 5 : 34;
        int perColumn = factor * across + 32 >> 6;
        int perRow = factor * down + 32 >> 6;
        int corner = 16 * (seen[start + (size - 1) * stride - 1] + seen[start - stride + size - 1]);
        for (int i = 0; i < size * size; i++) {
            guess[i] = sample(corner + perColumn * (i % size - half + 1) + perRow * (i / size - half + 1) + 16 >> 5);
        }
    }

    private static int sample(int value) {
        return Math.max(0, Math.min(255, value));
    }

    /**
     * Transforms and rounds what the guess in {@code best} is wrong by, into {@code levels} and
     * {@code averages}, and rebuilds the block as a player will.
     *
     * @return whether a level beside the averages is left
     */
    private boolean transform(int part, int size, int bx, int by, int coarse) {
        int[] from = wanted[part];
        int[] to = shown[part];
        int stride = blocksWide * size;
        int start = by * size * stride + bx * size;
        int across = size / 4;
        int shift = 15 + coarse / 6;
        int half = (1 << shift) / 3;
        int[] down = DOWN[coarse % 6];
        int[] up = UP[coarse % 6];
        int[] middle = new int[16];
        int[][] coefficients = new int[across * across][16];
        boolean details = false;
        for (int b = 0; b < across * across; b++) {
            int left = b % across * 4;
            int top = b / across * 4;
            int[] block = coefficients[b];
            for (int i = 0; i < 16; i++) {
                int row = top + i / 4;
                int column = left + i % 4;
                block[i] = from[start + row * stride + column] - best[row * size + column];
            }
            forward(block);
            middle[b] = block[0];
            levels[b][0] = 0;
            for (int i = 1; i < 16; i++) {
                int place = ZIGZAG[i];
                int level = round(block[place], down[kind(place)], half, shift);
                levels[b][i] = level;
                block[place] = level * up[kind(place)] << coarse / 6;
                details |= level != 0;
            }
        }
        if (size == 16) {
            sums(middle);
            for (int i = 0; i < 16; i++) {
                int value = middle[ZIGZAG[i]];
                averages[i] = round(value + (value >= 0 ? 1 : 0) >> 1, down[0], 2 * half, shift + 1);
            }
            for (int i = 0; i < 16; i++) {
                rebuilt[ZIGZAG[i]] = averages[i];
            }
            sums(rebuilt);
            for (int b = 0; b < 16; b++) {
                int scaled = rebuilt[b] * up[0] * 16;
                coefficients[b][0] = coarse >= 36 ? scaled << coarse / 6 - 6
                        : scaled + (1 << 5 - coarse / 6) >> 6 - coarse / 6;
            }
        } else {
            sumsOfFour(middle);
            for (int i = 0; i < 4; i++) {
                averages[i] = round(middle[i], down[0], 2 * half, shift + 1);
                rebuilt[i] = averages[i];
            }
            sumsOfFour(rebuilt);
            for (int b = 0; b < 4; b++) {
                coefficients[b][0] = (rebuilt[b] * up[0] << coarse / 6) >> 1;
            }
        }
        for (int b = 0; b < across * across; b++) {
            int left = b % across * 4;
            int top = b / across * 4;
            int[] block = coefficients[b];
            backward(block);
            for (int i = 0; i < 16; i++) {
                int row = top + i / 4;
                int column = left + i % 4;
                to[start + row * stride + column] = sample(best[row * size + column] + (block[i] + 32 >> 6));
            }
        }
        return details;
    }

    /** 0 for a place whose row and column are both even, 1 for both odd, 2 for the others. */
    private static int kind(int place) {
        int odd = (place & 1) + (place >> 2 & 1);
        return odd == 0 ? 0 : odd == 2 ? 1 : 2;
    }

    private static int round(int value, int factor, int half, int shift) {
        int level = (int) ((long) Math.abs(value) * factor + half >> shift);
        level = Math.min(level, LevelCodes.MAX_LEVEL);
        return value < 0 ? -level : level;
    }

    /** The standard's forward transform of 4 x 4 differences. */
    private static void forward(int[] b) {
        for (int pass = 0; pass < 2; pass++) {
            int along = pass == 0 ? 1 : 4;
            int next = pass == 0 ? 4 : 1;
            for (int line = 0; line < 4; line++) {
                int at = line * next;
                int outer = b[at] + b[at + 3 * along];
                int inner = b[at + along] + b[at + 2 * along];
                int outerOff = b[at] - b[at + 3 * along];
                int innerOff = b[at + along] - b[at + 2 * along];
                b[at] = outer + inner;
                b[at + along] = 2 * outerOff + innerOff;
                b[at + 2 * along] = outer - inner;
                b[at + 3 * along] = outerOff - 2 * innerOff;
            }
        }
    }

    /** The standard's way back, rows first; the result is 64 times the difference. */
    private static void backward(int[] b) {
        for (int pass = 0; pass < 2; pass++) {
            int along = pass == 0 ? 1 : 4;
            int next = pass == 0 ? 4 : 1;
            for (int line = 0; line < 4; line++) {
                int at = line * next;
                int even = b[at] + b[at + 2 * along];
                int evenOff = b[at] - b[at + 2 * along];
                int oddOff = (b[at + along] >> 1) - b[at + 3 * along];
                int odd = b[at + along] + (b[at + 3 * along] >> 1);
                b[at] = even + odd;
                b[at + along] = evenOff + oddOff;
                b[at + 2 * along] = evenOff - oddOff;
                b[at + 3 * along] = even - odd;
            }
        }
    }

    /** Sums and differences of 4 x 4 numbers, the same forward and back. */
    private static void sums(int[] b) {
        for (int pass = 0; pass < 2; pass++) {
            int along = pass == 0 ? 1 : 4;
            int next = pass == 0 ? 4 : 1;
            for (int line = 0; line < 4; line++) {
                int at = line * next;
                int outer = b[at] + b[at + 3 * along];
                int inner = b[at + along] + b[at + 2 * along];
                int outerOff = b[at] - b[at + 3 * along];
                int innerOff = b[at + along] - b[at + 2 * along];
                b[at] = outer + inner;
                b[at + along] = outerOff + innerOff;
                b[at + 2 * along] = outer - inner;
                b[at + 3 * along] = outerOff - innerOff;
            }
        }
    }

    private static void sumsOfFour(int[] b) {
        int a = b[0];
        int c = b[1];
        int d = b[2];
        int e = b[3];
        b[0] = a + c + d + e;
        b[1] = a - c + d - e;
        b[2] = a + c - d - e;
        b[3] = a - c - d + e;
    }
}
