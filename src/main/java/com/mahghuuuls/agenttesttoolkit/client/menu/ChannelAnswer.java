package com.mahghuuuls.agenttesttoolkit.client.menu;

/**
 * What the client request channel does with a request it claimed, by the step and the client's
 * state: busy while something else holds the client, the requests taken in a world, the refusal
 * of every other one there, or the menu's own checks. Pure, so the world's refusals and the busy
 * cases are tested without a game.
 *
 * <p>While single player is paused by an open screen (a config screen, the pause menu), the
 * screen steps are taken too, on that screen: no bundle step or command inbox request runs while
 * the game is paused, so the channel is the only way to work on such a screen.
 */
final class ChannelAnswer {

    /** The steps taken on the open screen while single player is paused. */
    static final java.util.List<String> PAUSED_SCREEN_STEPS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList(MenuRequest.SCREEN, MenuRequest.HOVER, MenuRequest.POINTER, MenuRequest.TYPE,
                    MenuRequest.CLICK, MenuRequest.SCREENSHOT));

    /** What the channel does with a request. */
    enum Answer {
        /** Another step, the toolkit's own leave or a quit is under way, or a world is joining. */
        BUSY,
        /** In a world: closing a screen that pauses single player. */
        CLOSE,
        /** In a world: leaving it, and then closing the game for a quit. */
        LEAVE_WORLD,
        /** A leave with no world open. */
        NOT_IN_WORLD,
        /** In a paused single-player world: a screen step on the screen that pauses it. */
        PAUSED_SCREEN,
        /** In a world, where the command inbox is the channel. */
        IN_WORLD,
        /** No world: the channel's menu checks decide. */
        AT_MENU
    }

    private ChannelAnswer() {
    }

    /**
     * Whether the screen steps are taken in a world: a single-player world, with its own server,
     * paused by an open screen (the pause note's state). A remote server's game never pauses.
     */
    static boolean pausedSinglePlayer(boolean worldOpen, boolean integratedServer, boolean paused) {
        return worldOpen && integratedServer && paused;
    }

    /** {@code paused=true} on the answer and records of a step taken on the screen that pauses single player. */
    static void markPaused(java.util.Map<String, String> fields, boolean paused) {
        if (paused) {
            fields.put("paused", "true");
        }
    }

    /**
     * @param step          the request's step
     * @param stepUnderWay  one of the channel's own steps is under way (a {@code connect}, {@code open} or
     *                      {@code create} until the join has ended and no joining screen is open, among others)
     * @param leaveUnderWay the toolkit is leaving the world: a reconnect, a {@code client quit}, or a
     *                      channel quit
     * @param worldOpen     a world is open
     * @param joining       a connecting, loading or terrain screen is open, as right after a join
     * @param pausedSinglePlayer a single-player world is open and an open screen pauses it
     */
    static Answer of(String step, boolean stepUnderWay, boolean leaveUnderWay, boolean worldOpen, boolean joining,
                     boolean pausedSinglePlayer) {
        if (stepUnderWay || leaveUnderWay) {
            return Answer.BUSY;
        }
        if (!worldOpen) {
            if (MenuRequest.LEAVE.equals(step)) {
                return joining ? Answer.BUSY : Answer.NOT_IN_WORLD;
            }
            return Answer.AT_MENU;
        }
        if (MenuRequest.CLOSE.equals(step)) {
            return Answer.CLOSE;
        }
        if (MenuRequest.QUIT.equals(step) || MenuRequest.LEAVE.equals(step)) {
            // One request, one answer: the agent sends it again once the world has opened.
            return joining ? Answer.BUSY : Answer.LEAVE_WORLD;
        }
        if (pausedSinglePlayer && PAUSED_SCREEN_STEPS.contains(step)) {
            return Answer.PAUSED_SCREEN;
        }
        return Answer.IN_WORLD;
    }
}
