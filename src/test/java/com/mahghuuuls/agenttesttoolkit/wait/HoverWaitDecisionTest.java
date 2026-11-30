package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.client.screen.HoverDecision;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A waiting hover's failure keys: the client's {@code noTooltip} and {@code wrongItem} become
 * keys of their own, any other failure stays {@code actionFailed}, and the reason words the
 * server reads are the ones the client writes.
 */
class HoverWaitDecisionTest {

    private static ClientWaitDecision.Decision done(String result, String reason) {
        return ClientWaitDecision.decide(ClientWaitDecision.MODE_DONE, result, reason, null, null, null, null, null);
    }

    @Test
    @DisplayName("a hover that saw no tooltip or another item fails with its own key")
    void hoverKeys() {
        ClientWaitDecision.Decision none = done("failed", "noTooltip");
        assertEquals(ClientWaitDecision.Status.FAILED, none.getStatus());
        assertEquals("devtool.client.noTooltip", none.getKey());
        assertEquals("result=failed reason=noTooltip", none.getDetail());
        assertEquals("devtool.client.wrongItem", done("failed", "wrongItem").getKey());
        assertEquals(ClientWaitDecision.Status.SATISFIED, done("done", null).getStatus());
    }

    @Test
    @DisplayName("any other failed or refused hover is actionFailed, a refusal with the same word included")
    void otherFailures() {
        assertEquals(ClientWaitDecision.KEY_ACTION_FAILED, done("failed", "screenChanged").getKey());
        assertEquals(ClientWaitDecision.KEY_ACTION_FAILED, done("refused", "noTooltip").getKey(),
                "only a hover that ran saw what it saw");
        assertEquals(ClientWaitDecision.KEY_ACTION_FAILED, done("failed", "nextAction").getKey());
    }

    @Test
    @DisplayName("the server reads the reason words the client's hover writes")
    void sameWords() {
        assertEquals(HoverDecision.REASON_NO_TOOLTIP, ClientWaitDecision.REASON_NO_TOOLTIP);
        assertEquals(HoverDecision.REASON_WRONG_ITEM, ClientWaitDecision.REASON_WRONG_ITEM);
    }
}
