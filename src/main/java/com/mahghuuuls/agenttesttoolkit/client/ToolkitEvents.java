package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.gameevent.InputEvent;

/**
 * Which key and mouse events are the toolkit's own, for an input recording and for a game that
 * leaves the mouse alone, which both must tell them from a person's. An event put into an input
 * queue is known by its time stamp, which only {@link #stamp()} gives out; a press made on a binding reaches no queue, so it is told to the
 * listener as it is made. Client thread only.
 */
public final class ToolkitEvents {

    /** Told of a press or release the toolkit makes without an input event. */
    public interface Direct {
        /** @param keyCode the binding's key, or its mouse button as the game writes it, 100 below zero */
        void pressed(int keyCode, boolean down);

        /** The same for a binding without a key, by its registered name. */
        void pressedWithoutKey(String binding, boolean down);
    }

    /** More than the queues hold between two reads of the game. */
    private static final int KEPT = 512;
    private static final long[] STAMPS = new long[KEPT];
    private static int given;
    private static long last = System.nanoTime();
    private static Direct direct;
    private static boolean sending;

    private ToolkitEvents() {
    }

    /** The time for a new event of the toolkit: {@code System.nanoTime()}, and later than every one before. */
    static long stamp() {
        long now = System.nanoTime();
        // Compared by difference, as this clock asks: it may start anywhere and wrap.
        last = now - last > 0 ? now : last + 1;
        STAMPS[given % KEPT] = last;
        given++;
        return last;
    }

    /** Whether an event with this time stamp is the toolkit's. */
    public static boolean isOwn(long stamp) {
        for (int i = 0; i < Math.min(given, KEPT); i++) {
            if (STAMPS[i] == stamp) {
                return true;
            }
        }
        return false;
    }

    /** The one listener of direct presses; null for none. */
    public static void listen(Direct listener) {
        direct = listener;
    }

    /** Whether a key event of Forge's is being sent by the toolkit itself, so no key of the keyboard is behind it. */
    public static boolean isSending() {
        return sending;
    }

    /**
     * A binding without a key pressed or let go: told to the listener by its name, then Forge's key
     * event, which the game sends for a key, so a mod that reads its binding in that event acts. The
     * keyboard has no event of its own behind it: a listener that reads the keyboard sees the last
     * real key again.
     *
     * @param sendEvent whether the game would send its event now
     */
    static void pressedWithoutKey(String binding, boolean down, boolean sendEvent) {
        if (direct != null) {
            direct.pressedWithoutKey(binding, down);
        }
        if (!sendEvent) {
            return;
        }
        sending = true;
        try {
            MinecraftForge.EVENT_BUS.post(new InputEvent.KeyInputEvent());
        } finally {
            sending = false;
        }
    }

    static void pressed(int keyCode, boolean down) {
        if (direct != null) {
            direct.pressed(keyCode, down);
        }
    }
}
