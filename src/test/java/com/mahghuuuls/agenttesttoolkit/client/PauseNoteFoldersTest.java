package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** Where the pause note goes; that a pause writes it needs a game. */
class PauseNoteFoldersTest {

    @Test
    @DisplayName("the note goes beside both inboxes")
    void bothInboxes() {
        File config = new File("config/devtool");
        assertArrayEquals(new File[] {new File(config, "inbox"), new File(config, "server-inbox")},
                PauseNote.directories(config));
        assertArrayEquals(new File[2], PauseNote.directories(null), "before the configuration loads");
    }
}
