package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/**
 * Waits until the client reports the latest picture a run asked under one label, with
 * {@code devtool screenshot} or a client step's {@code screenshot=}: saved passes,
 * failed fails with {@link #KEY_FAILED}. The request and the report meet in {@link ClientReports},
 * so a report that came before the wait was asked counts as well.
 *
 * <p>Only a request made by the same run is waited on, so a picture with the same label asked by
 * another run or typed by a person can never answer it.
 */
public final class ScreenshotWait implements WaitCondition {

    public static final String KIND = "screenshot";
    /** The client reported that the picture could not be saved. */
    public static final String KEY_FAILED = "devtool.screenshot.failed";

    /** The client did not save the picture, since a block hid its view and it was asked to refuse that. */
    public static final String KEY_IN_BLOCK = "devtool.screenshot.inBlock";

    private final ClientReports.Picture picture;

    private ScreenshotWait(ClientReports.Picture picture) {
        this.picture = picture;
    }

    /** A wait on the latest picture this run asked under this label; null when it asked none. */
    public static ScreenshotWait forLatest(BundleExecution execution, String label) {
        ClientReports.Picture picture = ClientReports.latestPicture(execution, label);
        return picture == null ? null : new ScreenshotWait(picture);
    }

    /** The player whose client takes the picture waited on. */
    public java.util.UUID getPlayer() {
        return picture.getPlayer();
    }

    /** Whether a client step asked the picture waited on, rather than {@code devtool screenshot}. */
    public boolean isFromStep() {
        return picture.isFromStep();
    }

    @Override
    public Poll poll(int elapsedTicks) {
        if (picture.saved != null) {
            return picture.saved.booleanValue() ? Poll.satisfied()
                    : Poll.failed(isInBlock(picture.reason) ? KEY_IN_BLOCK : KEY_FAILED, "label=" + picture.label + " requestTick=" + picture.requestTick
                            + (picture.reason == null ? "" : " reason=" + picture.reason));
        }
        if (picture.playerLeft) {
            // The picture's player left: the run's own player, or another player named on the command.
            return Poll.cancelled(picture.ofAnother ? ClientActionWait.REASON_TARGET_LOST
                    : ClientActionWait.REASON_SENDER_LOST);
        }
        return Poll.pending();
    }

    private static boolean isInBlock(String reason) {
        return reason != null && (reason.equals(PictureOptions.REASON_IN_BLOCK)
                || reason.endsWith(" " + PictureOptions.REASON_IN_BLOCK));
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** The player whose client takes the picture, named beside a timeout's or a cancellation's key. */
    @Override
    public String subject() {
        return picture.playerName == null ? null : "player=" + picture.playerName;
    }

    @Override
    public void describe(LogRecord record) {
        record.add("player", picture.playerName);
        record.add("label", picture.label);
        record.add("requestTick", picture.requestTick);
        if (picture.saved != null) {
            record.add("saved", picture.saved.booleanValue());
            record.add("file", picture.file);
            record.add("frameClientTick", picture.frameClientTick);
            record.add("screen", picture.screen);
            if (picture.viewCovered != null) {
                record.add("eyesInBlock", picture.eyesInBlock).add("viewCovered", picture.viewCovered.booleanValue());
            }
        }
    }
}
