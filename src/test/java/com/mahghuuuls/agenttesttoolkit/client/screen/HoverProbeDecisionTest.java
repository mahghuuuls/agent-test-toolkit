package com.mahghuuuls.agenttesttoolkit.client.screen;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * What a hover's verdict is with and without a probe: a probe compares as the expectation does but
 * always ends {@code done}, and says whether it matched; a hover that is no probe keeps failing on
 * a mismatch, as before.
 */
class HoverProbeDecisionTest {

    @Test
    @DisplayName("a probe whose tooltip is the expected item ends done with matched=true")
    void probeMatch() {
        HoverDecision.Verdict verdict = HoverDecision.judge("minecraft:stone", true, "minecraft:stone", true);
        assertEquals("done", verdict.result);
        assertNull(verdict.reason);
        assertEquals(Boolean.TRUE, verdict.matched);
    }

    @Test
    @DisplayName("a probe whose tooltip is another item's, or has no item, ends done with matched=false")
    void probeMismatch() {
        for (String observed : new String[] {"minecraft:dirt", "none"}) {
            HoverDecision.Verdict verdict = HoverDecision.judge("minecraft:stone", true, observed, true);
            assertEquals("done", verdict.result, observed);
            assertNull(verdict.reason, observed);
            assertEquals(Boolean.FALSE, verdict.matched, observed);
        }
        HoverDecision.Verdict hint = HoverDecision.judge("none", true, "minecraft:stone", true);
        assertEquals("done", hint.result);
        assertEquals(Boolean.FALSE, hint.matched, "item=none expects a tooltip without an item");
    }

    @Test
    @DisplayName("a probe that saw no tooltip ends done with matched=false, never noTooltip")
    void probeNothingSeen() {
        HoverDecision.Verdict verdict = HoverDecision.judge("minecraft:stone", false, "none", true);
        assertEquals("done", verdict.result);
        assertNull(verdict.reason);
        assertEquals(Boolean.FALSE, verdict.matched);
        assertEquals(Boolean.FALSE, HoverDecision.judge("none", false, "none", true).matched,
                "nothing seen is not a hint seen, for a probe too");
    }

    @Test
    @DisplayName("a hover that is no probe keeps failing noTooltip and wrongItem, and names no match")
    void noProbeUnchanged() {
        HoverDecision.Verdict none = HoverDecision.judge("minecraft:stone", false, "none", false);
        assertEquals("failed", none.result);
        assertEquals(HoverDecision.REASON_NO_TOOLTIP, none.reason);
        assertNull(none.matched);
        HoverDecision.Verdict wrong = HoverDecision.judge("minecraft:stone", true, "minecraft:dirt", false);
        assertEquals("failed", wrong.result);
        assertEquals(HoverDecision.REASON_WRONG_ITEM, wrong.reason);
        HoverDecision.Verdict right = HoverDecision.judge("minecraft:stone", true, "minecraft:stone", false);
        assertEquals("done", right.result);
        assertNull(right.reason);
        assertNull(right.matched);
        assertEquals("done", HoverDecision.judge("", false, "none", false).result,
                "without an expected item a hover never fails on what it saw");
    }

    @Test
    @DisplayName("every hover's fields say it watched Forge's tooltip event; a probe adds probe=true and its match")
    void judgedFields() {
        Map<String, String> plain = new LinkedHashMap<String, String>();
        HoverDecision.putJudgedFields(plain, false, null);
        assertEquals(Collections.singletonMap("watched", "forgeTooltipEvent"), plain);

        Map<String, String> matched = new LinkedHashMap<String, String>();
        HoverDecision.putJudgedFields(matched, true,
                HoverDecision.judge("minecraft:stone", true, "minecraft:stone", true).matched);
        assertEquals(Arrays.asList("probe", "matched", "watched"), new ArrayList<String>(matched.keySet()));
        assertEquals("true", matched.get("probe"));
        assertEquals("true", matched.get("matched"));
        assertEquals("forgeTooltipEvent", matched.get("watched"));

        Map<String, String> missed = new LinkedHashMap<String, String>();
        HoverDecision.putJudgedFields(missed, true, HoverDecision.judge("minecraft:stone", false, "none", true).matched);
        assertEquals("false", missed.get("matched"));
        assertEquals("true", missed.get("probe"));
        assertEquals("forgeTooltipEvent", missed.get("watched"));

        Map<String, String> cut = new LinkedHashMap<String, String>();
        HoverDecision.putJudgedFields(cut, true, null);
        assertEquals(Arrays.asList("probe", "watched"), new ArrayList<String>(cut.keySet()),
                "a probe cut short or refused judged nothing, so it names no match");
    }
}
