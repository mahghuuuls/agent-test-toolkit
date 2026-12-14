package com.mahghuuuls.agenttesttoolkit.client.screen;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The client's screen wait counts its ticks from the look at its taking and times out at its last. */
class ScreenWaitClockTest {

    private static final List<String> NONE = Collections.emptyList();
    private static final List<String> CHAT = Arrays.asList("net.minecraft.client.gui.GuiChat",
            "net.minecraft.client.gui.GuiScreen");

    @Test
    @DisplayName("a screen already open passes as the wait is taken, before any tick")
    void passesAtOnce() {
        ScreenWait wait = new ScreenWait("net.minecraft.client.gui.GuiChat", 3);
        assertEquals(ScreenTargets.WaitState.MATCHED, wait.taken(CHAT));
        assertEquals(0, wait.waited());
    }

    @Test
    @DisplayName("each tick's end counts one tick; with no match it times out on the last")
    void timesOut() {
        ScreenWait wait = new ScreenWait("net.minecraft.client.gui.GuiChat", 3);
        assertEquals(ScreenTargets.WaitState.WAITING, wait.taken(NONE));
        assertEquals(ScreenTargets.WaitState.WAITING, wait.tickEnd(NONE));
        assertEquals(ScreenTargets.WaitState.WAITING, wait.tickEnd(NONE));
        assertEquals(ScreenTargets.WaitState.TIMED_OUT, wait.tickEnd(NONE));
        assertEquals(3, wait.waited());
    }

    @Test
    @DisplayName("a screen that opens on a later tick passes then, the last tick included")
    void passesLater() {
        ScreenWait wait = new ScreenWait("", 2);
        assertEquals(ScreenTargets.WaitState.WAITING, wait.taken(NONE));
        assertEquals(ScreenTargets.WaitState.WAITING, wait.tickEnd(NONE));
        assertEquals(ScreenTargets.WaitState.MATCHED, wait.tickEnd(CHAT), "any screen, on the last tick");
    }
}
