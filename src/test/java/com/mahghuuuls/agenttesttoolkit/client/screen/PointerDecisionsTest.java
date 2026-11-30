package com.mahghuuuls.agenttesttoolkit.client.screen;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The pure decisions of the pointer steps: what a hover's expectation makes of what it saw, where
 * the pointer parks, and which way a screen click goes with each fallback.
 */
class PointerDecisionsTest {

    @Test
    @DisplayName("without an expected item a hover never fails on what it saw")
    void noExpectation() {
        assertNull(HoverDecision.decide("", false, "none"));
        assertNull(HoverDecision.decide("", true, "minecraft:stone"));
        assertNull(HoverDecision.decide(null, false, null));
    }

    @Test
    @DisplayName("an expected item passes on that item, fails noTooltip on nothing seen and wrongItem on another")
    void expectedItem() {
        assertNull(HoverDecision.decide("minecraft:stone", true, "minecraft:stone"));
        assertEquals(HoverDecision.REASON_NO_TOOLTIP, HoverDecision.decide("minecraft:stone", false, "none"));
        assertEquals(HoverDecision.REASON_WRONG_ITEM, HoverDecision.decide("minecraft:stone", true, "minecraft:dirt"));
        assertEquals(HoverDecision.REASON_WRONG_ITEM, HoverDecision.decide("minecraft:stone", true, "none"),
                "a button's hint is not the stone");
    }

    @Test
    @DisplayName("item=none expects a tooltip without an item: a button's own hint")
    void expectedNoItem() {
        assertNull(HoverDecision.decide("none", true, "none"));
        assertEquals(HoverDecision.REASON_NO_TOOLTIP, HoverDecision.decide("none", false, "none"),
                "nothing seen is not a hint seen");
        assertEquals(HoverDecision.REASON_WRONG_ITEM, HoverDecision.decide("none", true, "minecraft:stone"));
    }

    @Test
    @DisplayName("a hover is not decided before a frame was drawn at its point, and waits at most forty ticks for one")
    void frameBeforeDeciding() {
        assertTrue(HoverDecision.waitsForFrame(0, 0));
        assertTrue(HoverDecision.waitsForFrame(0, HoverDecision.FRAME_WAIT_TICKS - 1));
        assertFalse(HoverDecision.waitsForFrame(0, HoverDecision.FRAME_WAIT_TICKS), "decided on what it saw");
        assertFalse(HoverDecision.waitsForFrame(1, 0));
        assertEquals("noFrame", HoverDecision.frameDetail(0));
        assertNull(HoverDecision.frameDetail(1));
    }

    @Test
    @DisplayName("a hover parks at its end only when it ran its course and still holds the pointer on its screen")
    void parksAtEnd() {
        assertTrue(HoverDecision.parksAtEnd(true, false, true, true));
        assertFalse(HoverDecision.parksAtEnd(false, false, true, true), "no park asked");
        assertFalse(HoverDecision.parksAtEnd(true, true, true, true), "cut short by another step");
        assertFalse(HoverDecision.parksAtEnd(true, false, false, true), "a pointer release already let it go");
        assertFalse(HoverDecision.parksAtEnd(true, false, true, false), "another screen is open");
    }

    private static ScreenTargets.Button button(int x, int y, int width, int height, boolean visible) {
        return new ScreenTargets.Button(0, "b", x, y, width, height, true, visible);
    }

    private static ScreenTargets.SlotView slot(int x, int y) {
        return new ScreenTargets.SlotView(0, 0, x, y, "empty", 0, true);
    }

    private static final List<ScreenTargets.Button> NO_BUTTONS = Collections.emptyList();
    private static final List<ScreenTargets.SlotView> NO_SLOTS = Collections.emptyList();

    @Test
    @DisplayName("the pointer parks at the first free corner: top left, top right, bottom left, bottom right")
    void freeCorner() {
        assertArrayEquals(new int[] {0, 0}, ScreenTargets.freeCorner(320, 240, NO_BUTTONS, NO_SLOTS));
        List<ScreenTargets.Button> topLeft = Arrays.asList(button(0, 0, 20, 20, true));
        assertArrayEquals(new int[] {319, 0}, ScreenTargets.freeCorner(320, 240, topLeft, NO_SLOTS));
        List<ScreenTargets.Button> top = Arrays.asList(button(0, 0, 320, 20, true));
        assertArrayEquals(new int[] {0, 239}, ScreenTargets.freeCorner(320, 240, top, NO_SLOTS));
        List<ScreenTargets.Button> topAndLeftBottom = Arrays.asList(button(0, 0, 320, 20, true), button(0, 220, 30, 20, true));
        assertArrayEquals(new int[] {319, 239}, ScreenTargets.freeCorner(320, 240, topAndLeftBottom, NO_SLOTS));
        List<ScreenTargets.Button> everywhere = Arrays.asList(button(0, 0, 320, 240, true));
        assertNull(ScreenTargets.freeCorner(320, 240, everywhere, NO_SLOTS), "noFreePoint");
        assertNull(ScreenTargets.freeCorner(0, 240, NO_BUTTONS, NO_SLOTS), "a screen without a size");
    }

    @Test
    @DisplayName("a button's far edges are outside it, a hidden button covers nothing, and a slot reaches a unit past its edges")
    void cornerEdges() {
        List<ScreenTargets.Button> justShort = Arrays.asList(button(1, 1, 50, 50, true));
        assertArrayEquals(new int[] {0, 0}, ScreenTargets.freeCorner(320, 240, justShort, NO_SLOTS));
        List<ScreenTargets.Button> hidden = Arrays.asList(button(0, 0, 50, 50, false));
        assertArrayEquals(new int[] {0, 0}, ScreenTargets.freeCorner(320, 240, hidden, NO_SLOTS));
        // The game finds a slot at (1, 1) under the mouse at (0, 0) too.
        assertArrayEquals(new int[] {319, 0}, ScreenTargets.freeCorner(320, 240, NO_BUTTONS, Arrays.asList(slot(1, 1))));
        assertArrayEquals(new int[] {0, 0}, ScreenTargets.freeCorner(320, 240, NO_BUTTONS, Arrays.asList(slot(2, 2))));
        assertEquals("noFreePoint", ScreenTargets.REASON_NO_FREE_POINT);
    }

    @Test
    @DisplayName("a click goes through the queue unless direct is asked or the queue cannot be used, and says why")
    void clickRoute() {
        ClickRoute.Choice queued = ClickRoute.choose("", false, true, true, true, false);
        assertEquals(ClickRoute.QUEUE, queued.route);
        assertNull(queued.fallback);
        assertEquals(ClickRoute.QUEUE, ClickRoute.choose("queue", true, true, false, true, false).route,
                "a number key needs only the keyboard queue");
        ClickRoute.Choice direct = ClickRoute.choose("direct", false, false, false, false, true);
        assertEquals(ClickRoute.DIRECT, direct.route);
        assertNull(direct.fallback, "asked for, so no fallback");
        assertFallback(ClickRoute.FALLBACK_FOCUS_LOST, ClickRoute.choose("", false, true, true, true, true));
        assertFallback(ClickRoute.FALLBACK_NO_POINTER, ClickRoute.choose("", false, false, true, true, false));
        assertFallback(ClickRoute.FALLBACK_NO_MOUSE_QUEUE, ClickRoute.choose("queue", false, true, false, true, false));
        assertFallback(ClickRoute.FALLBACK_NO_KEY_QUEUE, ClickRoute.choose("", true, true, true, false, false));
        assertFallback(ClickRoute.FALLBACK_FOCUS_LOST, ClickRoute.choose("", false, false, false, false, true),
                "the focus is said first: it would hold the queue back even with every backend found");
    }

    private static void assertFallback(String fallback, ClickRoute.Choice choice) {
        assertFallback(fallback, choice, fallback);
    }

    private static void assertFallback(String fallback, ClickRoute.Choice choice, String message) {
        assertEquals(ClickRoute.DIRECT, choice.route, message);
        assertEquals(fallback, choice.fallback, message);
    }
}
