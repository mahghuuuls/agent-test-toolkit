package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The game's pointer: the mouse position the game and other mods read, held at a point of the
 * open screen while a step needs it there, and given back after.
 *
 * <p>The game draws a screen at {@code Mouse.getX/getY} and mods read the same values themselves,
 * so the library's own values are written; the draw event's mouse values are final and cannot be
 * moved. {@code Mouse.setCursorPosition} is never called: it moves the person's real cursor. Two
 * libraries keep the values in different places. LWJGL 2 keeps them in {@code Mouse}'s private
 * static {@code x} and {@code y}, which every frame's poll overwrites with the real position, so
 * they are written again at every render tick start and client tick start while held, and the
 * real position is whatever the poll last put there. Cleanroom keeps them in its main window's
 * private {@code mouseX} and {@code mouseY}, in window units, which only a real motion changes,
 * so the real values are saved when a hold starts and put back when it ends. Neither is compiled
 * against; both are found by name once (see {@link QueueChoice}), and a backend that fails in use
 * makes the pointer steps refused for the rest of the launch.
 *
 * <p>States: free, held until its owner lets it go, and parked until released, another pointer
 * step, or the screen closes. The pointer also lets go by itself when the open screen is no
 * longer the one it was placed on, which includes leaving the world. Client thread only.
 */
public final class Pointer {

    /** The library's pointer values, in the library's own units. */
    interface Backend {
        float[] read();

        void write(float x, float y);

        /** The values that make the library report these pixels, x from the left and y from the bottom. */
        float[] valuesFor(int pixelX, int pixelY);
    }

    /** Where the pointer is. */
    public enum State { FREE, HELD, PARKED }

    /** The backend of this launch, found once the mouse exists. */
    // Lambdas, not method references: the mouse classes are loaded only when asked.
    static final QueueChoice<Backend> CHOICE = new QueueChoice<Backend>(() -> Mouse.isCreated(), () -> Lwjgl2.find(),
            () -> Cleanroom.find());

    private final QueueChoice<Backend> choice;
    private State state = State.FREE;
    /** The screen the pointer was placed on; it lets go when another is open. */
    private Object screen;
    private float[] target;
    private float[] lastWritten;
    /** The person's real position, as the library last gave it while the pointer was not ours. */
    private float[] real;
    private long holdId;
    private long nextId = 1;
    /** Frames drawn since the pointer was placed at its current point. */
    private int frames;
    /**
     * How the last hold that was let go ended, for its owner, who may read it after the pointer or
     * another step let it go: its id and whether the person's position was put back.
     */
    private long endedId;
    private boolean endedRestored;

    public Pointer() {
        this(CHOICE);
    }

    /** For tests: a backend chosen by the test. */
    Pointer(QueueChoice<Backend> choice) {
        this.choice = choice;
    }

    /** Whether the pointer can be written in this game. */
    public boolean available() {
        return choice.get() != null;
    }

    /** The exception's name for the first refusal after the backend failed or was not found; null after. */
    public String takeFailureName() {
        return choice.state().takeFailureName();
    }

    /**
     * Holds the pointer at a point of the open screen, in its GUI units, turned into the
     * library's pixels with that screen's own size. Replaces any hold or park; the real position
     * saved by an earlier hold is kept.
     *
     * @return the hold's id, for {@link #release(long)}; 0 when the pointer could not be written
     */
    public long hold(Minecraft mc, GuiScreen screen, int guiX, int guiY, boolean park) {
        return holdAt(screen, PointerPixels.pixelX(guiX, screen.width, mc.displayWidth),
                PointerPixels.pixelY(guiY, screen.height, mc.displayHeight), park);
    }

    /** {@link #hold} in the library's pixels; for tests, with any object for the screen. */
    long holdAt(Object onScreen, int pixelX, int pixelY, boolean park) {
        Backend backend = choice.get();
        if (backend == null) {
            return 0;
        }
        try {
            if (state == State.FREE) {
                real = backend.read();
                lastWritten = null;
            }
            target = backend.valuesFor(pixelX, pixelY);
            screen = onScreen;
            state = park ? State.PARKED : State.HELD;
            holdId = nextId++;
            frames = 0;
            reassert(backend);
            return holdId;
        } catch (RuntimeException failure) {
            choice.failed(failure);
            state = State.FREE;
            return 0;
        }
    }

    /**
     * Lets go of that hold and puts the person's position back. When that hold was already let go
     * (the screen changed, or {@link #release()} ended it), how that went. Null when another
     * hold took the pointer over from it.
     *
     * @return whether the library's values were put back
     */
    public Boolean release(long id) {
        if (id != 0 && id == holdId && state != State.FREE) {
            return restore();
        }
        if (id != 0 && id == endedId) {
            return endedRestored;
        }
        return null;
    }

    /** Lets go of whatever holds the pointer; null when it was free. */
    public Boolean release() {
        return state == State.FREE ? null : restore();
    }

    public State state() {
        return state;
    }

    /** Whether that hold still has the pointer. */
    public boolean holds(long id) {
        return id != 0 && id == holdId && state != State.FREE;
    }

    /** Frames drawn with the pointer at its current point, so a step can wait for the screen to have seen it. */
    public int frames() {
        return frames;
    }

    /** A client tick starts, before the game reads its input: the pointer written again, or let go. */
    public void tickStart(Minecraft mc) {
        follow(mc.currentScreen, false);
    }

    /** A frame starts, before the screen is drawn at the pointer: written again, or let go. */
    public void renderStart(Minecraft mc) {
        follow(mc.currentScreen, true);
    }

    /** The core of both: let go when the screen is another, otherwise write the point again. */
    void follow(Object currentScreen, boolean frame) {
        if (state == State.FREE) {
            return;
        }
        if (currentScreen != screen) {
            restore();
            return;
        }
        Backend backend = choice.get();
        if (backend == null) {
            state = State.FREE;
            return;
        }
        try {
            reassert(backend);
            if (frame) {
                frames++;
            }
        } catch (RuntimeException failure) {
            choice.failed(failure);
            state = State.FREE;
        }
    }

    /**
     * Writes the point. Values that are not the ones last written came from the library itself,
     * the person's real position: they are kept, so the release puts back the latest of them.
     */
    private void reassert(Backend backend) {
        float[] now = backend.read();
        if (lastWritten == null || now[0] != lastWritten[0] || now[1] != lastWritten[1]) {
            real = now;
        }
        backend.write(target[0], target[1]);
        lastWritten = target;
    }

    /**
     * A screen is about to open, as Forge's screen opening event says: a pointer placed on another
     * screen lets go now, before the game takes the mouse for play. LWJGL 2 saves the pointer's
     * values when the game takes the mouse and moves the real cursor there when it gives it back,
     * so the values must be the person's own by then.
     */
    public void screenOpening(Object opening) {
        if (state != State.FREE && opening != screen) {
            restore();
        }
    }

    /**
     * Puts back the real position; false when the write failed, which ends the backend for the
     * launch. Remembers how the hold ended, so its owner reads it with {@link #release(long)}
     * after another step or the pointer itself let it go.
     */
    private boolean restore() {
        long ended = holdId;
        state = State.FREE;
        screen = null;
        boolean restored = false;
        Backend backend = choice.get();
        if (backend != null && real != null) {
            try {
                backend.write(real[0], real[1]);
                restored = true;
            } catch (RuntimeException failure) {
                choice.failed(failure);
            }
        }
        endedId = ended;
        endedRestored = restored;
        return restored;
    }

    /** LWJGL 2: the private static {@code Mouse.x} and {@code Mouse.y}, in pixels with y from the bottom. */
    static final class Lwjgl2 implements Backend {
        private final Field x;
        private final Field y;

        private Lwjgl2(Field x, Field y) {
            this.x = x;
            this.y = y;
        }

        static Lwjgl2 find() throws ReflectiveOperationException {
            Field x = Mouse.class.getDeclaredField("x");
            Field y = Mouse.class.getDeclaredField("y");
            if (x.getType() != int.class || y.getType() != int.class) {
                throw new NoSuchFieldException("x");
            }
            x.setAccessible(true);
            y.setAccessible(true);
            x.getInt(null);
            return new Lwjgl2(x, y);
        }

        @Override
        public float[] read() {
            try {
                return new float[] {x.getInt(null), y.getInt(null)};
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }

        @Override
        public void write(float valueX, float valueY) {
            try {
                x.setInt(null, (int) valueX);
                y.setInt(null, (int) valueY);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }

        @Override
        public float[] valuesFor(int pixelX, int pixelY) {
            return new float[] {pixelX, pixelY};
        }
    }

    /**
     * Cleanroom: the private {@code mouseX} and {@code mouseY} of the main
     * {@code com.cleanroommc.client.sdl.Window}, in window units from the top left. Its bridge
     * reports the pixels {@code pixelX(mouseX)} and {@code pixelHeight - 1 - pixelY(mouseY)}, so
     * a point is turned into window units through the window's own pixel scale, half a pixel in
     * so the library's rounding down lands on the pixel asked for.
     */
    static final class Cleanroom implements Backend {
        private final Object window;
        private final Field mouseX;
        private final Field mouseY;
        private final Method pixelX;
        private final Method pixelY;
        private final Method pixelHeight;

        private Cleanroom(Object window, Field mouseX, Field mouseY, Method pixelX, Method pixelY, Method pixelHeight) {
            this.window = window;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
            this.pixelX = pixelX;
            this.pixelY = pixelY;
            this.pixelHeight = pixelHeight;
        }

        static Cleanroom find() throws ReflectiveOperationException {
            return forWindow(RawKeys.CleanroomWindow.main());
        }

        /** The backend over one window object, found by the names Cleanroom's window has; kept apart for tests. */
        static Cleanroom forWindow(Object window) throws ReflectiveOperationException {
            Class<?> type = window.getClass();
            Field mouseX = type.getDeclaredField("mouseX");
            Field mouseY = type.getDeclaredField("mouseY");
            if (mouseX.getType() != float.class || mouseY.getType() != float.class) {
                throw new NoSuchFieldException("mouseX");
            }
            mouseX.setAccessible(true);
            mouseY.setAccessible(true);
            Method pixelX = type.getDeclaredMethod("pixelX", float.class);
            pixelX.setAccessible(true);
            Method pixelY = type.getDeclaredMethod("pixelY", float.class);
            pixelY.setAccessible(true);
            Method pixelHeight = type.getMethod("pixelHeight");
            pixelHeight.setAccessible(true);
            return new Cleanroom(window, mouseX, mouseY, pixelX, pixelY, pixelHeight);
        }

        @Override
        public float[] read() {
            try {
                return new float[] {mouseX.getFloat(window), mouseY.getFloat(window)};
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }

        @Override
        public void write(float x, float y) {
            try {
                mouseX.setFloat(window, x);
                mouseY.setFloat(window, y);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }

        @Override
        public float[] valuesFor(int x, int y) {
            try {
                float perUnitX = ((Float) pixelX.invoke(window, 1.0F)).floatValue();
                float perUnitY = ((Float) pixelY.invoke(window, 1.0F)).floatValue();
                int height = ((Integer) pixelHeight.invoke(window)).intValue();
                if (perUnitX <= 0.0F || perUnitY <= 0.0F) {
                    throw new IllegalStateException("noWindowSize");
                }
                return new float[] {(x + 0.5F) / perUnitX, (height - 1 - y + 0.5F) / perUnitY};
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }
    }
}
