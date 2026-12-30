package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;

/**
 * Whether the server refuses a client step at once, and with which key, from what it knows
 * about the sender: one place for every step, so the lifecycle steps, the player actions and the
 * newer input and screen steps cannot drift apart, and every refusal is tested without a game.
 *
 * <p>{@link #neededVersion} is the one owner of the toolkit version each step needs: the version
 * check of {@link #refusal} and the versions a refusal's message names both read it.
 */
final class ClientRequestGate {

    /** A refusal: the failure key a bundle can tolerate, and the log line's text. */
    enum Refusal {
        NOT_DEAD(ClientSubCommand.KEY_NOT_DEAD, "Client respawn refused: not dead"),
        DEAD(ClientSubCommand.KEY_DEAD, "Client action refused: dead"),
        BUSY(ClientSubCommand.KEY_BUSY, "Client action refused: a reconnect is under way"),
        /** A second respawn or close while the first still waits for its answer. */
        STEP_PENDING(ClientSubCommand.KEY_BUSY, "Client step refused: the same step still waits for its answer"),
        NO_CLIENT(ClientSubCommand.KEY_NO_CLIENT, "Client action target has no toolkit 1.4.0 or later"),
        CLIENT_TOO_OLD(ClientSubCommand.KEY_NO_CLIENT, "Client step needs a newer toolkit on the client"),
        NOT_ALLOWED(ClientSubCommand.KEY_NOT_ALLOWED, "Client has not allowed actions");

        final String key;
        final String message;

        Refusal(String key, String message) {
            this.key = key;
            this.message = message;
        }
    }

    /** Which message a step travels in, which decides what the client must be able to read. */
    enum Kind {
        /** Reconnect, respawn, close, quit. */
        LIFECYCLE,
        /** The player actions' own message. */
        PLAYER_ACTION,
        /** The input and screen messages. */
        NEW_STEP
    }

    /** One step as the gate sees it: its name, its message, and the words that raise its version. */
    static final class Step {
        final String name;
        final Kind kind;
        /** A reconnect's {@code logout}. */
        final boolean logout;
        /** What a player action's screenshot leaves out, as written; empty for nothing. */
        final String hide;
        /** A screen click names its route, a word only a 1.11.0 client parses. */
        final boolean routeGiven;
        /** A hover is a probe, a word only a 1.12.0 client parses. */
        final boolean probeGiven;
        /** A hover or a click on a button or a point holds modifier keys, words only a 1.13.0 client parses. */
        final boolean keysGiven;
        /** A {@code focus gained} forces the game's focus ({@code force=true}), a word only a 1.13.0 client parses. */
        final boolean forceGiven;
        /** A recording waits for players ({@code players=}), a word only a 1.16.0 client parses. */
        final boolean playersGiven;
        /** A key's name in quotes or a slot named by its item, words only a 1.17.0 client reads. */
        final boolean from117;

        private Step(String name, Kind kind, boolean logout, String hide, boolean routeGiven, boolean probeGiven,
                     boolean keysGiven) {
            this(name, kind, logout, hide, routeGiven, probeGiven, keysGiven, false, false, false);
        }

        private Step(String name, Kind kind, boolean logout, String hide, boolean routeGiven, boolean probeGiven,
                     boolean keysGiven, boolean forceGiven, boolean playersGiven, boolean from117) {
            this.name = name;
            this.kind = kind;
            this.logout = logout;
            this.hide = hide == null ? "" : hide;
            this.routeGiven = routeGiven;
            this.probeGiven = probeGiven;
            this.keysGiven = keysGiven;
            this.forceGiven = forceGiven;
            this.playersGiven = playersGiven;
            this.from117 = from117;
        }

        static Step lifecycle(String name, boolean logout) {
            return new Step(name, Kind.LIFECYCLE, logout, "", false, false, false);
        }

        /** A player action whose screenshot leaves out this set ({@code screenshotHide}); empty for none. */
        static Step playerAction(String name, String hide) {
            return new Step(name, Kind.PLAYER_ACTION, false, hide, false, false, false);
        }

        /** A player action whose screenshot leaves the chat or the HUD out, or nothing: the 1.8.0 values. */
        static Step playerAction(String name, boolean hideScreenshot) {
            return playerAction(name, hideScreenshot ? HideSet.CHAT : "");
        }

        static Step newStep(String name) {
            return new Step(name, Kind.NEW_STEP, false, "", false, false, false);
        }

        /** An input step, whose words decide the version it needs: {@code force=true} on {@code focus gained}, {@code players=} on a recording. */
        static Step inputStep(InputOptions options) {
            return new Step(options.getStep(), Kind.NEW_STEP, false, "", false, false, false, options.isForce(),
                    options.getPlayers() > 0, options.isNameQuoted());
        }

        /** A step on the open screen, whose words decide the version it needs. */
        static Step screenStep(ScreenOptions options) {
            return new Step(options.getStep(), Kind.NEW_STEP, false, "", !options.getRoute().isEmpty(),
                    options.isProbe(),
                    // A container tooltip's keys are read by every client that takes the step.
                    (ScreenOptions.HOVER.equals(options.getStep()) || ScreenOptions.CLICK.equals(options.getStep()))
                            && !options.modifierKeys().isEmpty(), false, false, !options.getSlotItem().isEmpty());
        }

        /** A lifecycle step or a player action, told apart by its name, as the command words are. */
        static Step of(String name, boolean logout, boolean hideScreenshot) {
            return PlayerActionOptions.isStep(name) ? playerAction(name, hideScreenshot) : lifecycle(name, logout);
        }
    }

    /** What the server knows about the sender and its client when the step is asked. */
    static final class Facts {
        final boolean dead;
        final boolean busy;
        /** The client has the toolkit at 1.4.0 or later, so it says hello and reads a step. */
        final boolean speaksActions;
        /** What the client said in its hello; null before any hello. */
        final Boolean allowed;
        /** The version the client said hello with; null before any hello. */
        final String helloVersion;
        /** A respawn or close of the step's own kind still waits for its answer from this client. */
        final boolean stepPending;

        Facts(boolean dead, boolean busy, boolean speaksActions, Boolean allowed, String helloVersion) {
            this(dead, busy, speaksActions, allowed, helloVersion, false);
        }

        Facts(boolean dead, boolean busy, boolean speaksActions, Boolean allowed, String helloVersion,
              boolean stepPending) {
            this.dead = dead;
            this.busy = busy;
            this.speaksActions = speaksActions;
            this.allowed = allowed;
            this.helloVersion = helloVersion;
            this.stepPending = stepPending;
        }
    }

    /** The first toolkit that says hello and takes a client step; the mod list already proves it. */
    static final int[] FIRST_VERSION = {1, 4, 0};

    /**
     * The steps of the new message families that only a 1.11.0 client parses: an older one would
     * answer them {@code badArguments}, so they are refused at once with the versions instead.
     */
    static final java.util.List<String> STEPS_FROM_1_11_0 = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList(ScreenOptions.HOVER, ScreenOptions.POINTER, ScreenOptions.TYPE,
                    ScreenOptions.CONFIG));

    /**
     * The steps that only a 1.12.0 client parses, refused at once to an older one for the same
     * reason: reading where the player looks, and switching the HUD heights' records.
     */
    static final java.util.List<String> STEPS_FROM_1_12_0 = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList(InputOptions.CAMERA, InputOptions.HUD));

    /**
     * The steps that only a 1.13.0 client parses, refused at once to an older one for the same
     * reason: the screen wait that {@code client await screen} sends.
     */
    static final java.util.List<String> STEPS_FROM_1_13_0 = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList(ScreenOptions.SCREEN_WAIT));

    /**
     * The steps that only a 1.14.0 client parses, refused at once to an older one for the same
     * reason: the client's recordings and the body pose.
     */
    static final java.util.List<String> STEPS_FROM_1_14_0 = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList(InputOptions.RECORD, InputOptions.POSE));

    /** The step that only a 1.15.0 client parses, refused at once to an older one for the same reason: a body turned. */
    static final java.util.List<String> STEPS_FROM_1_15_0 = java.util.Collections.singletonList(InputOptions.BODY);

    /** The step that only a 1.17.0 client parses, refused at once to an older one for the same reason: the view distance. */
    static final java.util.List<String> STEPS_FROM_1_17_0 = java.util.Collections.singletonList(InputOptions.DISTANCE);

    private ClientRequestGate() {
    }

    /**
     * The toolkit version a client needs for this step: the input and screen steps need the
     * message only 1.9.0 reads, and a hover, the pointer, typing, a config screen and a click that
     * names its route the words
     * only 1.11.0 parses, and the camera read, the HUD heights' switch and a probe hover the words
     * only 1.12.0 parses, and a hover or a button or point click holding modifier keys, a forced
     * focus and the screen wait the words only 1.13.0 parses, and a recording and the body pose
     * the words only 1.14.0 parses; a player
     * action needs 1.7.0, or what its screenshot's {@code hide} needs when that is more; a
     * reconnect's logout 1.7.0; a quit 1.5.0; any other step the first version.
     */
    static int[] neededVersion(Step step) {
        switch (step.kind) {
            case NEW_STEP:
                if (step.from117 || STEPS_FROM_1_17_0.contains(step.name)) {
                    return ToolkitChannel.VERSION_1_17_0;
                }
                if (step.playersGiven) {
                    return ToolkitChannel.VERSION_1_16_0;
                }
                if (STEPS_FROM_1_15_0.contains(step.name)) {
                    return ToolkitChannel.VERSION_1_15_0;
                }
                if (STEPS_FROM_1_14_0.contains(step.name)) {
                    return ToolkitChannel.VERSION_1_14_0;
                }
                if (step.keysGiven || step.forceGiven || STEPS_FROM_1_13_0.contains(step.name)) {
                    return ToolkitChannel.VERSION_1_13_0;
                }
                if (STEPS_FROM_1_12_0.contains(step.name) || step.probeGiven) {
                    return ToolkitChannel.VERSION_1_12_0;
                }
                return STEPS_FROM_1_11_0.contains(step.name) || step.routeGiven
                        ? ToolkitChannel.VERSION_1_11_0 : ToolkitChannel.VERSION_1_9_0;
            case PLAYER_ACTION:
                return step.hide.isEmpty() ? ToolkitChannel.VERSION_1_7_0 : hideVersion(step.hide);
            default:
                if (step.logout) {
                    return ToolkitChannel.VERSION_1_7_0;
                }
                return ClientActionRequest.QUIT.equals(step.name) ? ToolkitChannel.VERSION_1_5_0 : FIRST_VERSION;
        }
    }

    /**
     * The toolkit version a client needs to leave this set out of a screenshot, for the command
     * and for an action's {@code screenshotHide}: {@code chat} or {@code hud} alone 1.8.0, which
     * reads only those; {@code toasts}, or any comma list, 1.9.0. Null for nothing left out.
     */
    static int[] hideVersion(String hide) {
        if (hide == null || hide.isEmpty()) {
            return null;
        }
        return HideSet.CHAT.equals(hide) || HideSet.HUD.equals(hide)
                ? ToolkitChannel.VERSION_1_8_0 : ToolkitChannel.VERSION_1_9_0;
    }

    /** The refusal of this step, or null when it may be sent. */
    static Refusal refusal(Step step, Facts facts) {
        if (step.kind == Kind.LIFECYCLE) {
            return lifecycleRefusal(step, facts);
        }
        // The version first: an older client has no handler for the step's message and would
        // drop the connection on it, whatever it allows.
        if (!facts.speaksActions) {
            return Refusal.NO_CLIENT;
        }
        if (tooOld(step, facts)) {
            return Refusal.CLIENT_TOO_OLD;
        }
        if (!Boolean.TRUE.equals(facts.allowed)) {
            return Refusal.NOT_ALLOWED;
        }
        if (facts.busy) {
            return Refusal.BUSY;
        }
        if (facts.dead && needsLivingPlayer(step)) {
            // A dead player's click would act on nothing.
            return Refusal.DEAD;
        }
        return null;
    }

    private static Refusal lifecycleRefusal(Step step, Facts facts) {
        if (ClientActionRequest.RESPAWN.equals(step.name) && !facts.dead) {
            // Known here at once; the client hears of the death a tick later.
            return Refusal.NOT_DEAD;
        }
        if (facts.busy) {
            // A second step would be lost in the leave, or answered in place of the reconnect's report.
            return Refusal.BUSY;
        }
        if (facts.stepPending) {
            // Its answer could not be told from the first one's.
            return Refusal.STEP_PENDING;
        }
        if (!facts.speaksActions) {
            return Refusal.NO_CLIENT;
        }
        if (tooOld(step, facts)) {
            return Refusal.CLIENT_TOO_OLD;
        }
        if (!Boolean.TRUE.equals(facts.allowed)) {
            return Refusal.NOT_ALLOWED;
        }
        return null;
    }

    /**
     * Whether the client's hello is older than the step needs. Judged once a hello has come; a
     * quit's version only for a client that allows actions, as when quit was added, so a 1.4.0
     * client that does not allow them is still told {@code notAllowed}.
     */
    private static boolean tooOld(Step step, Facts facts) {
        int[] needed = neededVersion(step);
        if (needed == FIRST_VERSION) {
            return false;
        }
        boolean judged = ClientActionRequest.QUIT.equals(step.name) && step.kind == Kind.LIFECYCLE
                ? Boolean.TRUE.equals(facts.allowed) : facts.allowed != null;
        return judged && !atLeast(facts.helloVersion, needed);
    }

    /** Whether a client that said hello with this version is too old for the step. */
    static boolean needsNewer(Step step, String helloVersion) {
        return !atLeast(helloVersion, neededVersion(step));
    }

    /**
     * Whether a dead player cannot take this step. Choosing a slot, opening the inventory,
     * listing the bindings, the camera view and describing the screen are sent to a dead player.
     */
    private static boolean needsLivingPlayer(Step step) {
        if (step.kind == Kind.PLAYER_ACTION) {
            return PlayerActionOptions.needsLivingPlayer(step.name);
        }
        return InputOptions.needsLivingPlayer(step.name) && ScreenOptions.needsLivingPlayer(step.name);
    }

    /**
     * The arguments of a refusal's message. A version refusal folds the client's version and the
     * one needed into the player argument: an older client shows the message from its own
     * language file, which has one placeholder, so only text inside that first argument reaches
     * it. The two versions follow on their own for whoever reads the arguments.
     */
    static Object[] arguments(Refusal refusal, String player, String helloVersion, Step step) {
        if (refusal != Refusal.NO_CLIENT && refusal != Refusal.CLIENT_TOO_OLD) {
            return new Object[] {player};
        }
        return versionArguments(player, helloVersion, neededVersion(step), "this step");
    }

    /**
     * A version refusal's arguments, for a step or for the screenshot command: the client's
     * version and the one needed, folded into the first argument for an older client's message.
     *
     * @param what what needs the version, as the text names it: {@code this step}, {@code this screenshot}
     */
    static Object[] versionArguments(String player, String helloVersion, int[] needed, String what) {
        String has = helloVersion == null || helloVersion.isEmpty() ? "none" : helloVersion;
        String needs = ToolkitChannel.versionText(needed);
        return new Object[] {player + " (client toolkit " + has + ", " + what + " needs " + needs + ")", has, needs};
    }

    private static boolean atLeast(String version, int[] minimum) {
        return version != null && ToolkitChannel.atLeast(version, minimum);
    }
}
