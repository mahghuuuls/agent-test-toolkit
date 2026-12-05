package com.mahghuuuls.agenttesttoolkit.wait;

import java.util.Collections;
import java.util.List;

/**
 * Whether one loaded chunk gets random ticks, by the game's own rule, and if not, why.
 *
 * <p>The server ticks a chunk's blocks at random (crops, leaves, fire, grass, ice) only when the
 * chunk is forced by a Forge ticket, or a player who watches the chunk and is not a spectator
 * stands less than 128 blocks from the chunk's centre, measured horizontally. This copies that
 * test from the server's chunk walk. The walk also ticks, once, a chunk whose light is not done or
 * that was never ticked; those are passing states of a fresh chunk and are left out, so a chunk
 * found off here stays off for as long as the players stay where they are.
 *
 * <p>Pure, so the rule and its 128-block edge are tested without a world.
 */
public final class RandomTickRule {

    /** The horizontal distance, in blocks, below which a watching player makes a chunk tick. */
    public static final double RANGE = 128.0D;

    /** What one chunk gets. The reason words are the record's. */
    public enum Verdict {
        /** Random ticks run here. */
        TICKED(null),
        /** Only spectators watch it, and spectators do not make a chunk tick. */
        SPECTATORS_ONLY("spectatorsOnly"),
        /** Players who are not spectators watch it, all of them 128 blocks or more from its centre. */
        PLAYERS_FAR("playersFar"),
        /** No player watches it. */
        NO_PLAYER("noPlayer");

        private final String reason;

        Verdict(String reason) {
            this.reason = reason;
        }

        /** The record's reason word; null for a chunk that ticks. */
        public String reason() {
            return reason;
        }
    }

    /** One player who watches the chunk: where they stand horizontally, and whether a spectator. */
    public static final class Watcher {
        final double x;
        final double z;
        final boolean spectator;

        public Watcher(double x, double z, boolean spectator) {
            this.x = x;
            this.z = z;
            this.spectator = spectator;
        }
    }

    private RandomTickRule() {
    }

    /**
     * @param chunkX   the chunk's x, in chunks
     * @param chunkZ   the chunk's z, in chunks
     * @param forced   whether a Forge ticket forces the chunk
     * @param watchers the players the server sends the chunk to; null for none
     */
    public static Verdict judge(int chunkX, int chunkZ, boolean forced, List<Watcher> watchers) {
        if (forced) {
            return Verdict.TICKED;
        }
        List<Watcher> all = watchers == null ? Collections.<Watcher>emptyList() : watchers;
        // The chunk's centre, as the game measures it: the middle of its 16 by 16 blocks.
        double centreX = chunkX * 16 + 8;
        double centreZ = chunkZ * 16 + 8;
        boolean spectator = false;
        boolean far = false;
        for (Watcher watcher : all) {
            if (watcher.spectator) {
                spectator = true;
                continue;
            }
            double dx = centreX - watcher.x;
            double dz = centreZ - watcher.z;
            // Strictly less, as the game compares it.
            if (dx * dx + dz * dz < RANGE * RANGE) {
                return Verdict.TICKED;
            }
            far = true;
        }
        // A spectator is named first: watched by one is the case people meet, a camera left in
        // spectator mode over the test area.
        if (spectator) {
            return Verdict.SPECTATORS_ONLY;
        }
        return far ? Verdict.PLAYERS_FAR : Verdict.NO_PLAYER;
    }
}
