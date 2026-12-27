package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.ClientWaitOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;

import java.util.Locale;

/**
 * Which message carries the words after {@code client}. Kept apart from the command so the choice
 * is tested without a game: a click a 1.7.0 client already takes must keep going in the player
 * actions' message, and only what needs the newer messages may be refused for an older client.
 * A bundle wait's options are taken off first and kept here: the server acts on them, and the
 * client is sent the step's words as they were before those options existed.
 */
final class ClientStepRoute {

    /** The message a step travels in. */
    enum Message {
        /** The screen message, read from 1.9.0. */
        SCREEN,
        /** The input message, read from 1.9.0. */
        INPUT,
        /** The player actions' message, read from 1.7.0. */
        PLAYER_ACTION,
        /** Reconnect, respawn, close, quit; their own words are read by the command. */
        LIFECYCLE
    }

    final Message message;
    /** The step's name, lower case. */
    final String step;
    final ScreenOptions screen;
    final InputOptions input;
    final PlayerActionOptions action;
    /** How the step waits in its bundle; a step without those options does not wait. */
    final ClientWaitOptions wait;
    /**
     * The step's own words, the step first in lower case, without the wait options: what a
     * lifecycle step's own arguments are read from.
     */
    final String[] words;

    private ClientStepRoute(Message message, String step, ScreenOptions screen, InputOptions input,
                            PlayerActionOptions action, ClientWaitOptions wait) {
        this.message = message;
        this.step = step;
        this.words = wait.getWords();
        this.screen = screen;
        this.input = input;
        this.action = action;
        this.wait = wait;
    }

    /** The route of these words, or null when they are no step at all and the usage is due. */
    static ClientStepRoute of(String[] args) {
        return read(args).route;
    }

    /** What words typed after {@code client} give: a route, or a refusal and what it can name. */
    static final class Reading {
        /** The route; null when the words are no step. */
        final ClientStepRoute route;
        /** The step word as read, lower case; empty for no words. */
        final String step;
        /** For words that are no step, what they lack when that can be said; null otherwise. */
        final String detail;

        private Reading(ClientStepRoute route, String step, String detail) {
            this.route = route;
            this.step = step;
            this.detail = detail;
        }
    }

    /**
     * Reads the words once: the route, or why they are refused. The screen step's own reading
     * says what a refused screen step lacks, as it does for the command inbox and the client
     * request channel.
     */
    static Reading read(String[] args) {
        if (args == null || args.length == 0) {
            return new Reading(null, "", null);
        }
        String step = args[0].toLowerCase(Locale.ROOT);
        String[] words = args.clone();
        words[0] = step;
        ClientWaitOptions wait = ClientWaitOptions.split(words);
        if (wait == null) {
            return new Reading(null, step, null);
        }
        words = wait.getWords();
        ScreenOptions.Reading screenReading = ScreenOptions.read(words);
        if (screenReading.detail != null) {
            // Refused with what the words lack, before any other message's parser reads them:
            // a probe without its item, or a modifier key written as an option on a tooltip.
            return new Reading(null, step, screenReading.detail);
        }
        ScreenOptions screen = screenReading.options;
        if (screen != null) {
            if (ScreenOptions.TYPE.equals(screen.getStep())) {
                wait = wait.forTyping(screen.getTypeUnits(), screen.getDelay());
            }
            return new Reading(new ClientStepRoute(Message.SCREEN, step, screen, null, null, wait), step, null);
        }
        return new Reading(otherRoute(step, words, wait), step, null);
    }

    /** An input step, a player action or a lifecycle step; null for none of them. */
    private static ClientStepRoute otherRoute(String step, String[] words, ClientWaitOptions wait) {
        InputOptions input = InputOptions.parse(words);
        if (input != null && input.travelsAsInput()) {
            if (input.getPlayers() > 0) {
                wait = wait.forPlayers(input.getPlayersTicks());
            }
            return new ClientStepRoute(Message.INPUT, step, null, input, null, wait);
        }
        if (input != null) {
            // A plain click with the binding route spelled out: the click every 1.7.0 client takes.
            words = input.toPlayerActionWords();
        }
        if (PlayerActionOptions.isStep(step)) {
            PlayerActionOptions action = PlayerActionOptions.parse(words);
            return action == null ? null
                    : new ClientStepRoute(Message.PLAYER_ACTION, step, null, null, action, wait);
        }
        return ClientActionRequest.isValidStep(step)
                ? new ClientStepRoute(Message.LIFECYCLE, step, null, null, null, wait) : null;
    }

    /**
     * The route of {@code client await screen}: the screen message's screen wait, which the client
     * answers {@code done} once a matching screen is open or {@code failed} when its ticks run out,
     * and which waits in its bundle for that answer up to the client's ticks and an allowance
     * ({@link ClientWaitOptions#screenAwaitTimeout}), so the client's own answer comes first.
     */
    static ClientStepRoute screenWait(ClientWaitOptions.ScreenAwait await) {
        ScreenOptions screen = ScreenOptions.screenWait(await.getScreenClass(), await.getTicks());
        String[] words = screen.toWords().toArray(new String[0]);
        return new ClientStepRoute(Message.SCREEN, ScreenOptions.SCREEN_WAIT, screen, null, null,
                ClientWaitOptions.forScreenWait(words, ClientWaitOptions.screenAwaitTimeout(await.getTicks())));
    }

    /** The {@code message} of the error record of words refused with a detail. */
    static final String REFUSED_MESSAGE = "Client step refused: badArguments";

    /**
     * The error record of words refused with a detail: the detail on its own in {@code detail},
     * as the command inbox and the client request channel write theirs, and the step in the message.
     */
    static LogRecord refusalRecord(Reading reading) {
        return ToolkitLog.errorRecord(REFUSED_MESSAGE + " (" + reading.step + ")", reading.detail);
    }

    /** The typed command's answer to words refused with a detail, worded from that detail. */
    static String refusalText(Reading reading) {
        String meaning = ScreenOptions.detailText(reading.detail);
        return "/devtool client " + reading.step + ": badArguments, detail=" + reading.detail
                + (meaning == null ? "" : " (" + meaning + ")");
    }

    /** Whether the step pauses its bundle for the client's answer, so it needs a bundle run to pause. */
    boolean waits() {
        return wait.waits();
    }

    /**
     * Whether a step sent inside a bundle run is kept for waiting on: one that waits now, and every
     * hold, so a later {@code client await} in the same run can find it. Nothing else is kept, so a
     * step without a wait costs nothing beyond what it cost before waits existed.
     */
    boolean keptInRun() {
        return wait.waits() || heldInput() != null;
    }

    /**
     * The input a hold keeps down, which {@code client await} names it by: {@code use} or
     * {@code attack} for a hold of the mouse buttons' input, the binding's name for a key's hold;
     * null for any other step.
     */
    String heldInput() {
        if (message == Message.PLAYER_ACTION && PlayerActionOptions.HOLD.equals(step)) {
            return action.getArgument();
        }
        if (message == Message.INPUT && InputOptions.HOLD_INPUT.equals(step)) {
            return input.getMode();
        }
        if (message == Message.INPUT && InputOptions.KEY.equals(step) && InputOptions.HOLD.equals(input.getMode())) {
            return input.getName();
        }
        return null;
    }

    /**
     * The label of the picture the client takes after the step ({@code screenshot=}), or at a
     * hover's last tick; empty for none, and always for a lifecycle step, which takes none.
     */
    String screenshot() {
        switch (message) {
            case SCREEN:
                return screen.getScreenshot();
            case INPUT:
                return input.getScreenshot();
            case PLAYER_ACTION:
                return action.getScreenshot();
            default:
                return "";
        }
    }

    /** The step as the gate judges it; {@code logout} counts only for a lifecycle step. */
    ClientRequestGate.Step gateStep(boolean logout) {
        switch (message) {
            case SCREEN:
                return ClientRequestGate.Step.screenStep(screen);
            case INPUT:
                return ClientRequestGate.Step.inputStep(input);
            case PLAYER_ACTION:
                return ClientRequestGate.Step.playerAction(step, action.getScreenshotHide());
            default:
                return ClientRequestGate.Step.lifecycle(step, logout);
        }
    }
}
