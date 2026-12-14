package com.mahghuuuls.agenttesttoolkit.client.screen;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Where a screen wait stands after one look at the open screen. */
class ScreenWaitDecisionTest {

    private static final List<String> CHEST = Arrays.asList("net.minecraft.client.gui.inventory.GuiChest",
            "net.minecraft.client.gui.inventory.GuiContainer", "net.minecraft.client.gui.GuiScreen");

    @Test
    @DisplayName("the class asked, or a superclass of the open screen, matches")
    void matches() {
        assertEquals(ScreenTargets.WaitState.MATCHED,
                ScreenTargets.screenWait(CHEST, "net.minecraft.client.gui.inventory.GuiChest", 0, 200));
        assertEquals(ScreenTargets.WaitState.MATCHED,
                ScreenTargets.screenWait(CHEST, "net.minecraft.client.gui.inventory.GuiContainer", 5, 200));
    }

    @Test
    @DisplayName("any screen matches when no class is asked; no screen never does")
    void anyScreen() {
        assertEquals(ScreenTargets.WaitState.MATCHED, ScreenTargets.screenWait(CHEST, "", 0, 200));
        assertEquals(ScreenTargets.WaitState.WAITING,
                ScreenTargets.screenWait(Collections.<String>emptyList(), "", 0, 200));
        assertEquals(ScreenTargets.WaitState.WAITING, ScreenTargets.screenWait(null, "", 1, 200));
    }

    @Test
    @DisplayName("another screen waits until the ticks run out, then times out; a match on the last tick counts")
    void timesOut() {
        String chat = "net.minecraft.client.gui.GuiChat";
        assertEquals(ScreenTargets.WaitState.WAITING, ScreenTargets.screenWait(CHEST, chat, 199, 200));
        assertEquals(ScreenTargets.WaitState.TIMED_OUT, ScreenTargets.screenWait(CHEST, chat, 200, 200));
        assertEquals(ScreenTargets.WaitState.MATCHED,
                ScreenTargets.screenWait(Arrays.asList(chat, "net.minecraft.client.gui.GuiScreen"), chat, 200, 200));
    }
}
