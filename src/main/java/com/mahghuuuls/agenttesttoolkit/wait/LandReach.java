package com.mahghuuuls.agenttesttoolkit.wait;

import java.util.List;

/** How far from a player land can become ready by itself. Pure. */
final class LandReach {

    /** The limits the game puts on the view distance of its server. */
    private static final int LEAST = 3;
    private static final int MOST = 32;

    private LandReach() {
    }

    /**
     * In chunks. A chunk is decorated only with its neighbours loaded, so decorated land ends one chunk
     * earlier.
     */
    static int of(int viewDistance, boolean populated) {
        int sent = Math.max(LEAST, Math.min(MOST, viewDistance));
        return populated ? sent - 1 : sent;
    }

    /** Whether no player, given by chunk x and z, is near enough. The game sends squares, so the longer side counts. */
    static boolean isBeyond(int chunkX, int chunkZ, List<int[]> players, int reach) {
        for (int[] player : players) {
            if (Math.max(Math.abs(player[0] - chunkX), Math.abs(player[1] - chunkZ)) <= reach) {
                return false;
            }
        }
        return true;
    }
}
