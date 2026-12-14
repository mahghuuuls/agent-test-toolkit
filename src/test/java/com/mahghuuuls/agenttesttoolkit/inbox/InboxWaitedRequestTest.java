package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which single inbox requests wait for the client's answer: a client step with {@code wait=started}
 * or {@code wait=done} on a step that takes it in a bundle. Any other request is answered at
 * dispatch, as before.
 */
class InboxWaitedRequestTest {

    private static InboxRequest parse(String line) {
        return InboxRequest.parse("w1", line);
    }

    @Test
    @DisplayName("a client step with wait=done or wait=started is waited, from either inbox's form")
    void waited() {
        for (String line : new String[] {"client respawn wait=done", "client close wait=started waitTicks=40",
                "client use wait=done", "client for Bob respawn wait=done", "client key key.jump press wait=started",
                "client screen wait=done", "client use expect=@e[type=cow] wait=done"}) {
            InboxRequest request = parse(line);
            assertTrue(request.isAccepted(), line);
            assertTrue(request.isWaited(), line);
        }
        assertEquals("devtool client for Bob respawn wait=done", parse("client for Bob respawn wait=done").getCommandLine(),
                "the line runs as written");
    }

    @Test
    @DisplayName("without wait=, with expect= alone or with wait=server, a request is answered at dispatch")
    void notWaited() {
        for (String line : new String[] {"client respawn", "client use", "client use expect=@e[type=cow]",
                "client select 1 wait=server", "client await use", "client focus lost", "run some_bundle"}) {
            InboxRequest request = parse(line);
            assertTrue(request.isAccepted(), line);
            assertFalse(request.isWaited(), line);
        }
    }

    @Test
    @DisplayName("a wait on a step that does not take it is still refused as bad arguments")
    void stepWithoutWait() {
        for (String line : new String[] {"client quit wait=done", "client focus lost wait=done",
                "client keys wait=done"}) {
            InboxRequest request = parse(line);
            assertFalse(request.isAccepted(), line);
            assertFalse(request.isWaited(), line);
        }
    }

    @Test
    @DisplayName("the options tell an explicit wait from one implied by expect=")
    void optionsSayIt() {
        assertTrue(ClientWaitOptions.split("respawn wait=done".split(" ")).waitsForInboxAnswer());
        assertTrue(ClientWaitOptions.split("use wait=started".split(" ")).waitsForInboxAnswer());
        assertFalse(ClientWaitOptions.split("use expect=@e[type=cow]".split(" ")).waitsForInboxAnswer());
        assertFalse(ClientWaitOptions.split("select 1 wait=server".split(" ")).waitsForInboxAnswer());
        assertFalse(ClientWaitOptions.split("use".split(" ")).waitsForInboxAnswer());
        assertTrue(ClientWaitOptions.split("type hello wait=done".split(" ")).waitsForInboxAnswer(),
                "typing keeps the explicit wait");
    }
}
