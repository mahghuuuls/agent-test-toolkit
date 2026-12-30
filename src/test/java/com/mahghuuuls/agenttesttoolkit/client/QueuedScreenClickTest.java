package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A queued screen click's stages over a stand-in game and a stand-in mouse library: the press
 * after a drawn frame and the release a tick later; the three ways it goes direct with nothing
 * pressed; a release the queue cannot take; and a screen that changed before the press.
 */
class QueuedScreenClickTest {

    /** The mouse library's pointer values. */
    private static final class FakeMouse implements Pointer.Backend {
        float x = 500;
        float y = 300;
        boolean failWrites;

        @Override
        public float[] read() {
            return new float[] {x, y};
        }

        @Override
        public void write(float newX, float newY) {
            if (failWrites) {
                throw new IllegalStateException("broken");
            }
            x = newX;
            y = newY;
        }

        @Override
        public float[] valuesFor(int pixelX, int pixelY) {
            return new float[] {pixelX, pixelY};
        }
    }

    /** The game as the click sees it: what it queued, and whether its queue takes the next event. */
    private static final class FakeGame implements QueuedScreenClick.Game {
        Object screen;
        final List<Boolean> queued = new ArrayList<Boolean>();
        boolean refuseDown;
        boolean refuseUp;
        String failure = "IllegalStateException";
        int directReleases;
        String releaseDetail;

        FakeGame(Object screen) {
            this.screen = screen;
        }

        @Override
        public Object currentScreen() {
            return screen;
        }

        @Override
        public void putTick(Map<String, String> fields, String name) {
            fields.put(name, "7");
        }

        @Override
        public boolean add(boolean down) {
            if (down ? refuseDown : refuseUp) {
                return false;
            }
            queued.add(down);
            return true;
        }

        @Override
        public String queueFailure() {
            String named = failure;
            failure = null;
            return named;
        }

        @Override
        public String releaseDirectly() {
            directReleases++;
            return releaseDetail;
        }
    }

    /** What the click told its owner. */
    private static final class Outcome implements QueuedScreenClick.Done {
        String result;
        String reason;
        Map<String, String> fields;
        String fallback;
        String detail;
        int calls;

        @Override
        public void finished(String result, String reason, Map<String, String> fields) {
            calls++;
            this.result = result;
            this.reason = reason;
            this.fields = fields;
        }

        @Override
        public void notPressed(String fallback, String detail) {
            calls++;
            this.fallback = fallback;
            this.detail = detail;
        }
    }

    private static final Object SCREEN = new Object();

    private final FakeMouse mouse = new FakeMouse();
    private final Pointer pointer = new Pointer(new QueueChoice<Pointer.Backend>(() -> true, () -> mouse,
            () -> {
                throw new NoSuchFieldException("cleanroom");
            }));
    private final FakeGame game = new FakeGame(SCREEN);
    private final Outcome outcome = new Outcome();

    private QueuedScreenClick click(boolean numberKey) {
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        assertTrue(id != 0);
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("route", "queue");
        return new QueuedScreenClick(pointer, SCREEN, id, numberKey, false, fields, outcome, game);
    }

    /** One frame drawn with the pointer at the point, as a render tick start does. */
    private void frame() {
        pointer.follow(SCREEN, true);
    }

    @Test
    @DisplayName("the press waits for a drawn frame, the release follows a tick later, and the record comes at that tick's end")
    void pressAndRelease() {
        QueuedScreenClick click = click(false);
        click.tickStart();
        assertTrue(game.queued.isEmpty(), "no frame drawn at the point yet");
        frame();
        click.tickStart();
        assertEquals(java.util.Arrays.asList(true), game.queued);
        click.tickEnd();
        assertEquals(0, outcome.calls, "the release has not been read yet");
        click.tickStart();
        assertEquals(java.util.Arrays.asList(true, false), game.queued);
        click.tickEnd();
        assertEquals("done", outcome.result);
        assertEquals("7", outcome.fields.get("pressedTick"));
        assertEquals("7", outcome.fields.get("releasedTick"));
        assertTrue(click.isFinished());
        assertEquals(Pointer.State.HELD, pointer.state(), "let go one tick after the release");
        click.tickStart();
        assertEquals(Pointer.State.FREE, pointer.state());
        assertTrue(click.isOver());
    }

    @Test
    @DisplayName("without a drawn frame the press goes in after five ticks anyway")
    void frameWaitIsBounded() {
        QueuedScreenClick click = click(false);
        for (int i = 0; i < QueuedScreenClick.MAX_FRAME_WAIT_TICKS - 1; i++) {
            click.tickStart();
        }
        assertTrue(game.queued.isEmpty());
        click.tickStart();
        assertEquals(java.util.Arrays.asList(true), game.queued);
    }

    @Test
    @DisplayName("a pointer lost before the press takes the click direct with noPointer, nothing queued")
    void pointerLost() {
        QueuedScreenClick click = click(false);
        mouse.failWrites = true;
        frame();
        click.tickStart();
        assertEquals("noPointer", outcome.fallback);
        assertEquals("IllegalStateException: broken", outcome.detail, "the library's exception, named once");
        assertTrue(game.queued.isEmpty());
        assertNull(outcome.result, "no record of its own: the direct click writes it");
        assertTrue(click.isFinished());
    }

    @Test
    @DisplayName("a mouse queue that will not take the press takes the click direct with noMouseQueue")
    void mouseQueueFails() {
        QueuedScreenClick click = click(false);
        game.refuseDown = true;
        frame();
        click.tickStart();
        assertEquals("noMouseQueue", outcome.fallback);
        assertEquals("IllegalStateException", outcome.detail);
        assertTrue(game.queued.isEmpty());
        assertEquals(1, outcome.calls);
    }

    @Test
    @DisplayName("a number key whose keyboard queue will not take it goes direct with noKeyQueue")
    void keyQueueFails() {
        QueuedScreenClick click = click(true);
        game.refuseDown = true;
        frame();
        click.tickStart();
        assertEquals("noKeyQueue", outcome.fallback);
    }

    @Test
    @DisplayName("a release the queue cannot take goes through the screen's own release and the click fails releaseNotQueued")
    void releaseNotQueued() {
        QueuedScreenClick click = click(false);
        frame();
        click.tickStart();
        game.refuseUp = true;
        game.releaseDetail = "eventButtonKept";
        click.tickStart();
        assertEquals(1, game.directReleases, "the button comes up through the screen's handler");
        assertEquals("failed", outcome.result);
        assertEquals(QueuedScreenClick.REASON_RELEASE_NOT_QUEUED, outcome.reason);
        assertEquals("IllegalStateException,eventButtonKept", outcome.fields.get("detail"));
        assertNull(outcome.fallback, "the press was in, so no direct click follows");
        assertTrue(click.isFinished());
    }

    @Test
    @DisplayName("a screen gone before the press fails screenChanged with nothing pressed; once pressed, the release still follows")
    void screenChanged() {
        QueuedScreenClick before = click(false);
        game.screen = new Object();
        before.tickStart();
        assertEquals("failed", outcome.result);
        assertEquals("screenChanged", outcome.reason);
        assertTrue(game.queued.isEmpty());

        Outcome second = new Outcome();
        FakeGame opened = new FakeGame(SCREEN);
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        QueuedScreenClick after = new QueuedScreenClick(pointer, SCREEN, id, false, false,
                new LinkedHashMap<String, String>(), second, opened);
        frame();
        after.tickStart();
        // The press opened another screen, as Inventory Button Bar's button opens the backpack.
        opened.screen = new Object();
        after.tickStart();
        assertEquals(java.util.Arrays.asList(true, false), opened.queued);
        after.tickEnd();
        assertEquals("done", second.result);
        assertFalse(second.fields.containsKey("detail"));
    }

    /** LWJGL 2's own key buffer, standing in for the game's keyboard for a click's modifier keys. */
    private final java.nio.ByteBuffer keyBuffer = java.nio.ByteBuffer.allocate(256);

    private boolean shiftDown() {
        return keyBuffer.get(org.lwjgl.input.Keyboard.KEY_LSHIFT) != 0;
    }

    /** A button or point click holding Shift, in the test's key buffer, read back from it. */
    private QueuedScreenClick clickWithShift() {
        ClickKeys keys = ClickKeys.of("shift", SCREEN, new RawKeys.Lwjgl2(keyBuffer),
                () -> shiftDown() ? "shift" : "");
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        assertTrue(id != 0);
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("keys", "shift");
        return new QueuedScreenClick(pointer, SCREEN, id, false, false, keys, fields, outcome, game);
    }

    @Test
    @DisplayName("a click's keys: down from the press, kept over a refill, read in the press's tick, up once the record is due")
    void keysHeldFromPressToRelease() {
        QueuedScreenClick click = clickWithShift();
        click.tickStart();
        assertFalse(shiftDown(), "nothing held while the press waits for a frame");
        frame();
        click.tickStart();
        assertEquals(java.util.Arrays.asList(true), game.queued);
        assertTrue(shiftDown(), "down for the tick that reads the press");
        click.tickEnd();
        // The frame's refill from the real keyboard, where nothing is pressed.
        keyBuffer.put(org.lwjgl.input.Keyboard.KEY_LSHIFT, (byte) 0);
        RawHold.writeAll();
        assertTrue(shiftDown(), "written again before the frame draws");
        keyBuffer.put(org.lwjgl.input.Keyboard.KEY_LSHIFT, (byte) 0);
        RawHold.writeAll();
        click.tickStart();
        assertTrue(shiftDown(), "and at the release's tick start");
        click.tickEnd();
        assertEquals("done", outcome.result);
        assertEquals("shift", outcome.fields.get("keys"));
        assertEquals("shift", outcome.fields.get("keysSeen"), "what the game read in the press's tick");
        assertFalse(shiftDown(), "up after the click");
    }

    @Test
    @DisplayName("a click's keys go up when the press cannot go in, so the direct click that follows holds its own")
    void keysUpWhenNotPressed() {
        QueuedScreenClick click = clickWithShift();
        game.refuseDown = true;
        frame();
        click.tickStart();
        assertEquals("noMouseQueue", outcome.fallback);
        assertFalse(shiftDown(), "nothing left down for the direct route to inherit");
    }

    @Test
    @DisplayName("a click's keys go up when its release fails, and the record still says what was read")
    void keysUpWhenReleaseFails() {
        QueuedScreenClick click = clickWithShift();
        frame();
        click.tickStart();
        click.tickEnd();
        game.refuseUp = true;
        click.tickStart();
        assertEquals("failed", outcome.result);
        assertEquals("shift", outcome.fields.get("keysSeen"));
        assertFalse(shiftDown());
    }

    @Test
    @DisplayName("a screen the press opened finds the keys up; the click's own screen keeps them; nothing is held for a click that never pressed")
    void keysAndScreens() {
        QueuedScreenClick click = clickWithShift();
        frame();
        click.tickStart();
        click.screenOpening(SCREEN);
        assertTrue(shiftDown(), "its own screen again keeps them");
        click.screenOpening(new Object());
        assertFalse(shiftDown(), "up before the new screen reads a key");
        RawHold.writeAll();
        click.tickStart();
        assertFalse(shiftDown(), "never written again");
        click.tickEnd();
        assertEquals("done", outcome.result);
        assertEquals("shift", outcome.fields.get("keysSeen"), "read before they went up");

        Outcome second = new Outcome();
        FakeGame changed = new FakeGame(new Object());
        ClickKeys keys = ClickKeys.of("shift", SCREEN, new RawKeys.Lwjgl2(keyBuffer),
                () -> shiftDown() ? "shift" : "");
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        QueuedScreenClick gone = new QueuedScreenClick(pointer, SCREEN, id, false, false, keys,
                new LinkedHashMap<String, String>(), second, changed);
        gone.tickStart();
        assertEquals("screenChanged", second.reason);
        assertFalse(second.fields.containsKey("keysSeen"), "never pressed, never read");
        assertFalse(shiftDown());
    }
}
