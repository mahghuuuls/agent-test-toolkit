package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The pointer's holds over a stand-in for the mouse library: the real position saved and put
 * back, the point written again over each poll, the let go when the screen changes, and a
 * backend that fails. Both libraries' ways are covered: one whose poll overwrites the values each
 * frame (LWJGL 2), and one whose values only a real motion changes (Cleanroom).
 */
class PointerTest {

    /** The library's two values, which a test changes as a poll or a motion would. */
    private static final class FakeMouse implements Pointer.Backend {
        float x;
        float y;
        boolean failWrites;
        int writes;

        FakeMouse(float x, float y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public float[] read() {
            return new float[] {x, y};
        }

        @Override
        public void write(float newX, float newY) {
            if (failWrites) {
                throw new IllegalStateException("broken");
            }
            writes++;
            x = newX;
            y = newY;
        }

        @Override
        public float[] valuesFor(int pixelX, int pixelY) {
            return new float[] {pixelX, pixelY};
        }
    }

    private static Pointer pointerOn(final FakeMouse mouse) {
        return new Pointer(new QueueChoice<Pointer.Backend>(() -> true, () -> mouse,
                () -> {
                    throw new NoSuchFieldException("cleanroom");
                }));
    }

    private static final Object SCREEN = new Object();

    @Test
    @DisplayName("a hold writes the point and its release puts the real position back")
    void holdAndRestore() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        assertTrue(id != 0);
        assertEquals(Pointer.State.HELD, pointer.state());
        assertArrayEquals(new float[] {40, 60}, mouse.read());
        assertEquals(Boolean.TRUE, pointer.release(id));
        assertArrayEquals(new float[] {500, 300}, mouse.read(), "the person's position is back");
        assertEquals(Pointer.State.FREE, pointer.state());
        assertNull(pointer.release(), "nothing left to let go");
    }

    @Test
    @DisplayName("a poll that writes the real position is overwritten each frame, and the latest real one is put back")
    void pollOverwrites() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        // LWJGL 2's poll at the end of a frame: the real position, which the person moved meanwhile.
        mouse.x = 510;
        mouse.y = 305;
        pointer.follow(SCREEN, true);
        assertArrayEquals(new float[] {40, 60}, mouse.read(), "written again before the next draw");
        assertEquals(1, pointer.frames());
        pointer.follow(SCREEN, false);
        assertEquals(1, pointer.frames(), "a tick start is no frame");
        assertEquals(Boolean.TRUE, pointer.release(id));
        assertArrayEquals(new float[] {510, 305}, mouse.read(), "the latest real position");
    }

    @Test
    @DisplayName("a library that only a motion changes keeps the point between writes, and gets the saved position back")
    void motionOnly() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        pointer.follow(SCREEN, true);
        pointer.follow(SCREEN, false);
        assertArrayEquals(new float[] {40, 60}, mouse.read());
        assertEquals(Boolean.TRUE, pointer.release(id));
        assertArrayEquals(new float[] {500, 300}, mouse.read(), "the values saved when the hold started");
    }

    @Test
    @DisplayName("the pointer lets go by itself when another screen is open, and its owner reads how")
    void screenChanged() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long id = pointer.holdAt(SCREEN, 40, 60, true);
        assertEquals(Pointer.State.PARKED, pointer.state());
        pointer.follow(new Object(), true);
        assertEquals(Pointer.State.FREE, pointer.state());
        assertFalse(pointer.holds(id));
        assertArrayEquals(new float[] {500, 300}, mouse.read());
        assertEquals(Boolean.TRUE, pointer.release(id), "the automatic release put the position back");
        pointer.follow(null, true);
        assertArrayEquals(new float[] {500, 300}, mouse.read(), "a free pointer writes nothing");
    }

    @Test
    @DisplayName("a second hold takes the pointer over: the first one's release leaves it, and the real position stays saved")
    void takenOver() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long first = pointer.holdAt(SCREEN, 40, 60, false);
        long second = pointer.holdAt(SCREEN, 70, 80, false);
        assertNull(pointer.release(first), "another step has it now");
        assertArrayEquals(new float[] {70, 80}, mouse.read());
        assertTrue(pointer.holds(second));
        assertEquals(Boolean.TRUE, pointer.release(second));
        assertArrayEquals(new float[] {500, 300}, mouse.read(), "not the first hold's point");
    }

    @Test
    @DisplayName("a backend that fails in use lets the pointer go and refuses it for the launch, naming the failure once")
    void failure() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long id = pointer.holdAt(SCREEN, 40, 60, false);
        mouse.failWrites = true;
        pointer.follow(SCREEN, true);
        assertFalse(pointer.holds(id));
        assertFalse(pointer.available());
        assertEquals("IllegalStateException: broken", pointer.takeFailureName());
        assertNull(pointer.takeFailureName());
        assertEquals(0, pointer.holdAt(SCREEN, 1, 1, false), "no hold once refused");
    }

    @Test
    @DisplayName("no backend in this game: nothing is held, and the refusal names both libraries")
    void noBackend() {
        Pointer pointer = new Pointer(new QueueChoice<Pointer.Backend>(() -> true,
                () -> {
                    throw new NoSuchFieldException("x");
                },
                () -> {
                    throw new ClassNotFoundException("Window");
                }));
        assertFalse(pointer.available());
        assertEquals(0, pointer.holdAt(SCREEN, 1, 1, false));
        assertEquals("NoSuchFieldException: x; ClassNotFoundException: Window", pointer.takeFailureName());
    }

    @Test
    @DisplayName("a screen about to open lets the pointer go before the game can take the mouse; the same screen keeps it")
    void screenOpening() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long id = pointer.holdAt(SCREEN, 40, 60, true);
        pointer.screenOpening(SCREEN);
        assertTrue(pointer.holds(id), "the screen it is on, opened again");
        pointer.screenOpening(null);
        assertFalse(pointer.holds(id));
        assertArrayEquals(new float[] {500, 300}, mouse.read(), "the person's position, before any grab saves it");
        assertEquals(Boolean.TRUE, pointer.release(id));
    }

    @Test
    @DisplayName("a release of whatever holds the pointer is what that hold's owner reads afterwards")
    void releaseThenOwner() {
        FakeMouse mouse = new FakeMouse(500, 300);
        Pointer pointer = pointerOn(mouse);
        long hover = pointer.holdAt(SCREEN, 40, 60, false);
        assertEquals(Boolean.TRUE, pointer.release(), "pointer release names the hover's hold it ended");
        assertEquals(Boolean.TRUE, pointer.release(hover), "and the hover then reads it was put back");
        assertNull(pointer.release(), "nothing held any more");
    }

    /**
     * A stand-in for Cleanroom's window: {@code scale} pixels per window unit each way, 600 pixels
     * high, with the same private fields and pixel methods by name.
     */
    public static final class FakeWindow {
        private float mouseX = 7.0F;
        private float mouseY = 9.0F;
        private final float scale;

        FakeWindow(float scale) {
            this.scale = scale;
        }

        float pixelX(float units) {
            return units * scale;
        }

        float pixelY(float units) {
            return units * scale;
        }

        public int pixelHeight() {
            return 600;
        }
    }

    @Test
    @DisplayName("Cleanroom's window units: half a pixel in, the y axis flipped, and the bridge reads back the pixel asked for")
    void cleanroomValues() throws ReflectiveOperationException {
        FakeWindow window = new FakeWindow(2.0F);
        Pointer.Cleanroom backend = Pointer.Cleanroom.forWindow(window);
        float[] values = backend.valuesFor(10, 20);
        assertEquals(5.25F, values[0], 0.0001F, "(10 + 0.5) / 2");
        assertEquals(289.75F, values[1], 0.0001F, "(600 - 1 - 20 + 0.5) / 2");
        // Cleanroom's bridge: getX is pixelX(mouseX) rounded down, getY is pixelHeight - 1 - pixelY(mouseY) rounded down.
        assertEquals(10, (int) window.pixelX(values[0]));
        assertEquals(20, window.pixelHeight() - 1 - (int) window.pixelY(values[1]));
        for (int x = 0; x < 40; x++) {
            assertEquals(x, (int) window.pixelX(backend.valuesFor(x, 0)[0]), "x " + x);
            assertEquals(x, window.pixelHeight() - 1 - (int) window.pixelY(backend.valuesFor(0, x)[1]), "y " + x);
        }
        // A scale that does not divide evenly in binary: without the half pixel, some points round
        // down to the pixel before (at 1.2, pixel 15 among others). 1.25 would not show it, being exact.
        FakeWindow uneven = new FakeWindow(1.2F);
        Pointer.Cleanroom unevenBackend = Pointer.Cleanroom.forWindow(uneven);
        for (int p = 0; p < 600; p++) {
            assertEquals(p, (int) uneven.pixelX(unevenBackend.valuesFor(p, 0)[0]), "x " + p + " at 1.2");
            assertEquals(p, uneven.pixelHeight() - 1 - (int) uneven.pixelY(unevenBackend.valuesFor(0, p)[1]),
                    "y " + p + " at 1.2");
        }
        assertArrayEquals(new float[] {7.0F, 9.0F}, backend.read());
        backend.write(values[0], values[1]);
        assertArrayEquals(values, backend.read(), "written into the window's own fields");
    }

    @Test
    @DisplayName("a hover and the pointer move only the pointer, so they end no running hold")
    void endingNothing() {
        assertEquals(HoldRelease.Ending.NONE, HoldRelease.ending("hover", "", false, true));
        assertEquals(HoldRelease.Ending.NONE, HoldRelease.ending("pointer", "park", false, true));
        assertEquals(HoldRelease.Ending.ALL_NEXT_ACTION, HoldRelease.ending("click", "", false, true));
    }
}
