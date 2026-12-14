package com.mahghuuuls.agenttesttoolkit.client.menu;

/**
 * Whether a menu step that enters a world ({@code connect}, {@code open}, {@code create}) has
 * reached the end of its join, the moment it may answer {@code done}.
 *
 * <p>The player joins the client's world inside the game's own join handling, one call before the
 * terrain screen opens, and that screen closes only once the server has placed the player. A step
 * answered at the join itself would say {@code done} while the joining screen is still up, and a
 * {@code quit} sent at once would then be refused {@code busy}. So the join counts as ended only
 * once it was seen, the client has a world and a player, and no joining screen (connecting,
 * loading, downloading terrain) is open.
 *
 * <p>Pure, so the rule is tested without a game; the channel reads the game's state and asks here.
 */
final class JoinEnded {

    private JoinEnded() {
    }

    /**
     * @param joinSeen      the step's player joined a world (the channel saw the join event)
     * @param worldSet      the client has a world
     * @param playerSet     the client has a player
     * @param joiningScreen a connecting, loading or terrain screen is open
     */
    static boolean hasEnded(boolean joinSeen, boolean worldSet, boolean playerSet, boolean joiningScreen) {
        return joinSeen && worldSet && playerSet && !joiningScreen;
    }
}
