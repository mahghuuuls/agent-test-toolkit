package com.mahghuuuls.agenttesttoolkit.client;

/**
 * When {@code client focus gained force=true} may set the game's own focus, and when a forced
 * focus ends and why.
 *
 * <p>Pure, so every refusal and every end is tested without a game; {@link ForcedFocus} reads the
 * game's state, asks here, and writes the game's focus field.
 *
 * <p>The force is refused with a screen open, since the game keeps its focus off while a screen
 * shows, and while the pause on lost focus is on, since the game would open its pause menu at its
 * next check of an inactive window and so end the force at once. When the game already has its
 * focus, nothing is forced: the game holds the mouse its own way then, and only its own call may
 * give it up again, so the toolkit leaves that focus alone. A forced focus ends when the step's own
 * {@code focus lost} comes, when a screen is about to open or is open, when the player leaves the
 * world, when something else already cleared the game's focus, and when the window really becomes
 * active: the game then takes its focus its own way, unless a toolkit hold has the attack key down
 * ({@link #takeover}).
 */
final class ForcedFocusRule {

    /** Refused while the game's pause on lost focus is on. */
    static final String REASON_PAUSE_ON_LOST_FOCUS = "pauseOnLostFocus";

    /** The force ended at {@code client focus lost}. */
    static final String REASON_FOCUS_LOST = "focusLost";
    /** The force ended because a screen was about to open, or was open. */
    static final String REASON_SCREEN_OPENED = "screenOpened";
    /** The force ended because the player left the world. */
    static final String REASON_LEFT_WORLD = "leftWorld";
    /** The force ended because the real window gained focus. */
    static final String REASON_WINDOW_FOCUSED = "windowFocused";
    /** The force ended because something other than the toolkit already cleared the game's focus. */
    static final String REASON_FOCUS_CLEARED = "focusCleared";

    /** What {@code focus gained force=true} does. */
    enum Start {
        /** Refused: {@link #refusal} says why. */
        REFUSED,
        /** The game already has its focus: answered {@code done}, nothing forced, the field left alone. */
        ALREADY_FOCUSED,
        /** The toolkit sets the game's focus and owns it until the force ends. */
        FORCE
    }

    /** What may end a forced focus. */
    enum Event {
        /** {@code client focus lost} was taken. */
        FOCUS_LOST,
        /** A screen is about to open; the screen may be null, which closes one and ends nothing. */
        SCREEN_OPENING,
        /** A client tick starts. */
        TICK
    }

    private ForcedFocusRule() {
    }

    /**
     * The refusal of a forced focus, or null when it may go on.
     *
     * @param worldOpen        a world and a player are there
     * @param screenOpen       a screen is open, or about to open from a step taken this tick
     * @param pauseOnLostFocus the game's pause on lost focus is on
     */
    static String refusal(boolean worldOpen, boolean screenOpen, boolean pauseOnLostFocus) {
        if (!worldOpen) {
            return PlayerActionGate.REASON_NO_WORLD;
        }
        if (screenOpen) {
            return PlayerActionGate.REASON_SCREEN_OPEN;
        }
        if (pauseOnLostFocus) {
            return REASON_PAUSE_ON_LOST_FOCUS;
        }
        return null;
    }

    /**
     * What a forced focus asked now does: refused as {@link #refusal} says; else nothing forced when
     * the game already has its focus; else forced.
     *
     * @param gameFocus the game's own focus field is set now
     */
    static Start start(boolean worldOpen, boolean screenOpen, boolean pauseOnLostFocus, boolean gameFocus) {
        if (refusal(worldOpen, screenOpen, pauseOnLostFocus) != null) {
            return Start.REFUSED;
        }
        return gameFocus ? Start.ALREADY_FOCUSED : Start.FORCE;
    }

    /**
     * Why a forced focus ends at this event, or null when it goes on (or there is none).
     *
     * @param forced        a forced focus is on
     * @param screenOpening for {@link Event#SCREEN_OPENING}, the screen about to open is not null
     * @param worldOpen     a world and a player are there
     * @param screenOpen    for {@link Event#TICK}, a screen is open
     * @param gameFocus     for {@link Event#TICK}, the game's own focus field is still set
     * @param windowActive  for {@link Event#TICK}, the real window has focus
     */
    static String endReason(boolean forced, Event event, boolean screenOpening, boolean worldOpen,
                            boolean screenOpen, boolean gameFocus, boolean windowActive) {
        if (!forced) {
            return null;
        }
        switch (event) {
            case FOCUS_LOST:
                return REASON_FOCUS_LOST;
            case SCREEN_OPENING:
                if (!screenOpening) {
                    return null;
                }
                // Leaving a world opens a screen once the world is gone: that is the leave.
                return worldOpen ? REASON_SCREEN_OPENED : REASON_LEFT_WORLD;
            default:
                if (!worldOpen) {
                    return REASON_LEFT_WORLD;
                }
                if (screenOpen) {
                    return REASON_SCREEN_OPENED;
                }
                if (!gameFocus) {
                    return REASON_FOCUS_CLEARED;
                }
                return windowActive ? REASON_WINDOW_FOCUSED : null;
        }
    }

    /**
     * Whether ending the force clears the game's focus field: only while a force is on, which means
     * the toolkit set it, and the field is still set. A field something else already cleared is
     * left as it is, so the toolkit never writes over a focus the game itself gave or took. With
     * {@link Takeover#KEEP_DIGGING} the field stays set and this is not asked.
     */
    static boolean clearsField(boolean forced, boolean gameFocus) {
        return forced && gameFocus;
    }

    /** How the game gets its focus once a force has ended. */
    enum Takeover {
        /** Not at all: the game stays without focus until something gives it. */
        NONE,
        /** Its own way, as a click into the window would. */
        GAME,
        /** The focus stays set and the game takes the mouse, without its own call. */
        KEEP_DIGGING
    }

    /**
     * How the game gets its focus once the force has ended: only when the real window gained focus
     * and no screen is open. The game's own call also blocks digging until the attack key is let
     * go, so that the click that brought a person back does not break a block. A held attack of the
     * toolkit's own is no such click and must go on digging, so then that call is not made.
     *
     * @param attackHeld a toolkit hold has the attack key down, or puts it down in this tick
     */
    static Takeover takeover(String endReason, boolean screenOpen, boolean attackHeld) {
        if (!REASON_WINDOW_FOCUSED.equals(endReason) || screenOpen) {
            return Takeover.NONE;
        }
        return attackHeld ? Takeover.KEEP_DIGGING : Takeover.GAME;
    }
}
