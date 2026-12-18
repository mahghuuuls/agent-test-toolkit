package com.mahghuuuls.agenttesttoolkit.client;

import org.lwjgl.input.Keyboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.function.IntPredicate;

/**
 * The keyboard library's queue of key events, the one the game reads each tick.
 *
 * <p>A key event put here before the game reads it is handled as a real key: the game sets and
 * counts the key's bindings itself, and Forge's {@code KeyInputEvent} is posted by the game with
 * this event as the current keyboard event, so a mod that reads the key in that event sees this
 * key and its state. Building and posting that event ourselves would not do: its listeners read
 * the keyboard's current event, which would still be the last real one. Two libraries keep the
 * queue in different places: LWJGL 2 in {@code Keyboard}'s private read buffer, and Cleanroom in
 * the input queues of its main window. Neither is compiled against; both are found by name once
 * (see {@link QueueChoice}). A key's event carries no typed character (0): the world's keys are
 * queued only while no screen is open, and only a screen reads a character. Typed text goes in as
 * key events carrying their character ({@link #addTyped}). Its time is {@code System.nanoTime()}, not the
 * clock of the library's own events (LWJGL 2 stamps them with the time the operating system
 * gave, Cleanroom with SDL's): the game reads no key event's time, and a mod that compares it
 * with a real event's time sees an unrelated number.
 *
 * <p>Client thread only, at a client tick start, before the game reads the queue in that tick.
 */
interface KeyQueue {

    /**
     * Whether the library can carry an event of this key: one it has a code for. A binding on a
     * key the game knows only by its character (a code above 255) has none.
     */
    boolean reaches(int keyCode);

    /** Puts one event of a key, by the game's key code, at the end of the queue; only a key it {@link #reaches}. */
    void add(int keyCode, boolean down);

    /**
     * Puts one event of typing at the end of the queue: a key going down or up with a character,
     * as a person's typing reaches the game, the key-down carrying the character it typed and the
     * key-up none. The open screen hands a key-down to {@code keyTyped} with its key and character.
     * Key 0 is no key: an event of a character no key gives, which the screen also types
     * ({@code GuiScreen} hands a key-0 event with a printable character to {@code keyTyped}).
     *
     * @param keyCode 0, or a key it {@link #reaches}
     */
    void addTyped(int keyCode, char character, boolean down);

    /** The backend of this launch, found once the keyboard exists. */
    // Lambdas, not method references: the keyboard classes are loaded only when asked.
    QueueChoice<KeyQueue> CHOICE = new QueueChoice<KeyQueue>(() -> Keyboard.isCreated(), () -> Lwjgl2.find(),
            () -> Cleanroom.find());

    /**
     * LWJGL 2: the private {@code Keyboard.readBuffer}, which {@code Keyboard.next()} reads from
     * its position to its limit, 18 bytes an event: the key code (an int, of which the library
     * keeps the low byte), the state (a byte, not 0 for down), the character (an int), the time
     * in nanoseconds (a long), and whether it is a repeat (a byte, 1 for a repeat, which the
     * game skips unless repeats are on). An event is written after the limit and the limit moved
     * past it, as for the mouse.
     */
    final class Lwjgl2 implements KeyQueue {
        static final int EVENT_SIZE = 18;
        /** The field, not the buffer: the library makes a new buffer when it makes the keyboard again. */
        private final Field readBuffer;

        /** For tests, which need no buffer, and for the field found by name. */
        Lwjgl2(Field readBuffer) {
            this.readBuffer = readBuffer;
        }

        static Lwjgl2 find() throws ReflectiveOperationException {
            // Read from the running library, not from the constant this class was compiled with.
            Field size = Keyboard.class.getDeclaredField("EVENT_SIZE");
            if (size.getInt(null) != EVENT_SIZE) {
                throw new NoSuchFieldException("EVENT_SIZE");
            }
            Field field = Keyboard.class.getDeclaredField("readBuffer");
            field.setAccessible(true);
            if (!(field.get(null) instanceof ByteBuffer)) {
                throw new NoSuchFieldException("readBuffer");
            }
            return new Lwjgl2(field);
        }

        /** The library keeps only the low byte of a key code. */
        @Override
        public boolean reaches(int keyCode) {
            return keyCode > 0 && keyCode < 256;
        }

        @Override
        public void add(int keyCode, boolean down) {
            append(QueueChoice.readBuffer(readBuffer), keyCode, down, 0, ToolkitEvents.stamp());
        }

        @Override
        public void addTyped(int keyCode, char character, boolean down) {
            append(QueueChoice.readBuffer(readBuffer), keyCode, down, character, ToolkitEvents.stamp());
        }

        /** Writes one event, never a repeat, after the unread ones; kept apart so its layout is tested. */
        static void append(ByteBuffer buffer, int keyCode, boolean down, int character, long nanos) {
            int at = QueueChoice.reserve(buffer, EVENT_SIZE);
            buffer.putInt(at, keyCode);
            buffer.put(at + 4, (byte) (down ? 1 : 0));
            buffer.putInt(at + 5, character);
            buffer.putLong(at + 9, nanos);
            buffer.put(at + 17, (byte) 0);
        }
    }

    /**
     * A key this queue put down was let go without a key-up event, as when a screen opened first:
     * the events after it no longer carry it as a held modifier.
     */
    default void forget(int keyCode) {
    }

    /**
     * Cleanroom: the package-private {@code key} of the main window's {@code legacy} input queues
     * ({@code com.cleanroommc.client.sdl.LegacyInputQueues}): the SDL scan code, SDL's key symbol,
     * down, repeat, the character and the time, as the window's own key handler gives them. From
     * Cleanroom 0.7.16 it also takes SDL's modifier state as a last {@code short}, which
     * {@code Keyboard.getModifiers()} returns during the event (see {@link #modifiers}); 0.7.14 has
     * the six-argument form. See {@link #keyMethod}. The keyboard bridge turns the scan code back into the
     * game's key code ({@code Scancodes.toLwjgl}) and reads nothing of the key symbol, so it is 0,
     * as in the window's own release of every key when it loses focus.
     *
     * <p>A person's typing reaches these queues in two parts: while text input is on, the window's
     * key handler puts the key-down with no character, and SDL's text event then writes the typed
     * character into that waiting key-down ({@code text(String, long)}), or, with no key-down
     * waiting, puts an event of scan code 0 with the character. So a typed key-down is put here at
     * once with its character, which is the event that typing becomes, and a character no key
     * gives with scan code 0. {@code text} itself is not called: it would write the character into
     * a person's own key-down still waiting for one.
     */
    final class Cleanroom implements KeyQueue {
        private final Object queues;
        private final Method key;
        private final Method toSdl;
        private final boolean withModifiers;
        /** Whether the game reads a key as down, by its own key code. */
        private final IntPredicate keyDown;
        /** The SDL bits of the modifier keys this queue put down, until their key-up or {@link #forget}. */
        private int queuedDown;

        /** SDL's bit of each modifier key ({@code SDL_Keymod}), by the game's key code. */
        private static final int[][] MODIFIER_BITS = {
                {Keyboard.KEY_LSHIFT, 0x0001}, {Keyboard.KEY_RSHIFT, 0x0002},
                {Keyboard.KEY_LCONTROL, 0x0040}, {Keyboard.KEY_RCONTROL, 0x0080},
                {Keyboard.KEY_LMENU, 0x0100}, {Keyboard.KEY_RMENU, 0x0200},
                {Keyboard.KEY_LMETA, 0x0400}, {Keyboard.KEY_RMETA, 0x0800}};

        /** For {@link #find}, and for tests with stand-ins of the queues, the scan code table and the key state. */
        Cleanroom(Object queues, Method key, Method toSdl, IntPredicate keyDown) {
            this.queues = queues;
            this.keyDown = keyDown;
            this.key = key;
            this.toSdl = toSdl;
            this.withModifiers = key.getParameterTypes().length == 7;
        }

        static Cleanroom find() throws ReflectiveOperationException {
            Object window = RawKeys.CleanroomWindow.main();
            Field legacy = window.getClass().getDeclaredField("legacy");
            legacy.setAccessible(true);
            Object queues = legacy.get(window);
            Method key = keyMethod(queues.getClass());
            key.setAccessible(true);
            Class<?> scancodes = Class.forName("com.cleanroommc.lwjgly.rt.Scancodes", false,
                    KeyQueue.class.getClassLoader());
            return new Cleanroom(queues, key, scancodes.getMethod("toSdl", int.class), Keyboard::isKeyDown);
        }

        /**
         * The modifier state SDL would give with this event: the modifier keys the game reads as
         * down, where the toolkit's held keys are written, and those an earlier event of this queue
         * put down; the event's own key counts as it is after the event. The toolkit holds Ctrl
         * together with the Command key, which the game reads for Ctrl on macOS; a person's Ctrl
         * never sets the Command bit, so that bit is left out while Ctrl is down.
         */
        private short modifiers(int eventKey, boolean down) {
            int bits = queuedDown;
            for (int[] modifier : MODIFIER_BITS) {
                boolean withCtrl = modifier[0] == Keyboard.KEY_LMETA && keyDown.test(Keyboard.KEY_LCONTROL);
                if (keyDown.test(modifier[0]) && !withCtrl) {
                    bits |= modifier[1];
                }
            }
            for (int[] modifier : MODIFIER_BITS) {
                if (modifier[0] == eventKey) {
                    bits = down ? bits | modifier[1] : bits & ~modifier[1];
                    if (down) {
                        queuedDown |= modifier[1];
                    }
                }
            }
            if (!down) {
                forget(eventKey);
            }
            return (short) bits;
        }

        @Override
        public void forget(int keyCode) {
            for (int[] modifier : MODIFIER_BITS) {
                if (modifier[0] == keyCode) {
                    queuedDown &= ~modifier[1];
                }
            }
        }

        /**
         * The queues' {@code key} method. From Cleanroom 0.7.16 it takes the key's SDL modifier
         * state as a last {@code short}; 0.7.14 has no such argument. The newer form is looked up
         * first, so both work.
         */
        static Method keyMethod(Class<?> queues) throws NoSuchMethodException {
            try {
                return queues.getDeclaredMethod("key", int.class, int.class, boolean.class, boolean.class,
                        char.class, long.class, short.class);
            } catch (NoSuchMethodException older) {
                return queues.getDeclaredMethod("key", int.class, int.class, boolean.class, boolean.class,
                        char.class, long.class);
            }
        }

        /** A key without a scan code in the bridge would reach the game as key 0. */
        @Override
        public boolean reaches(int keyCode) {
            return keyCode > 0 && scancode(keyCode) > 0;
        }

        @Override
        public void add(int keyCode, boolean down) {
            invoke(keyCode, scancode(keyCode), down, (char) 0);
        }

        @Override
        public void addTyped(int keyCode, char character, boolean down) {
            invoke(keyCode, keyCode == 0 ? 0 : scancode(keyCode), down, character);
        }

        private void invoke(int keyCode, int scancode, boolean down, char character) {
            try {
                if (withModifiers) {
                    key.invoke(queues, scancode, 0, down, false, character, ToolkitEvents.stamp(),
                            modifiers(keyCode, down));
                } else {
                    key.invoke(queues, scancode, 0, down, false, character, ToolkitEvents.stamp());
                }
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }

        private int scancode(int keyCode) {
            try {
                return ((Integer) toSdl.invoke(null, keyCode)).intValue();
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure.getClass().getSimpleName(), failure);
            }
        }
    }
}
