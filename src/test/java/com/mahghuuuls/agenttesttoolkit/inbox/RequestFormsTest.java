package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.client.menu.MenuRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A refused request says the accepted form, whatever its first word is. */
class RequestFormsTest {

    private static final String[] WRONG = {"", " ! ! ! ! ! !", " bad=1", " x=1 x=1", " a b c d e f g h", " 9999 9999 9999"};

    @Test
    @DisplayName("no inbox line with an allowed first word is refused without a detail")
    void inbox() {
        List<String> starts = new ArrayList<String>(RequestForms.inboxVerbs());
        for (String step : RequestForms.clientSteps()) {
            starts.add("client " + step);
            starts.add("client for Bob " + step);
        }
        starts.add("client nonsense");
        starts.add("client for");
        starts.add("client for Bob");
        starts.add("client for @p respawn");
        starts.add("screenshot s1 wait=done waitTicks=0");
        int refused = 0;
        for (String start : starts) {
            for (String wrong : WRONG) {
                InboxRequest request = InboxRequest.parse("r1", start + wrong);
                if (!request.isAccepted()) {
                    assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, request.getRefusal(), start + wrong);
                    assertNotNull(request.getDetail(), start + wrong);
                    refused++;
                }
            }
        }
        assertTrue(refused > 100, "the words above are really wrong: " + refused);
    }

    @Test
    @DisplayName("no client request channel line with a known step is refused without a detail")
    void channel() {
        int refused = 0;
        for (String step : RequestForms.channelSteps()) {
            for (String wrong : WRONG) {
                MenuRequest request = MenuRequest.parse("m1", step + wrong);
                if (!request.isAccepted()) {
                    assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, request.getRefusal(), step + wrong);
                    assertNotNull(request.getDetail(), step + wrong);
                    refused++;
                }
            }
        }
        assertTrue(refused > 30, "the words above are really wrong: " + refused);
    }

    @Test
    @DisplayName("every client step the parsers know has a form of its own")
    void everyClientStep() {
        List<String> steps = new ArrayList<String>();
        steps.addAll(InputOptions.STEPS);
        steps.addAll(ScreenOptions.STEPS);
        steps.addAll(PlayerActionOptions.STEPS);
        for (String step : steps) {
            assertTrue(RequestForms.clientSteps().contains(step), step);
        }
    }

    @Test
    @DisplayName("the form is the one of the line's own words")
    void forms() {
        assertTrue(InboxRequest.parse("r1", "screenshot").getDetail().startsWith("use: screenshot <label>"));
        assertTrue(InboxRequest.parse("r1", "client for Bob select 9").getDetail().startsWith("use: client select <0-8>; also [wait="));
        assertTrue(InboxRequest.parse("r1", "client nonsense").getDetail().startsWith("use: client [for <player>] <step>"));
        assertEquals("use: connect <host[:port]> [retries=<1-5>]", MenuRequest.parse("m1", "connect").getDetail());
        assertEquals("probeNeedsItem", InboxRequest.parse("r1", "client hover 1 1 probe=true").getDetail(),
                "what was wrong comes first when it is known");
        assertNull(InboxRequest.parse("r1", "say hi").getDetail(), "a verb that is not allowed has no form");
        assertNull(MenuRequest.parse("m1", "say hi").getDetail());
        assertFalse(InboxRequest.parse("r1", "").isAccepted());
    }
}
