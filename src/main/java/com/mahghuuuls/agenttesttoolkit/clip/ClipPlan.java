package com.mahghuuuls.agenttesttoolkit.clip;

/**
 * Which of a burst's pictures a clip shows at each place, for how long, and how large. Asks only
 * which pictures there are, never what is on them.
 */
public final class ClipPlan {

    /** The widest GIF: it stores every pixel with a colour table of its own, so it grows fast. */
    public static final int GIF_MAX_WIDTH = 640;

    private final int[] shown;
    private final int missing;

    /**
     * @param there for each picture asked, in order, whether it was saved; at least one is
     */
    public ClipPlan(boolean[] there) {
        shown = new int[there.length];
        int first = 0;
        while (first < there.length && !there[first]) {
            first++;
        }
        if (first == there.length) {
            throw new IllegalArgumentException("no picture to show");
        }
        int gone = 0;
        int last = first;
        for (int i = 0; i < there.length; i++) {
            if (there[i]) {
                last = i;
            } else {
                gone++;
            }
            shown[i] = last;
        }
        missing = gone;
    }

    /** The places in the clip: one for every picture asked, so a missing one does not shorten the time. */
    public int length() {
        return shown.length;
    }

    /**
     * The picture shown at a place: its own, or when that is missing the one before it; before the
     * first one there is, that first one.
     */
    public int shownAt(int place) {
        return shown[place];
    }

    public int missing() {
        return missing;
    }

    /**
     * The video's size for pictures of this size: as they are, an odd last row or column cut off,
     * when a player can show that, and otherwise smaller in the same shape and a whole number of
     * the video's blocks wide, since a block only partly used takes as many bytes as a full one.
     */
    public static int[] videoSize(int width, int height) {
        int w = even(width);
        int h = even(height);
        if (PlainH264.fits(w, h)) {
            return new int[] {w, h};
        }
        for (w = Math.min(w, PlainH264.MAX_WIDTH) / PlainH264.BLOCK * PlainH264.BLOCK; w > 0; w -= PlainH264.BLOCK) {
            h = even((int) ((long) w * height / width));
            if (PlainH264.fits(w, h)) {
                return new int[] {w, h};
            }
        }
        throw new IllegalArgumentException("no video size for " + width + "x" + height);
    }

    public static int[] gifSize(int width, int height) {
        return within(width, height, GIF_MAX_WIDTH, Integer.MAX_VALUE);
    }

    /** The largest size of this shape within these limits, never larger than the picture itself. */
    static int[] within(int width, int height, int maxWidth, int maxHeight) {
        double scale = Math.min(1.0, Math.min((double) maxWidth / width, (double) maxHeight / height));
        return new int[] {Math.max(1, (int) Math.round(width * scale)), Math.max(1, (int) Math.round(height * scale))};
    }

    private static int even(int pixels) {
        return pixels - pixels % 2;
    }
}
