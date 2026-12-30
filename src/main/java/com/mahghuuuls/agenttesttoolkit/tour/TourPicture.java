package com.mahghuuuls.agenttesttoolkit.tour;

/** What became of the picture of one place. */
public final class TourPicture {

    public static final String SAVED = "saved";
    public static final String FAILED = "failed";
    /** Not taken, since the land around the place did not come in time. */
    public static final String LAND_MISSING = "landMissing";
    /** The tour ended before the player got to the place. */
    public static final String NOT_REACHED = "notReached";

    static final TourPicture UNREACHED = new TourPicture(NOT_REACHED, null, null, null);

    private final String outcome;
    private final String file;
    private final Long frameClientTick;
    private final String reason;
    private String eyesInBlock;
    private Boolean viewCovered;

    private TourPicture(String outcome, String file, Long frameClientTick, String reason) {
        this.outcome = outcome;
        this.file = file;
        this.frameClientTick = frameClientTick;
        this.reason = reason;
    }

    public static TourPicture saved(String file, long frameClientTick) {
        return new TourPicture(SAVED, file, Long.valueOf(frameClientTick), null);
    }

    /** @param reason the client's own word, or the server's when the client never answered */
    public static TourPicture failed(String reason) {
        return new TourPicture(LAND_MISSING.equals(reason) ? LAND_MISSING : FAILED, null, null, reason);
    }

    /** With where the camera stood, as the client said it; nulls when it did not. */
    public TourPicture withEyes(String block, Boolean covered) {
        eyesInBlock = block;
        viewCovered = covered;
        return this;
    }

    /** The block the camera stood in, or {@code none}; null when the client did not say. */
    public String getEyesInBlock() {
        return eyesInBlock;
    }

    /** Whether a block covered the view; null when the client did not say. */
    public Boolean getViewCovered() {
        return viewCovered;
    }

    public String getOutcome() {
        return outcome;
    }

    /** Null unless saved. */
    public String getFile() {
        return file;
    }

    /** Null unless saved. */
    public Long getFrameClientTick() {
        return frameClientTick;
    }

    /** Null when saved or not reached. */
    public String getReason() {
        return reason;
    }
}
