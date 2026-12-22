package com.mahghuuuls.agenttesttoolkit.client;

/**
 * The part every leave of the world the toolkit makes shares, before the world is unloaded: a
 * reconnect, {@code client quit} and the client request channel's {@code quit} all wait a moment,
 * stop reading the connection, and let every packet already received be handled while the world
 * still exists. Handled after the leave, each would fail against the unloaded world and fill the
 * log with errors. Counting ticks is not enough: a slow frame runs several ticks after one pass
 * over the handler queue. So the leave waits a short time for a read the channel had already
 * asked for, then queues a marker from the channel's own thread, which lands behind every handler
 * queued before it, and is ready once the marker has run, or after a bounded wait for it.
 *
 * <p>What each leave does once ready (the quitting message, unloading the world, rejoining or
 * closing the game) stays with its owner. Pure: what it needs of the running game is behind
 * {@link Game}. Client thread only.
 */
public final class WorldLeave {

    /**
     * A leave starts this many ticks after its request, so the run that asked for it can end and be
     * answered first; in single player the stop would otherwise discard it.
     */
    static final int DELAY_TICKS = 5;
    /**
     * And at least this long: after a hitch the client runs several ticks in one frame, and the
     * server must have handled the report saying the client leaves before it sees the logout.
     */
    static final long DELAY_MS = 1000L;
    /** How long a read the channel had already asked for is given to arrive once reading stops. */
    static final long READ_SETTLE_MS = 100L;
    /**
     * The same for a leave after which the game stays at the title screen. That read takes the next
     * packet whenever it comes, and a quiet server sends one, its time, each second; later than this it
     * would be handled without a world, which the game logs as an error.
     */
    static final long READ_SETTLE_STAYING_MS = 1200L;
    /** The marker is waited for at most this long; a closed channel never runs it. */
    static final long DRAIN_TIMEOUT_MS = 2000L;

    /**
     * {@code saved} of a leave that stopped no single-player server: from a remote server, whose
     * world is the server's, or when the world was already left by another route.
     */
    public static final String SAVED_NOT_APPLICABLE = "notApplicable";

    /**
     * How a channel quit's unload ended. {@code saved} is {@code true} when the single-player server
     * reports stopped afterwards, which the game sets once its stop ran, also when the save in it
     * threw; {@code false} when the unload threw, with the exception in {@code detail};
     * {@link #SAVED_NOT_APPLICABLE} otherwise. {@code leftWorld} is whether the client has no world
     * afterwards.
     */
    public static final class Unloaded {
        public final boolean leftWorld;
        public final String saved;
        /** What went wrong, or null. */
        public final String detail;

        public Unloaded(boolean leftWorld, String saved, String detail) {
            this.leftWorld = leftWorld;
            this.saved = saved;
            this.detail = detail;
        }

        /** The same, with one more thing that went wrong added to the detail. */
        Unloaded withProblem(String problem) {
            return new Unloaded(leftWorld, saved, detail == null ? problem : detail + "," + problem);
        }
    }

    /** Told, on the client thread, that a channel quit's leave has ended. */
    public interface Left {
        void left(Unloaded unloaded);
    }

    /** The world unloaded once the leave is ready, then the game left as the Disconnect button leaves it. */
    public interface Unload {
        /** Unloads the world; it may block until a single-player server stops. */
        Unloaded unload();

        /**
         * Shows the menu the Disconnect button shows after an unload, which also takes the game's
         * focus off play: until a screen shows, the game would turn a player that no longer exists
         * at its next frame.
         */
        void showMenu();

        /** Says once, in the log, that showing the menu threw; the quit goes on to its answer. */
        void menuFailed(Throwable failure);
    }

    /** What the leave needs of the running game. */
    interface Game {
        long nowMillis();

        boolean worldOpen();

        /** The connection is no longer read. */
        void stopReading();

        /**
         * Queues {@code drained} behind the packets already received; false when there is no open
         * connection, so nothing is left to drain.
         */
        boolean queueDrainMarker(Runnable drained);

        /** The connection is read again. */
        void readAgain();
    }

    /** What the owner does this tick. */
    enum Next {
        /** Nothing yet. */
        WAIT,
        /** The world is gone already, by another route; nothing was sent. */
        LEFT_ALREADY,
        /** Ready: the owner leaves now, in this tick. */
        LEAVE
    }

    private final Game game;
    private final long askedAtMillis;
    private final long readSettleMs;
    private int ticks;
    private boolean readStopped;
    private long readStoppedAtMillis;
    private boolean markerQueued;
    private long markerQueuedAtMillis;
    /** Set by the marker, which runs on the client thread from its task queue. */
    private volatile boolean drained;

    WorldLeave(Game game) {
        this(game, READ_SETTLE_MS);
    }

    WorldLeave(Game game, long readSettleMs) {
        this.game = game;
        this.readSettleMs = readSettleMs;
        this.askedAtMillis = game.nowMillis();
    }

    /** One client tick of the leave. */
    Next tick() {
        ticks++;
        long now = game.nowMillis();
        if (ticks < DELAY_TICKS || now - askedAtMillis < DELAY_MS) {
            return Next.WAIT;
        }
        if (!game.worldOpen()) {
            return Next.LEFT_ALREADY;
        }
        if (!readStopped) {
            game.stopReading();
            readStopped = true;
            readStoppedAtMillis = now;
            return Next.WAIT;
        }
        if (!markerQueued) {
            if (now - readStoppedAtMillis < readSettleMs) {
                return Next.WAIT;
            }
            markerQueued = true;
            markerQueuedAtMillis = now;
            if (!game.queueDrainMarker(new Runnable() {
                @Override
                public void run() {
                    drained = true;
                }
            })) {
                drained = true;
            }
            return Next.WAIT;
        }
        if (!drained && now - markerQueuedAtMillis < DRAIN_TIMEOUT_MS) {
            return Next.WAIT;
        }
        return Next.LEAVE;
    }

    /** The leave is given up before the world was unloaded: the connection is read again when it had stopped. */
    void cancel() {
        if (readStopped) {
            readStopped = false;
            game.readAgain();
        }
    }

    /**
     * One tick of a channel quit's leave: once ready, the world is unloaded, the menu shown, and
     * only then {@code left} told, so nothing it does next (its answer, closing the game) comes
     * before the game is out of play. A world already gone, left by another route that showed its
     * own screen, is {@link #SAVED_NOT_APPLICABLE} and nothing is unloaded.
     *
     * @return true once the leave is over and {@code left} was told
     */
    static boolean channelTick(WorldLeave leave, Left left, Unload unload) {
        Next next = leave.tick();
        if (next == Next.WAIT) {
            return false;
        }
        if (next == Next.LEFT_ALREADY) {
            left.left(new Unloaded(true, SAVED_NOT_APPLICABLE, null));
            return true;
        }
        Unloaded unloaded = unload.unload();
        try {
            unload.showMenu();
        } catch (Throwable failure) {
            // Whatever a mod's screen threw, an Error included, the channel still answers and the
            // game closes: the world is unloaded already, and an agent waits for the answer.
            unload.menuFailed(failure);
            unloaded = unloaded.withProblem("menu:" + failure.getClass().getSimpleName());
        }
        left.left(unloaded);
        return true;
    }
}
