package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.client.screen.ClickRoute;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenClicker;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One click on the open screen as a person's: the game's pointer held at the point, then a real
 * button press in the mouse queue at a client tick start and its release at the next, so the
 * screen reads both in its own input handling and Forge's screen mouse events fire with them. A
 * number key over a slot goes the same way through the keyboard queue, the pointer making the
 * slot the hovered one. Shift, or a button or point click's modifier keys, are read as held from the
 * press to the release.
 *
 * <p>Its own entry into the queues, apart from the world's clicks and keys: those are refused
 * while a screen is open, and this one acts only on a screen. Kept in the client package
 * because the queues and the keyboard's state are reached only here (the libraries' private
 * fields stay in their backends). The press waits for one frame drawn with the pointer at the
 * point, so a screen that finds what is under the mouse while drawing has found it; the record
 * is written at the end of the tick that read the release, and the pointer is let go one tick
 * after.
 *
 * <p>Until the press is in, nothing is pressed, so a pointer that could not be held or a queue
 * that fails takes the click to the direct route, with the reason. Once the press is in, its
 * release always follows: through the queue, or, when the queue fails then, through the screen's
 * own release handler, and the click is {@code failed} with why.
 *
 * <p>What it needs of the running game is behind {@link Game}, so its stages are tested without
 * one. Client thread only.
 */
final class QueuedScreenClick {

    /** How the click went, for its owner, who adds what the screen shows after it. */
    interface Done {
        /** The click ended, with its record's result. */
        void finished(String result, String reason, Map<String, String> fields);

        /**
         * Nothing was pressed and the queue cannot take the click: the owner clicks the direct way,
         * with {@code fallback} as the reason and {@code detail}, the failure's name, when there is one.
         */
        void notPressed(String fallback, String detail);
    }

    /** What the click needs of the running game: the open screen, the tick, its queue, the screen's release. */
    interface Game {
        Object currentScreen();

        /** The client world's tick into the record, under that name; nothing without a world. */
        void putTick(Map<String, String> fields, String name);

        /** One event into the click's queue; false when that queue cannot be used. */
        boolean add(boolean down);

        /** The queue's failure, named once after it failed; null otherwise. */
        String queueFailure();

        /**
         * The release through the open screen's own handler, for a press whose release the queue
         * could not take; what went wrong with it, for the record's detail, or null.
         */
        String releaseDirectly();
    }

    /** At most this many ticks waiting for a frame drawn with the pointer at the point. */
    static final int MAX_FRAME_WAIT_TICKS = 5;
    /** The press went in, and its release could not follow through the queue. */
    static final String REASON_RELEASE_NOT_QUEUED = "releaseNotQueued";

    private enum Stage { WAIT_FRAME, RELEASE_DUE, READ, LET_GO, OVER }

    private final Pointer pointer;
    private final Object screen;
    private final long holdId;
    private final boolean numberKey;
    /**
     * A slot click's Shift, held from the press to the release; null for a click without it.
     * Deliberately kept apart from {@link #keys}: it is the slot click's released behaviour, put
     * back as it was at the end and kept through a screen change, and folding it into the
     * newer keys' rules (up at the end, let go when another screen opens) would change it.
     */
    private final HeldModifiers shift;
    /**
     * The modifier keys of a button or point click, held from the press to the release or until
     * another screen opens, and read in the press's tick; null for none.
     */
    private final ClickKeys keys;
    private final Map<String, String> fields;
    private final Done done;
    private final Game game;
    private Stage stage = Stage.WAIT_FRAME;
    private int waited;

    /** A click whose pointer is already held by {@code holdId}; for {@link #start} and tests. */
    QueuedScreenClick(Pointer pointer, Object screen, long holdId, boolean numberKey, boolean shift,
                      Map<String, String> fields, Done done, Game game) {
        this(pointer, screen, holdId, numberKey, shift, null, fields, done, game);
    }

    /** The same, with a button or point click's modifier keys; null for none. */
    QueuedScreenClick(Pointer pointer, Object screen, long holdId, boolean numberKey, boolean shift, ClickKeys keys,
                      Map<String, String> fields, Done done, Game game) {
        this.pointer = pointer;
        this.screen = screen;
        this.holdId = holdId;
        this.numberKey = numberKey;
        this.shift = shift ? HeldModifiers.of("shift") : null;
        this.keys = keys;
        this.fields = fields;
        this.done = done;
        this.game = game;
    }

    /**
     * Holds the pointer at the point and starts the click; null when the pointer could not be
     * written, and nothing was done, so the caller can still click directly.
     *
     * @param button  the mouse button; ignored when {@code keyCode} is set
     * @param keyCode the number key's code for a key over a slot; 0 for a mouse click
     * @param keys    a button or point click's modifier keys; null for none
     */
    static QueuedScreenClick start(Minecraft mc, Pointer pointer, GuiScreen screen, int x, int y, int button,
                                   int keyCode, boolean shift, ClickKeys keys, Map<String, String> fields,
                                   Done done) {
        long holdId = pointer.hold(mc, screen, x, y, false);
        if (holdId == 0) {
            return null;
        }
        return new QueuedScreenClick(pointer, screen, holdId, keyCode != 0, shift, keys, fields, done,
                new Live(mc, x, y, button, keyCode));
    }

    /** Whether its record is written, or it went to the direct route; it may still let the pointer go a tick later. */
    boolean isFinished() {
        return stage == Stage.LET_GO || stage == Stage.OVER;
    }

    boolean isOver() {
        return stage == Stage.OVER;
    }

    /** A client tick start, after the pointer is written again and before the game reads its input. */
    void tickStart() {
        if (stage == Stage.OVER) {
            return;
        }
        if (stage == Stage.LET_GO) {
            // Only this click's own hold: a step that took the pointer since keeps it.
            pointer.release(holdId);
            stage = Stage.OVER;
            return;
        }
        if (stage == Stage.READ) {
            return;
        }
        if (shift != null) {
            // The keyboard's state was refilled from the real keyboard since the last frame.
            shift.rewrite();
        }
        if (keys != null) {
            keys.rewrite();
        }
        if (stage == Stage.WAIT_FRAME) {
            press();
            return;
        }
        // The release, a tick after the press, as a person's quick click; also when the press
        // opened another screen, as a person's button comes up wherever the click led.
        game.putTick(fields, "releasedTick");
        if (game.add(false)) {
            stage = Stage.READ;
            return;
        }
        String failure = game.queueFailure();
        String release = game.releaseDirectly();
        end("failed", REASON_RELEASE_NOT_QUEUED, join(failure, release));
    }

    /** The press, once a frame was drawn with the pointer at the point; or the direct route, nothing pressed. */
    private void press() {
        if (game.currentScreen() != screen) {
            // Nothing was pressed yet, and the point belongs to a screen that is gone.
            end("failed", ScreenTargets.REASON_SCREEN_CHANGED, null);
            return;
        }
        if (!pointer.holds(holdId)) {
            notPressed(ClickRoute.FALLBACK_NO_POINTER, pointer.takeFailureName());
            return;
        }
        if (pointer.frames() < 1 && ++waited < MAX_FRAME_WAIT_TICKS) {
            return;
        }
        if (shift != null) {
            shift.hold();
        }
        if (keys != null) {
            // Down before the press goes in: the game reads the press in this tick's input handling.
            keys.press();
        }
        if (!game.add(true)) {
            notPressed(numberKey ? ClickRoute.FALLBACK_NO_KEY_QUEUE : ClickRoute.FALLBACK_NO_MOUSE_QUEUE,
                    game.queueFailure());
            return;
        }
        game.putTick(fields, "pressedTick");
        stage = Stage.RELEASE_DUE;
    }

    /** A frame starts: the held keys written again, since LWJGL 2 refills the keyboard's state each frame. */
    void renderStart() {
        if (shift != null) {
            shift.rewrite();
        }
        if (keys != null) {
            keys.rewrite();
        }
    }

    /**
     * A client tick end: in the press's tick, the screen has handled the press, so what the game
     * reads of the click's keys is taken; in the release's tick, the click is over and its record due.
     */
    void tickEnd() {
        if (stage == Stage.RELEASE_DUE && keys != null) {
            keys.pressHandled();
        }
        if (stage == Stage.READ) {
            end("done", null, null);
        }
    }

    /**
     * A screen is about to open: the click's keys go up unless it is the click's own screen, so
     * a screen its press opened does not find them down. The pointer and the release go on as before.
     */
    void screenOpening(Object opening) {
        if (keys != null && stage != Stage.OVER) {
            keys.screenOpening(opening);
        }
    }

    private void end(String result, String reason, String detail) {
        letGoKeys();
        stage = Stage.LET_GO;
        Map<String, String> out = new LinkedHashMap<String, String>(fields);
        if (keys != null) {
            keys.putSeen(out);
        }
        if (detail != null) {
            out.put("detail", detail);
        }
        done.finished(result, reason, out);
    }

    private void notPressed(String fallback, String detail) {
        letGoKeys();
        // The pointer is let go a tick later, as after a click: the direct click needs no pointer.
        stage = Stage.LET_GO;
        done.notPressed(fallback, detail);
    }

    private static String join(String first, String second) {
        if (first == null) {
            return second;
        }
        return second == null ? first : first + "," + second;
    }

    /** Every key the click holds goes up: Shift as it was before, the click's keys up. */
    private void letGoKeys() {
        if (shift != null) {
            shift.release();
        }
        if (keys != null) {
            keys.release();
        }
    }

    /** The running game: its open screen and world tick, the mouse or keyboard queue, the screen's release. */
    private static final class Live implements Game {
        private final Minecraft mc;
        private final int x;
        private final int y;
        private final int button;
        private final int keyCode;

        Live(Minecraft mc, int x, int y, int button, int keyCode) {
            this.mc = mc;
            this.x = x;
            this.y = y;
            this.button = button;
            this.keyCode = keyCode;
        }

        @Override
        public Object currentScreen() {
            return mc.currentScreen;
        }

        @Override
        public void putTick(Map<String, String> fields, String name) {
            HeldInputs.putTick(fields, name, mc);
        }

        @Override
        public boolean add(final boolean down) {
            if (keyCode != 0) {
                return KeyQueue.CHOICE.add(queue -> queue.add(keyCode, down));
            }
            return MouseQueue.CHOICE.add(queue -> queue.add(button, down));
        }

        @Override
        public String queueFailure() {
            return (keyCode != 0 ? KeyQueue.CHOICE.state() : MouseQueue.CHOICE.state()).takeFailureName();
        }

        /**
         * The fallback for a release the mouse queue could not take: the open screen's own
         * {@code mouseReleased} at the click's point, and the screen's pressed button cleared, as
         * the game does when it reads a release, so later mouse motion is not taken as a drag of
         * a button that is up. A pressed button that cannot be cleared in this game is named in the
         * detail ({@code eventButtonKept}), and a handler that throws by its exception. A number
         * key needs no release: a screen acts on a key going down, and no binding is set while a
         * screen is open.
         */
        @Override
        public String releaseDirectly() {
            GuiScreen open = mc.currentScreen;
            if (keyCode != 0 || open == null) {
                return null;
            }
            try {
                return ScreenClicker.release(open, x, y, button) ? null : ScreenClicker.DETAIL_EVENT_BUTTON_KEPT;
            } catch (Exception failure) {
                return "release:" + failure.getClass().getSimpleName();
            }
        }
    }
}
