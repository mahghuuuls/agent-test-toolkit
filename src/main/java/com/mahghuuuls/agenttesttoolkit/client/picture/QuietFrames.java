package com.mahghuuuls.agenttesttoolkit.client.picture;

/**
 * When the land of a picture is drawn: it is all there, and for {@link #FRAMES} frames in a row
 * and {@link #NANOS} no land in view waited. More than one frame, since a chunk just drawn can
 * open the view on others, and some time as well, since a fast game draws ten empty frames sooner
 * than one chunk is built.
 */
final class QuietFrames {

    static final int FRAMES = 10;
    static final long NANOS = 100_000_000L;

    private int quiet;
    private int longest;
    private int drawn;
    private long since;

    /**
     * The end of a frame that could be the picture: the land is asked about, and no other picture is due.
     *
     * @param there   the client has every chunk asked
     * @param pending land in view still waits to be drawn
     * @return whether this frame can be the picture
     */
    boolean frame(boolean there, boolean pending, long nanos) {
        drawn++;
        if (!there || pending) {
            quiet = 0;
            return false;
        }
        if (quiet == 0) {
            since = nanos;
        }
        quiet++;
        longest = Math.max(longest, quiet);
        return quiet >= FRAMES && nanos - since >= NANOS;
    }

    /** The frames counted: few of them say that the game was slow, or that the land came late. */
    int getDrawn() {
        return drawn;
    }

    /** The longest row of frames in which no land waited. */
    int getLongest() {
        return longest;
    }
}
