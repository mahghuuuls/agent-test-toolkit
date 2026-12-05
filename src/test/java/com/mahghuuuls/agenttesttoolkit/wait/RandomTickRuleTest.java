package com.mahghuuuls.agenttesttoolkit.wait;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The game's random-tick rule for one chunk, as {@link RandomTickRule} copies it: a forced chunk
 * ticks; a watching player who is not a spectator makes it tick only when less than 128 blocks from
 * the chunk's centre, measured horizontally; spectators never do; and why a chunk is off.
 */
class RandomTickRuleTest {

    /** Chunk (2, -3): its centre is at x = 40, z = -40. */
    private static final int CX = 2;
    private static final int CZ = -3;
    private static final double CENTRE_X = 40.0D;
    private static final double CENTRE_Z = -40.0D;

    private static RandomTickRule.Watcher player(double x, double z) {
        return new RandomTickRule.Watcher(x, z, false);
    }

    private static RandomTickRule.Watcher spectator(double x, double z) {
        return new RandomTickRule.Watcher(x, z, true);
    }

    @Test
    @DisplayName("a forced chunk ticks with nobody watching it")
    void forced() {
        assertEquals(RandomTickRule.Verdict.TICKED, RandomTickRule.judge(CX, CZ, true, null));
        assertEquals(RandomTickRule.Verdict.TICKED, RandomTickRule.judge(CX, CZ, true,
                Collections.singletonList(spectator(CENTRE_X, CENTRE_Z))));
    }

    @Test
    @DisplayName("a spectator standing on the chunk does not make it tick: spectatorsOnly")
    void spectatorInRange() {
        RandomTickRule.Verdict verdict = RandomTickRule.judge(CX, CZ, false,
                Collections.singletonList(spectator(CENTRE_X, CENTRE_Z)));
        assertEquals(RandomTickRule.Verdict.SPECTATORS_ONLY, verdict);
        assertEquals("spectatorsOnly", verdict.reason());
    }

    @Test
    @DisplayName("a player who is not a spectator ticks the chunk at 127 blocks from its centre, not at 129, nor at exactly 128")
    void distanceEdge() {
        assertEquals(RandomTickRule.Verdict.TICKED, RandomTickRule.judge(CX, CZ, false,
                Collections.singletonList(player(CENTRE_X + 127.0D, CENTRE_Z))));
        assertEquals(RandomTickRule.Verdict.PLAYERS_FAR, RandomTickRule.judge(CX, CZ, false,
                Collections.singletonList(player(CENTRE_X + 129.0D, CENTRE_Z))));
        assertEquals(RandomTickRule.Verdict.PLAYERS_FAR, RandomTickRule.judge(CX, CZ, false,
                Collections.singletonList(player(CENTRE_X, CENTRE_Z - 128.0D))));
        // Horizontal: 127 blocks along a diagonal, in x and z together.
        double side = 127.0D / Math.sqrt(2.0D);
        assertEquals(RandomTickRule.Verdict.TICKED, RandomTickRule.judge(CX, CZ, false,
                Collections.singletonList(player(CENTRE_X - side, CENTRE_Z + side))));
        assertEquals("playersFar", RandomTickRule.Verdict.PLAYERS_FAR.reason());
    }

    @Test
    @DisplayName("no watcher at all: noPlayer")
    void noWatcher() {
        assertEquals(RandomTickRule.Verdict.NO_PLAYER, RandomTickRule.judge(CX, CZ, false, null));
        assertEquals(RandomTickRule.Verdict.NO_PLAYER, RandomTickRule.judge(CX, CZ, false,
                Collections.<RandomTickRule.Watcher>emptyList()));
        assertEquals("noPlayer", RandomTickRule.Verdict.NO_PLAYER.reason());
        assertNull(RandomTickRule.Verdict.TICKED.reason());
    }

    @Test
    @DisplayName("one player in range among spectators makes the chunk tick; a spectator beside a far player is named first")
    void mixed() {
        assertEquals(RandomTickRule.Verdict.TICKED, RandomTickRule.judge(CX, CZ, false,
                Arrays.asList(spectator(CENTRE_X, CENTRE_Z), player(CENTRE_X + 10.0D, CENTRE_Z))));
        assertEquals(RandomTickRule.Verdict.SPECTATORS_ONLY, RandomTickRule.judge(CX, CZ, false,
                Arrays.asList(player(CENTRE_X + 200.0D, CENTRE_Z), spectator(CENTRE_X, CENTRE_Z))));
    }
}
