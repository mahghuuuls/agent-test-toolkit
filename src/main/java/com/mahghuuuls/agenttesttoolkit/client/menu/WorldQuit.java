package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.mahghuuuls.agenttesttoolkit.client.WorldLeave;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The client request channel's {@code quit} and {@code leave} while a world is open: the client
 * leaves the world as {@code client quit} does, then writes its one answer, then, for a quit,
 * closes the game; a leave stops there, at the title screen. A single-player
 * world is saved while its server stops in the leave, and a remote server is told the player is
 * quitting; only then is the answer written and moved into place, so an agent that reads
 * {@code done} knows the world was left, and the game is closed last, since nothing is written
 * after that.
 *
 * <p>The deadline covers the stages before the world is unloaded: the wait, the connection no
 * longer read, the packets already received handled. Past it the quit is given up, the answer says
 * so and the game stays open. The unload itself ({@code loadWorld(null)}) runs on the client thread
 * and returns only once the single-player server has stopped, so nothing ticks during it: a hang
 * inside the unload leaves no answer at all.
 *
 * <p>Pure: what it needs of the running game is behind {@link Game}. Client thread only.
 */
final class WorldQuit {

    /** How long the stages before the world is unloaded may take before the quit is given up. */
    static final long DEADLINE_MS = 60000L;
    /** The leave did not reach the world's unload within the deadline. */
    static final String REASON_LEAVE_TIMEOUT = "leaveTimeout";
    /** A world is still loaded, or no screen could be shown, so a leave did not reach the title screen. */
    static final String REASON_LEAVE_FAILED = "leaveFailed";

    /** What the quit needs of the running game. */
    interface Game {
        long nowMillis();

        /**
         * Starts the toolkit's leave of the world, which unloads it and then calls {@code left};
         * false when it cannot start.
         *
         * @param gameStaysOpen whether the game goes on at the title screen afterwards
         */
        boolean startLeave(boolean gameStaysOpen, WorldLeave.Left left);

        /** Gives up the leave before the unload: the connection is read again and the player stays. */
        void cancelLeave();

        /** Writes the record and the answer file, moved into place before this returns. */
        void answer(String outcome, String reason, Map<String, String> fields);

        /** The class of the open screen; null for none. */
        String screen();

        /** Closes the game; nothing is written after this. */
        void shutdown();
    }

    private enum State { LEAVING, DONE, FAILED }

    private final Game game;
    private final boolean closesGame;
    private final long startedAtMillis;
    private State state = State.LEAVING;

    private WorldQuit(boolean closesGame, Game game) {
        this.closesGame = closesGame;
        this.game = game;
        this.startedAtMillis = game.nowMillis();
    }

    /**
     * Starts the leave; null when the toolkit's leave cannot start now, and nothing was done.
     *
     * @param closesGame whether the game closes after the answer: a quit, not a leave
     */
    static WorldQuit start(boolean closesGame, Game game) {
        final WorldQuit quit = new WorldQuit(closesGame, game);
        if (!game.startLeave(!closesGame, new WorldLeave.Left() {
            @Override
            public void left(WorldLeave.Unloaded unloaded) {
                quit.left(unloaded);
            }
        })) {
            return null;
        }
        return quit;
    }

    /** One client tick: a leave that has not reached the unload by the deadline is given up. */
    void tick() {
        if (state != State.LEAVING) {
            return;
        }
        long waited = game.nowMillis() - startedAtMillis;
        if (waited <= DEADLINE_MS) {
            return;
        }
        state = State.FAILED;
        game.cancelLeave();
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("leftWorld", "false");
        fields.put("waitedMs", Long.toString(waited));
        game.answer("failed", REASON_LEAVE_TIMEOUT, fields);
    }

    /** Whether the quit ended: the game is closing, or the leave was given up. */
    boolean isOver() {
        return state != State.LEAVING;
    }

    /**
     * The leave ended, its world unloaded and the menu shown: the answer, then the game closes. An
     * unload that threw is still {@code done}, with {@code saved=false}, its {@code detail}, and
     * {@code leftWorld} saying whether a world is still loaded; the game closes all the same, and
     * its own exit unloads what is left. A leave that still has its world is {@code failed}.
     */
    private void left(WorldLeave.Unloaded unloaded) {
        if (state != State.LEAVING) {
            return;
        }
        state = State.DONE;
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("leftWorld", String.valueOf(unloaded.leftWorld));
        fields.put("saved", unloaded.saved);
        if (unloaded.detail != null) {
            fields.put("detail", unloaded.detail);
        }
        if (!closesGame) {
            // A mod can put its own title screen up, and a server that closed the connection first its
            // own notice, so the answer names the screen.
            String screen = game.screen();
            fields.put("screen", screen == null ? "none" : screen);
            boolean done = unloaded.leftWorld && screen != null;
            game.answer(done ? "done" : "failed", done ? null : REASON_LEAVE_FAILED, fields);
            return;
        }
        game.answer("done", null, fields);
        game.shutdown();
    }
}
