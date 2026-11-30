package com.mahghuuuls.agenttesttoolkit.client.menu;

/**
 * What the client request channel does with a request it claimed, by the step and the client's
 * state: busy while something else holds the client, the two requests taken in a world, the
 * refusal of every other one there, or the menu's own checks. Pure, so the world's refusals and
 * the busy cases are tested without a game.
 */
final class ChannelAnswer {

    /** What the channel does with a request. */
    enum Answer {
        /** Another step, the toolkit's own leave or a quit is under way, or a world is joining. */
        BUSY,
        /** In a world: closing a screen that pauses single player. */
        CLOSE,
        /** In a world: leaving it and closing the game. */
        QUIT_WORLD,
        /** In a world, where the command inbox is the channel. */
        IN_WORLD,
        /** No world: the channel's menu checks decide. */
        AT_MENU
    }

    private ChannelAnswer() {
    }

    /**
     * @param step          the request's step
     * @param stepUnderWay  one of the channel's own steps is under way (a {@code connect}, {@code open} or
     *                      {@code create} until the player is in the world, among others)
     * @param leaveUnderWay the toolkit is leaving the world: a reconnect, a {@code client quit}, or a
     *                      channel quit
     * @param worldOpen     a world is open
     * @param joining       a connecting, loading or terrain screen is open, as right after a join
     */
    static Answer of(String step, boolean stepUnderWay, boolean leaveUnderWay, boolean worldOpen, boolean joining) {
        if (stepUnderWay || leaveUnderWay) {
            return Answer.BUSY;
        }
        if (!worldOpen) {
            return Answer.AT_MENU;
        }
        if (MenuRequest.CLOSE.equals(step)) {
            return Answer.CLOSE;
        }
        if (MenuRequest.QUIT.equals(step)) {
            // One request, one answer: the agent sends it again once the world has opened.
            return joining ? Answer.BUSY : Answer.QUIT_WORLD;
        }
        return Answer.IN_WORLD;
    }
}
