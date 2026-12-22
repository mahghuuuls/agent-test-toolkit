package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.net.InputRequest;
import com.mahghuuuls.agenttesttoolkit.net.PlayerActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ScreenRequest;

/**
 * One step a server asked of this client's player, from any message that carries one: a player
 * action, an input step, or a step on the open screen. What every step shares (its name, token
 * and tick, its delay, its screenshot, whether it keeps the running holds) is read once, as the
 * step arrives, by the constructor of its message, so the delay, the release of holds and the
 * records treat them alike.
 */
final class Asked {

    /** The player action; null for the others. */
    final PlayerActionRequest action;
    /** The input step; null for the others. */
    final InputRequest input;
    /** The step on the open screen; null for the others. */
    final ScreenRequest screen;

    private final String step;
    private final String token;
    private final long requestTick;
    private final boolean parsed;
    /** Who sent the step to this client from another player's command; empty for this player's own step. */
    private final String forwardedBy;
    /** The shared options; as for no options when the step's words were not read. */
    private int delay;
    private String screenshot = "";
    private int screenshotDelay;
    private String screenshotHide = "";
    /** The step's picture was handed to the screenshot taker, so it will be taken whatever the step answers. */
    private boolean pictureQueued;
    private String endedHold;

    private Asked(PlayerActionRequest action, InputRequest input, ScreenRequest screen, String step, String token,
                  long requestTick, boolean parsed, String forwardedBy) {
        this.action = action;
        this.input = input;
        this.screen = screen;
        this.step = step;
        this.token = token;
        this.requestTick = requestTick;
        this.parsed = parsed;
        this.forwardedBy = forwardedBy == null ? "" : forwardedBy;
    }

    Asked(PlayerActionRequest action) {
        this(action, null, null, action.getStep(), action.getToken(), action.getRequestTick(), true,
                action.getForwardedBy());
        options(action.getDelay(), action.getScreenshot(), action.getScreenshotDelay(), action.getScreenshotHide());
    }

    Asked(InputRequest input) {
        this(null, input, null, input.getStep(), input.getToken(), input.getRequestTick(), input.isValid(),
                input.getForwardedBy());
        if (parsed) {
            InputOptions o = input.getOptions();
            options(o.getDelay(), o.getScreenshot(), o.getScreenshotDelay(), o.getScreenshotHide());
        }
    }

    Asked(ScreenRequest screen) {
        this(null, null, screen, screen.getStep(), screen.getToken(), screen.getRequestTick(), screen.isValid(),
                screen.getForwardedBy());
        if (parsed) {
            ScreenOptions o = screen.getOptions();
            options(o.getDelay(), o.getScreenshot(), o.getScreenshotDelay(), o.getScreenshotHide());
        }
    }

    private void options(int delay, String screenshot, int screenshotDelay, String screenshotHide) {
        this.delay = delay;
        this.screenshot = screenshot;
        this.screenshotDelay = screenshotDelay;
        this.screenshotHide = screenshotHide;
    }

    /** The input step's words; null for the others. */
    InputOptions options() {
        return input == null ? null : input.getOptions();
    }

    /** The screen step's words; null for the others. */
    ScreenOptions screenOptions() {
        return screen == null ? null : screen.getOptions();
    }

    String step() {
        return step;
    }

    String token() {
        return token;
    }

    long requestTick() {
        return requestTick;
    }

    /** Who sent the step to this client from another player's command; empty for this player's own step. */
    String forwardedBy() {
        return forwardedBy;
    }

    /**
     * Whether it can be taken: an input or screen step from a newer server may carry words this
     * client does not read, or an aim point that is no number.
     */
    boolean parsed() {
        return parsed;
    }

    int delay() {
        return delay;
    }

    String screenshot() {
        return screenshot;
    }

    int screenshotDelay() {
        return screenshotDelay;
    }

    String screenshotHide() {
        return screenshotHide;
    }

    /** This step ended these holds or this turn; null for none. Named on the step's first record. */
    void ended(String names) {
        endedHold = names;
    }

    /** What this step ended, given out once, so a step with a start and an end names it at its start. */
    String takeEnded() {
        String names = endedHold;
        endedHold = null;
        return names;
    }

    /** The step's picture was handed to the screenshot taker. */
    void pictureQueued() {
        pictureQueued = true;
    }

    /**
     * Whether this answer must say that the picture the step asked will never be taken
     * ({@code picture=notAsked}), so a server keeping it for a wait can fail the wait at once.
     */
    boolean noPictureComing(String result, java.util.Map<String, String> fields) {
        return noPictureComing(screenshot, pictureQueued, result, fields.containsKey("picture"));
    }

    /**
     * The rule: a step that asked a picture, answered refused or failed before its picture was
     * handed to the screenshot taker, and whose answer does not already say how its picture went
     * (a hover's does). A picture already handed over is taken anyway, whatever the step answers
     * afterward, so its own report settles the wait.
     *
     * @param label        the step's picture label; empty for none
     * @param queued       the picture was handed to the screenshot taker
     * @param pictureField the answer already carries a {@code picture} field
     */
    static boolean noPictureComing(String label, boolean queued, String result, boolean pictureField) {
        return !label.isEmpty() && !queued && !pictureField && ("refused".equals(result) || "failed".equals(result));
    }

    /** A running hold of another binding, and a running turn, are left running. */
    boolean keepHold() {
        return input != null && parsed && options().isKeepHold();
    }

    /** Which running holds and turn taking this step ends, and with which reason. */
    HoldRelease.Ending ending() {
        String mode = input != null && parsed ? options().getMode() : "";
        return HoldRelease.ending(step, mode, keepHold(), parsed);
    }
}
