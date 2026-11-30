package com.mahghuuuls.agenttesttoolkit.client.screen;

/**
 * Which way a click on the open screen goes, from plain values. Pure, so the choice and each
 * fallback are tested without a game.
 *
 * <p>The queue is the default: the click is a real button event in the mouse queue with the
 * game's pointer held at the point, so mods that act on Forge's screen mouse events receive it as
 * from a person. The direct route calls the screen's own click handling only, as before the
 * queue existed, and is taken when asked or, with the reason recorded, when the queue cannot be
 * used.
 */
public final class ClickRoute {

    public static final String QUEUE = "queue";
    public static final String DIRECT = "direct";

    /** The game's pointer cannot be written, so the queued event would carry the real cursor's position. */
    public static final String FALLBACK_NO_POINTER = "noPointer";
    /** The mouse library's queue was not found, or failed in use. */
    public static final String FALLBACK_NO_MOUSE_QUEUE = "noMouseQueue";
    /** A number key over a slot needs the keyboard queue, which was not found or failed in use. */
    public static final String FALLBACK_NO_KEY_QUEUE = "noKeyQueue";
    /** {@code client focus lost} took the game's focus: the game reads no queued input until it has it back. */
    public static final String FALLBACK_FOCUS_LOST = "focusLost";

    /** The route taken, and why it is the direct one when the queue was meant; null fallback when not. */
    public static final class Choice {
        public final String route;
        public final String fallback;

        Choice(String route, String fallback) {
            this.route = route;
            this.fallback = fallback;
        }
    }

    private ClickRoute() {
    }

    /**
     * @param asked      the step's {@code route=}: {@link #QUEUE}, {@link #DIRECT}, or empty for the default
     * @param hotbarKey  a number key over a slot, which goes through the keyboard queue
     * @param pointer    the game's pointer can be written
     * @param mouseQueue the mouse queue works in this game
     * @param keyQueue   the keyboard queue works in this game
     * @param focusLost  {@code client focus lost} took the game's focus and it has not come back
     */
    public static Choice choose(String asked, boolean hotbarKey, boolean pointer, boolean mouseQueue, boolean keyQueue,
                                boolean focusLost) {
        if (DIRECT.equals(asked)) {
            return new Choice(DIRECT, null);
        }
        if (focusLost) {
            return new Choice(DIRECT, FALLBACK_FOCUS_LOST);
        }
        if (!pointer) {
            return new Choice(DIRECT, FALLBACK_NO_POINTER);
        }
        if (hotbarKey ? !keyQueue : !mouseQueue) {
            return new Choice(DIRECT, hotbarKey ? FALLBACK_NO_KEY_QUEUE : FALLBACK_NO_MOUSE_QUEUE);
        }
        return new Choice(QUEUE, null);
    }

    /** The queue was chosen, but the pointer could not be written when the click began: nothing was pressed. */
    public static Choice pointerFailed() {
        return new Choice(DIRECT, FALLBACK_NO_POINTER);
    }
}
