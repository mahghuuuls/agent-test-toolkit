package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of an inbox picture that is answered once it is saved. */
class WaitedPictureRequestTest {

    private static InboxRequest parse(String line) {
        return InboxRequest.parse("p1", line);
    }

    @Test
    @DisplayName("wait=done is taken off the picture's command and becomes its await")
    void waited() {
        InboxRequest request = parse("screenshot a wait=done");
        assertTrue(request.isAccepted() && request.isWaited());
        assertEquals("devtool screenshot a", request.getCommandLine());
        assertEquals("devtool await screenshot a 200", request.getWaitLine());
    }

    @Test
    @DisplayName("the picture's delay comes on top of the default wait, and waitTicks replaces both")
    void ticks() {
        assertEquals("devtool await screenshot a 640", parse("screenshot a 440 hide=hud wait=done").getWaitLine());
        InboxRequest request = parse("screenshot a 440 hide=hud wait=done waitTicks=1200");
        assertEquals("devtool screenshot a 440 hide=hud", request.getCommandLine());
        assertEquals("devtool await screenshot a 1200", request.getWaitLine());
    }

    @Test
    @DisplayName("without wait the request is what it was")
    void notWaited() {
        InboxRequest request = parse("screenshot a 5 hide=hud");
        assertTrue(request.isAccepted());
        assertFalse(request.isWaited());
        assertNull(request.getWaitLine());
        assertEquals("devtool screenshot a 5 hide=hud", request.getCommandLine());
    }

    @Test
    @DisplayName("other waits, limits and orders are bad arguments")
    void refused() {
        for (String line : new String[]{"screenshot a wait=started", "screenshot a waitTicks=5",
                "screenshot a waitTicks=5 wait=done", "screenshot a wait=done waitTicks=0",
                "screenshot a wait=done waitTicks=1201", "screenshot a wait=done waitTicks=x",
                "screenshot a wait=done hide=hud", "screenshot a wait=done wait=done", "screenshot wait=done",
                "screenshot waitTicks=5"}) {
            assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, parse(line).getRefusal(), line);
        }
    }
}
