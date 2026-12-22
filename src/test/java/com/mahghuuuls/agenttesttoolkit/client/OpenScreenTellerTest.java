package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenScreenTellerTest {

    private final Object connection = new Object();

    @Test
    @DisplayName("told once, then at each change, and from the start on another connection")
    void changes() {
        OpenScreenTeller teller = new OpenScreenTeller();
        assertTrue(teller.isNews(connection, "1.15.0", "none"));
        assertFalse(teller.isNews(connection, "1.15.0", "none"));
        assertTrue(teller.isNews(connection, "1.15.0", "a.Chest"));
        assertTrue(teller.isNews(connection, "1.15.0", "none"));
        assertTrue(teller.isNews(new Object(), "1.15.0", "none"));
    }

    @Test
    @DisplayName("nothing goes to an older server, to one that said no hello, or without a connection")
    void onlyToAServerThatReadsIt() {
        OpenScreenTeller teller = new OpenScreenTeller();
        assertFalse(teller.isNews(connection, "1.14.0", "none"));
        assertFalse(teller.isNews(connection, null, "none"));
        assertFalse(teller.isNews(null, "1.15.0", "none"));
        assertTrue(teller.isNews(connection, "1.15.0", "none"), "the hello came later");
    }

    @Test
    @DisplayName("the client's word for no screen is the one a run's end knows")
    void sameWord() {
        assertEquals(BundleRecorder.NO_SCREEN, PlayerInput.screenName(null));
    }

    @Test
    @DisplayName("a chat that closes after its line is sent is known, the bed's is not")
    void chats() {
        assertTrue(ClientActionExecutor.closesAfterSending(net.minecraft.client.gui.GuiChat.class));
        assertTrue(ClientActionExecutor.closesAfterSending(HistoryHiddenChat.class));
        assertFalse(ClientActionExecutor.closesAfterSending(net.minecraft.client.gui.GuiSleepMP.class));
    }

    @Test
    @DisplayName("after a leave the same connection is told again, so nothing of it was kept")
    void leave() {
        OpenScreenTeller teller = new OpenScreenTeller();
        Object connection = new Object();
        assertTrue(teller.isNews(connection, "1.15.0", "none"));
        assertFalse(teller.isNews(null, null, "none"));
        assertTrue(teller.isNews(connection, "1.15.0", "none"));
    }
}
