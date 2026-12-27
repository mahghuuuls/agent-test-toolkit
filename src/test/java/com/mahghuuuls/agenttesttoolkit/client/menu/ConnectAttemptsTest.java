package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a connect tries again, and what its answer says of the attempts. */
class ConnectAttemptsTest {

    @Test
    @DisplayName("only the game's own read timeout before the join is a login without an answer")
    void noAnswer() {
        assertTrue(ConnectAttempts.isNoAnswer(true, "disconnect.timeout"));
        assertFalse(ConnectAttempts.isNoAnswer(false, "disconnect.timeout"), "a connection lost after the join");
        assertFalse(ConnectAttempts.isNoAnswer(true, "disconnect.genericReason"), "a refused connection");
        assertFalse(ConnectAttempts.isNoAnswer(true, "multiplayer.disconnect.kicked"));
        assertFalse(ConnectAttempts.isNoAnswer(true, null), "a server's own text, even one that says Timed out");
    }

    @Test
    @DisplayName("a silent login is tried again as often as asked, and any other end stops at once")
    void retries() {
        ConnectAttempts two = new ConnectAttempts(2);
        assertTrue(two.ended(true, 30010L));
        two.next();
        assertTrue(two.ended(true, 30020L));
        two.next();
        assertFalse(two.ended(true, 30030L), "the last attempt");
        assertEquals("{attempts=3, attemptsMs=30010,30020,30030, lastReason=noAnswer}", two.fields(99999L).toString(),
                "each attempt ended on its screen, so nothing is added");

        ConnectAttempts joined = new ConnectAttempts(2);
        assertTrue(joined.ended(true, 30010L));
        joined.next();
        assertEquals("{attempts=2, attemptsMs=30010,1200, lastReason=noAnswer}", joined.fields(1200L).toString(),
                "the attempt that joined has its time too");

        ConnectAttempts closed = new ConnectAttempts(5);
        assertFalse(closed.ended(false, 2000L));
        assertEquals("{attempts=1}", closed.fields(1L).toString());

        ConnectAttempts plain = new ConnectAttempts(0);
        assertFalse(plain.ended(true, 30000L), "not without being asked");
        assertEquals("{attempts=1}", plain.fields(1L).toString());
    }

    @Test
    @DisplayName("retries takes 1 to 5, once, after the address")
    void words() {
        assertEquals(0, MenuRequest.parse("m", "connect localhost:25570").getRetries());
        MenuRequest three = MenuRequest.parse("m", "connect localhost:25570 retries=3");
        assertTrue(three.isAccepted());
        assertEquals(3, three.getRetries());
        assertEquals(1, three.getArgs().size());
        for (String bad : new String[] {"retries=0", "retries=6", "retries=", "retries=10", "retries=x", "Retries=2",
                "retries=2 retries=2"}) {
            assertFalse(MenuRequest.parse("m", "connect localhost " + bad).isAccepted(), bad);
        }
        assertFalse(MenuRequest.parse("m", "connect retries=2").isAccepted());
    }
}
