package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SentToClientResultTest {

    @Test
    @DisplayName("an unwaited client step's answer is done and says that the client did not report")
    void saysSo() {
        InboxRequest request = InboxRequest.parse("a", "client close");
        String sent = InboxResult.sentToClient(request).render();
        assertTrue(sent.contains("\"outcome\": \"done\"") && sent.contains("\"clientReport\": \"notWaited\""), sent);
        assertFalse(InboxResult.done(request).render().contains("clientReport"));
    }
}
