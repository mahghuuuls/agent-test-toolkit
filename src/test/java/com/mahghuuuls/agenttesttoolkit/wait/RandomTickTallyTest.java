package com.mahghuuuls.agenttesttoolkit.wait;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A watch's tally of its checks: which reason a reader sees first, which check is the worst, and
 * the {@code WORLD_TICKS} fields with their names, order and values.
 */
class RandomTickTallyTest {

    private static final String SPECTATORS = RandomTickRule.Verdict.SPECTATORS_ONLY.reason();
    private static final String FAR = RandomTickRule.Verdict.PLAYERS_FAR.reason();
    private static final String NOBODY = RandomTickRule.Verdict.NO_PLAYER.reason();

    @Test
    @DisplayName("spectatorsOnly is shown before playersFar, and playersFar before noPlayer, in either order")
    void reasonOrder() {
        assertEquals(Arrays.asList("spectatorsOnly", "playersFar", "noPlayer"), Arrays.asList(SPECTATORS, FAR, NOBODY));
        assertTrue(RandomTickTally.rank(SPECTATORS) < RandomTickTally.rank(FAR));
        assertTrue(RandomTickTally.rank(FAR) < RandomTickTally.rank(NOBODY));
        assertEquals(SPECTATORS, RandomTickTally.worse(NOBODY, SPECTATORS));
        assertEquals(SPECTATORS, RandomTickTally.worse(SPECTATORS, NOBODY));
        assertEquals(SPECTATORS, RandomTickTally.worse(FAR, SPECTATORS));
        assertEquals(FAR, RandomTickTally.worse(NOBODY, FAR));
        assertEquals(FAR, RandomTickTally.worse(FAR, NOBODY));
        assertEquals(NOBODY, RandomTickTally.worse(null, NOBODY));
        assertNull(RandomTickTally.worse(null, null));
    }

    @Test
    @DisplayName("checks with every chunk ticking write nothing")
    void allTicked() {
        RandomTickTally tally = new RandomTickTally();
        tally.check(RandomTickTally.AREA_ARENA, 0, 4, 0, null);
        tally.check(RandomTickTally.AREA_ARENA, 0, 4, 0, null);
        assertFalse(tally.anyOff());
        assertEquals(2, tally.fields(1, "delayTicks").get("checks"));
        assertEquals(0, tally.fields(1, "delayTicks").get("offChecks"));
    }

    @Test
    @DisplayName("the worst check is the first with the most chunks off, and the fields name it, in order")
    void worstCheckAndFields() {
        RandomTickTally tally = new RandomTickTally();
        tally.check(RandomTickTally.AREA_OPERATOR, 0, 1, 0, null);
        tally.check(RandomTickTally.AREA_ARENA, -1, 9, 2, NOBODY);
        tally.check(RandomTickTally.AREA_ARENA, -1, 9, 5, SPECTATORS);
        tally.check(RandomTickTally.AREA_ARENA, -1, 9, 5, FAR);
        tally.check(RandomTickTally.AREA_OPERATOR, 0, 1, 1, NOBODY);
        assertTrue(tally.anyOff());

        Map<String, Object> expected = new LinkedHashMap<String, Object>();
        expected.put("step", 3);
        expected.put("wait", "record");
        expected.put("randomTicks", "off");
        expected.put("reason", "spectatorsOnly");
        expected.put("area", "arena");
        expected.put("dimension", -1);
        expected.put("chunksOff", 5);
        expected.put("chunks", 9);
        expected.put("offChecks", 4);
        expected.put("checks", 5);
        Map<String, Object> fields = tally.fields(3, "record");
        assertEquals(expected, fields);
        assertEquals(Arrays.asList(expected.keySet().toArray()), Arrays.asList(fields.keySet().toArray()),
                "the fields' order");
    }

    @Test
    @DisplayName("the operator's chunk is named operator")
    void operatorArea() {
        RandomTickTally tally = new RandomTickTally();
        tally.check(RandomTickTally.AREA_OPERATOR, 0, 1, 1, NOBODY);
        Map<String, Object> fields = tally.fields(0, "delayTicks");
        assertEquals("operator", fields.get("area"));
        assertEquals("noPlayer", fields.get("reason"));
        assertEquals("delayTicks", fields.get("wait"));
        assertEquals(1, fields.get("chunksOff"));
    }
}
