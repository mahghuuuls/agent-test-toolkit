package com.mahghuuuls.agenttesttoolkit.clip;

/** Writes one block's rounded levels with the variable-length codes of the H.264 standard (CAVLC, chapter 9.2). */
final class LevelCodes {

    /** The most a level may be, up or down, in the profile this stream names. */
    static final int MAX_LEVEL = 2063;
    /** In place of a neighbour's count, for the four colour averages. */
    static final int COLOUR_AVERAGES = -1;

    // How many levels there are, and how many ones end them: four codes a row, by the number of ones.
    // Each code's length, and its bits.
    private static final int[][] COUNT_LENGTH = {
            {1, 0, 0, 0, 6, 2, 0, 0, 8, 6, 3, 0, 9, 8, 7, 5, 10, 9, 8, 6, 11, 10, 9, 7, 13, 11, 10, 8, 13, 13, 11, 9,
                    13, 13, 13, 10, 14, 14, 13, 11, 14, 14, 14, 13, 15, 15, 14, 14, 15, 15, 15, 14, 16, 15, 15, 15,
                    16, 16, 16, 15, 16, 16, 16, 16, 16, 16, 16, 16},
            {2, 0, 0, 0, 6, 2, 0, 0, 6, 5, 3, 0, 7, 6, 6, 4, 8, 6, 6, 4, 8, 7, 7, 5, 9, 8, 8, 6, 11, 9, 9, 6,
                    11, 11, 11, 7, 12, 11, 11, 9, 12, 12, 12, 11, 12, 12, 12, 11, 13, 13, 13, 12, 13, 13, 13, 13,
                    13, 14, 13, 13, 14, 14, 14, 13, 14, 14, 14, 14},
            {4, 0, 0, 0, 6, 4, 0, 0, 6, 5, 4, 0, 6, 5, 5, 4, 7, 5, 5, 4, 7, 5, 5, 4, 7, 6, 6, 4, 7, 6, 6, 4,
                    8, 7, 7, 5, 8, 8, 7, 6, 9, 8, 8, 7, 9, 9, 8, 8, 9, 9, 9, 8, 10, 9, 9, 9, 10, 10, 10, 10,
                    10, 10, 10, 10, 10, 10, 10, 10}};
    private static final int[][] COUNT_BITS = {
            {1, 0, 0, 0, 5, 1, 0, 0, 7, 4, 1, 0, 7, 6, 5, 3, 7, 6, 5, 3, 7, 6, 5, 4, 15, 6, 5, 4, 11, 14, 5, 4,
                    8, 10, 13, 4, 15, 14, 9, 4, 11, 10, 13, 12, 15, 14, 9, 12, 11, 10, 13, 8, 15, 1, 9, 12,
                    11, 14, 13, 8, 7, 10, 9, 12, 4, 6, 5, 8},
            {3, 0, 0, 0, 11, 2, 0, 0, 7, 7, 3, 0, 7, 10, 9, 5, 7, 6, 5, 4, 4, 6, 5, 6, 7, 6, 5, 8, 15, 6, 5, 4,
                    11, 14, 13, 4, 15, 10, 9, 4, 11, 14, 13, 12, 8, 10, 9, 8, 15, 14, 13, 12, 11, 10, 9, 12,
                    7, 11, 6, 8, 9, 8, 10, 1, 7, 6, 5, 4},
            {15, 0, 0, 0, 15, 14, 0, 0, 11, 15, 13, 0, 8, 12, 14, 12, 15, 10, 11, 11, 11, 8, 9, 10, 9, 14, 13, 9,
                    8, 10, 9, 8, 15, 14, 13, 13, 11, 14, 10, 12, 15, 10, 13, 12, 11, 14, 9, 12, 8, 10, 13, 8,
                    13, 7, 9, 12, 9, 12, 11, 10, 5, 8, 7, 6, 1, 4, 3, 2}};
    private static final int[] AVERAGES_COUNT_LENGTH = {2, 0, 0, 0, 6, 1, 0, 0, 6, 6, 3, 0, 6, 7, 7, 6, 6, 8, 8, 7};
    private static final int[] AVERAGES_COUNT_BITS = {1, 0, 0, 0, 7, 1, 0, 0, 4, 6, 1, 0, 3, 3, 2, 5, 2, 3, 2, 0};

    // How many zeros stand between the levels, a row for each number of levels.
    private static final int[][] ZEROS_LENGTH = {{1, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 9},
            {3, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 6, 6, 6, 6}, {4, 3, 3, 3, 4, 4, 3, 3, 4, 5, 5, 6, 5, 6},
            {5, 3, 4, 4, 3, 3, 3, 4, 3, 4, 5, 5, 5}, {4, 4, 4, 3, 3, 3, 3, 3, 4, 5, 4, 5},
            {6, 5, 3, 3, 3, 3, 3, 3, 4, 3, 6}, {6, 5, 3, 3, 3, 2, 3, 4, 3, 6}, {6, 4, 5, 3, 2, 2, 3, 3, 6},
            {6, 6, 4, 2, 2, 3, 2, 5}, {5, 5, 3, 2, 2, 2, 4}, {4, 4, 3, 3, 1, 3}, {4, 4, 2, 1, 3}, {3, 3, 1, 2},
            {2, 2, 1}, {1, 1}};
    private static final int[][] ZEROS_BITS = {{1, 3, 2, 3, 2, 3, 2, 3, 2, 3, 2, 3, 2, 3, 2, 1},
            {7, 6, 5, 4, 3, 5, 4, 3, 2, 3, 2, 3, 2, 1, 0}, {5, 7, 6, 5, 4, 3, 4, 3, 2, 3, 2, 1, 1, 0},
            {3, 7, 5, 4, 6, 5, 4, 3, 3, 2, 2, 1, 0}, {5, 4, 3, 7, 6, 5, 4, 3, 2, 1, 1, 0},
            {1, 1, 7, 6, 5, 4, 3, 2, 1, 1, 0}, {1, 1, 5, 4, 3, 3, 2, 1, 1, 0}, {1, 1, 1, 3, 3, 2, 2, 1, 0},
            {1, 0, 1, 3, 2, 1, 1, 1}, {1, 0, 1, 3, 2, 1, 1}, {0, 1, 1, 2, 1, 3}, {0, 1, 1, 1, 1}, {0, 1, 1, 1},
            {0, 1, 1}, {0, 1}};
    private static final int[][] AVERAGES_ZEROS_LENGTH = {{1, 2, 3, 3}, {1, 2, 2}, {1, 1}};
    private static final int[][] AVERAGES_ZEROS_BITS = {{1, 1, 1, 0}, {1, 1, 0}, {1, 0}};

    // The zeros right before one level, a row for each number of zeros still to place, 7 and more together.
    private static final int[][] RUN_LENGTH = {{1, 1}, {1, 2, 2}, {2, 2, 2, 2}, {2, 2, 2, 3, 3}, {2, 2, 3, 3, 3, 3},
            {2, 3, 3, 3, 3, 3, 3}, {3, 3, 3, 3, 3, 3, 3, 4, 5, 6, 7, 8, 9, 10, 11}};
    private static final int[][] RUN_BITS = {{1, 0}, {1, 1, 0}, {3, 2, 1, 0}, {3, 2, 1, 1, 0}, {3, 2, 3, 2, 1, 0},
            {3, 0, 1, 3, 2, 5, 4}, {7, 6, 5, 4, 3, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1}};

    private LevelCodes() {
    }

    /**
     * @param levels in the standard's zigzag order, from {@code from} on, {@code count} of them
     * @param around the mean number of levels in the blocks to the left and above, or {@link #COLOUR_AVERAGES}
     * @return how many levels are not zero
     */
    static int write(Bits bits, int[] levels, int from, int count, int around) {
        int total = 0;
        int last = -1;
        for (int i = 0; i < count; i++) {
            if (levels[from + i] != 0) {
                total++;
                last = i;
            }
        }
        int ones = 0;
        for (int i = last; i >= 0 && ones < 3; i--) {
            int level = levels[from + i];
            if (level == 1 || level == -1) {
                ones++;
            } else if (level != 0) {
                break;
            }
        }
        writeCount(bits, total, ones, around);
        if (total == 0) {
            return 0;
        }
        writeLevels(bits, levels, from, last, total, ones);
        int zeros = last + 1 - total;
        if (total < count) {
            boolean averages = around == COLOUR_AVERAGES;
            bits.add((averages ? AVERAGES_ZEROS_BITS : ZEROS_BITS)[total - 1][zeros],
                    (averages ? AVERAGES_ZEROS_LENGTH : ZEROS_LENGTH)[total - 1][zeros]);
        }
        // From the last level down: the zeros before each one. Those before the first level are what is left.
        int run = 0;
        int left = zeros;
        for (int i = last - 1; i >= 0 && left > 0; i--) {
            if (levels[from + i] == 0) {
                run++;
                continue;
            }
            int row = Math.min(left, 7) - 1;
            bits.add(RUN_BITS[row][run], RUN_LENGTH[row][run]);
            left -= run;
            run = 0;
        }
        return total;
    }

    private static void writeCount(Bits bits, int total, int ones, int around) {
        int at = total * 4 + ones;
        if (around == COLOUR_AVERAGES) {
            bits.add(AVERAGES_COUNT_BITS[at], AVERAGES_COUNT_LENGTH[at]);
        } else if (around >= 8) {
            bits.add(total == 0 ? 3 : (total - 1) * 4 + ones, 6);
        } else {
            int table = around < 2 ? 0 : around < 4 ? 1 : 2;
            bits.add(COUNT_BITS[table][at], COUNT_LENGTH[table][at]);
        }
    }

    /** From the last level to the first: the signs of the ending ones, then the others with a code that grows with them. */
    private static void writeLevels(Bits bits, int[] levels, int from, int last, int total, int ones) {
        int suffix = total > 10 && ones < 3 ? 1 : 0;
        int seen = 0;
        for (int i = last; i >= 0; i--) {
            int level = levels[from + i];
            if (level == 0) {
                continue;
            }
            if (seen++ < ones) {
                bits.add(level < 0 ? 1 : 0, 1);
                continue;
            }
            int code = level > 0 ? 2 * level - 2 : -2 * level - 1;
            if (seen == ones + 1 && ones < 3) {
                code -= 2; // it is no one, or it would have been counted as one
            }
            if (suffix == 0 && code >= 14) {
                boolean small = code < 30;
                bits.add(1, small ? 15 : 16);
                bits.add(small ? code - 14 : code - 30, small ? 4 : 12);
            } else if (code < 15 << suffix) {
                bits.add(1, (code >> suffix) + 1);
                bits.add(code & (1 << suffix) - 1, suffix);
            } else {
                bits.add(1, 16);
                bits.add(code - (15 << suffix), 12);
            }
            if (suffix == 0) {
                suffix = 1;
            }
            if (Math.abs(level) > 3 << suffix - 1 && suffix < 6) {
                suffix++;
            }
        }
    }
}
