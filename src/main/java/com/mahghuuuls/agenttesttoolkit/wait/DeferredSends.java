package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import net.minecraft.command.CommandException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Client steps held on the server until no teleport of their player waits for the client's
 * confirmation, then sent, in the order they were asked.
 *
 * <p>The one owner of that hold and its time limit. A turn sent while a teleport is pending can be
 * undone by the position the server sends again when the confirmation comes, after the client
 * already reported the turn done. So a turn is held while a teleport of its player is pending, and
 * sent once no teleport has been pending at {@link #SETTLE_TICKS} tick ends in a row. The second
 * clear tick end is a one-tick safety margin: a move the server finds too long, when it reads the
 * client's position with the confirmation, sets the teleport pending again within that tick, and
 * the margin keeps a turn from going out at a tick end where that has not been seen yet. Any other
 * step of a player is held
 * behind a held step of that player, so it never reaches the client first (a click after a turn
 * still clicks after the turn).
 *
 * <p>Each server tick every held step is checked, oldest first. A held turn whose teleport is still
 * pending after {@link #MAX_HOLD_TICKS} ticks fails with {@link #KEY_TELEPORT_PENDING}, and the
 * player's steps held behind it fail with it, since they were held for it. A step whose player left
 * is dropped. What a step is and how it is sent is the caller's: a held step is a {@link Send}, told
 * once how it ended. Server thread only.
 */
public final class DeferredSends {

    /** The longest a step is held for a teleport, in server ticks. */
    public static final int MAX_HOLD_TICKS = 40;
    /** The tick ends in a row without a pending teleport after which a held turn is sent. */
    public static final int SETTLE_TICKS = 2;
    /**
     * The most steps of one player sent in one tick when their hold ends; the rest stay held for the
     * next tick. A client keeps at most this many steps waiting for the one under way, and refuses
     * the next, so a long queue released at once would lose its tail.
     */
    public static final int MAX_SENT_PER_TICK = 16;
    /** The teleport was still pending when the step had been held as long as it may be. */
    public static final String KEY_TELEPORT_PENDING = "devtool.client.teleportPending";
    /** The reason in the server's record of that refusal. */
    public static final String REASON_TELEPORT_PENDING = "teleportPending";

    /** One held step, as its caller sends it. Each method is told at most once, and only one of them. */
    public interface Send {
        /**
         * Sends the step now, to its player as they are now.
         *
         * @param heldTicks the server ticks it was held
         * @throws CommandException with its key, when the step is refused at this moment
         */
        void send(int heldTicks) throws CommandException;

        /** The step will not be sent: the teleport stayed pending, or the send was refused. */
        void notSent(Held held);

        /** The step's player left, so it will not be sent. Not told when the hold was cancelled. */
        void dropped();
    }

    /** What a tick finds about a held step's player: the game's, or a test's stand-in. */
    public interface Probe {
        boolean online(UUID player);

        TeleportPending.State teleport(UUID player);
    }

    /** Where a held step stands. */
    public enum State {
        HELD, SENT, FAILED, DROPPED
    }

    /** What one tick does with a held step whose player is online. */
    enum Action {
        HOLD, SEND, FAIL
    }

    /** One held step: its player, its send, and how it ended. */
    public static final class Held {
        private final UUID player;
        private final boolean turn;
        private final Send send;
        private State state = State.HELD;
        private int heldTicks;
        private int clearTicks;
        private String key;
        private String detail;

        Held(UUID player, boolean turn, Send send) {
            this.player = player;
            this.turn = turn;
            this.send = send;
        }

        public State getState() {
            return state;
        }

        /** The server ticks it has been held so far, or was held before it ended. */
        public int getHeldTicks() {
            return heldTicks;
        }

        /** Why it was not sent; null unless {@link State#FAILED}. */
        public String getKey() {
            return key;
        }

        /** What the failure adds to its key; may be null. */
        public String getDetail() {
            return detail;
        }
    }

    private static final List<Held> HELD = new ArrayList<Held>();

    private DeferredSends() {
    }

    /**
     * Holds a step of this player until a tick decides it.
     *
     * @param turn whether the step is a turn, held for the teleport itself; any other step is held
     *             only behind the player's held steps
     */
    public static synchronized Held hold(UUID player, boolean turn, Send send) {
        Held held = new Held(player, turn, send);
        HELD.add(held);
        return held;
    }

    /** Whether a step of this player is held now; a step asked then is held behind it. */
    public static synchronized boolean isHolding(UUID player) {
        for (Held held : HELD) {
            if (held.player.equals(player)) {
                return true;
            }
        }
        return false;
    }

    /** Stops holding a step that is no longer wanted, as when its bundle stopped; it is never sent. */
    public static synchronized void cancel(Held held) {
        if (held != null && HELD.remove(held)) {
            held.state = State.DROPPED;
        }
    }

    /**
     * What a tick does with one held step whose player is online.
     *
     * @param turn         whether the step is a turn, held for the teleport itself
     * @param teleport     the player's teleport at this tick's end
     * @param heldTicks    the ticks held, counting this one
     * @param clearTicks   the tick ends in a row, this one included, without a pending teleport
     * @param behindHeld   whether an earlier step of the same player is still held this tick
     * @param behindFailed whether an earlier step of the same player failed this tick
     */
    static Action decide(boolean turn, TeleportPending.State teleport, int heldTicks, int clearTicks,
                         boolean behindHeld, boolean behindFailed) {
        if (behindFailed) {
            return Action.FAIL;
        }
        if (behindHeld) {
            return heldTicks >= MAX_HOLD_TICKS ? Action.FAIL : Action.HOLD;
        }
        if (!turn || teleport == TeleportPending.State.UNKNOWN) {
            return Action.SEND;
        }
        if (teleport == TeleportPending.State.PENDING) {
            return heldTicks >= MAX_HOLD_TICKS ? Action.FAIL : Action.HOLD;
        }
        // Settled, or the longest hold reached with nothing pending at its end: sent either way.
        return clearTicks >= SETTLE_TICKS || heldTicks >= MAX_HOLD_TICKS ? Action.SEND : Action.HOLD;
    }

    /** One server tick over every held step, oldest first, its players read through this probe. */
    public static void tick(Probe probe) {
        List<Held> due = new ArrayList<Held>();
        List<Held> gone = new ArrayList<Held>();
        synchronized (DeferredSends.class) {
            Set<UUID> holding = new HashSet<UUID>();
            Set<UUID> failing = new HashSet<UUID>();
            java.util.Map<UUID, Integer> sending = new java.util.HashMap<UUID, Integer>();
            // Players whose sends this tick reached the limit: their later steps wait a tick, and
            // are not failed for it.
            Set<UUID> capped = new HashSet<UUID>();
            Iterator<Held> it = HELD.iterator();
            while (it.hasNext()) {
                Held held = it.next();
                if (!probe.online(held.player)) {
                    it.remove();
                    held.state = State.DROPPED;
                    gone.add(held);
                    continue;
                }
                held.heldTicks++;
                TeleportPending.State teleport = held.turn ? probe.teleport(held.player) : null;
                if (held.turn) {
                    held.clearTicks = teleport == TeleportPending.State.PENDING ? 0 : held.clearTicks + 1;
                }
                Action action = capped.contains(held.player) ? Action.HOLD
                        : decide(held.turn, teleport, held.heldTicks, held.clearTicks,
                        holding.contains(held.player), failing.contains(held.player));
                Integer sent = sending.get(held.player);
                if (action == Action.SEND && sent != null && sent.intValue() >= MAX_SENT_PER_TICK) {
                    // Kept for the next tick, with the player's later steps behind it, so the order holds.
                    action = Action.HOLD;
                    capped.add(held.player);
                } else if (action == Action.SEND) {
                    sending.put(held.player, Integer.valueOf(sent == null ? 1 : sent.intValue() + 1));
                }
                if (action == Action.HOLD) {
                    holding.add(held.player);
                    continue;
                }
                it.remove();
                if (action == Action.FAIL) {
                    failing.add(held.player);
                    held.state = State.FAILED;
                    held.key = KEY_TELEPORT_PENDING;
                    held.detail = "heldForTeleport=" + held.heldTicks;
                }
                due.add(held);
            }
        }
        // Outside the lock: a send writes records and may hold a step of its own.
        for (Held held : gone) {
            held.send.dropped();
        }
        for (Held held : due) {
            if (held.state == State.FAILED) {
                held.send.notSent(held);
                continue;
            }
            try {
                held.send.send(held.heldTicks);
                held.state = State.SENT;
            } catch (CommandException refused) {
                fail(held, refused.getMessage(), arguments(refused));
            } catch (RuntimeException broken) {
                ToolkitLog.error("A held client step could not be sent", broken.toString());
                fail(held, ClientWaitDecision.KEY_ACTION_FAILED, broken.toString());
            }
        }
    }

    private static void fail(Held held, String key, String detail) {
        held.state = State.FAILED;
        held.key = key;
        held.detail = detail;
        held.send.notSent(held);
    }

    /** A refusal's arguments as a reader sees them after its key, such as the player's name. */
    private static String arguments(CommandException refused) {
        Object[] objects = refused.getErrorObjects();
        if (objects == null || objects.length == 0) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (Object object : objects) {
            out.append(out.length() == 0 ? "" : " ").append(object);
        }
        return out.toString();
    }

    /** A leaving player's held steps are dropped: the client that comes back never asked for them. */
    public static void loggedOut(UUID player) {
        List<Held> gone = new ArrayList<Held>();
        synchronized (DeferredSends.class) {
            Iterator<Held> it = HELD.iterator();
            while (it.hasNext()) {
                Held held = it.next();
                if (held.player.equals(player)) {
                    it.remove();
                    held.state = State.DROPPED;
                    gone.add(held);
                }
            }
        }
        for (Held held : gone) {
            held.send.dropped();
        }
    }

    /** For tests. */
    static synchronized void resetForTesting() {
        HELD.clear();
    }

    /**
     * One tick of the game's held steps, its players read from the running server. Run by the bundle
     * ticker before the bundles advance, so a bundle waiting on a step sent in this tick sees it sent.
     */
    public static void tickGame() {
        boolean any;
        synchronized (DeferredSends.class) {
            any = !HELD.isEmpty();
        }
        if (any) {
            tick(GAME);
        }
    }

    /** The game: the server's players and their connections. */
    private static final Probe GAME = new Probe() {
        @Override
        public boolean online(UUID player) {
            return current(player) != null;
        }

        @Override
        public TeleportPending.State teleport(UUID player) {
            return TeleportPending.of(current(player));
        }

        private EntityPlayerMP current(UUID player) {
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            return server == null || server.getPlayerList() == null ? null
                    : server.getPlayerList().getPlayerByUUID(player);
        }
    };

    /** Drops a leaving player's held steps. Registered on the event bus at mod start. */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null && event.player.world != null && !event.player.world.isRemote) {
                loggedOut(event.player.getUniqueID());
            }
        }
    }
}
