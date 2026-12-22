package com.mahghuuuls.agenttesttoolkit.wait;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OpenScreensTest {

    @Test
    @DisplayName("the last word of a client counts, and without one, or after it left, the screen is unknown")
    void lastWord() {
        UUID player = UUID.randomUUID();
        assertEquals("unknown", OpenScreens.of(player));
        OpenScreens.said(player, "a.Chest");
        OpenScreens.said(player, "none");
        assertEquals("none", OpenScreens.of(player));
        assertEquals("unknown", OpenScreens.of(UUID.randomUUID()));
        OpenScreens.loggedOut(player);
        assertEquals("unknown", OpenScreens.of(player));
    }
}
