package com.mahghuuuls.agenttesttoolkit.hold;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The holds that run, one per player, and the rules of their lives: how a hold starts, what each
 * tick does, and every way it ends, each with its {@code HOLD} record.
 *
 * <p>Each tick end, for each hold, the player is looked up by UUID: gone, dead, in another
 * dimension, riding something, or moved more than {@link HoldDrift#MOVED_BLOCKS} away by something
 * else ends the hold with that reason; a drift, or a fall of any length, puts the player back with
 * one teleport; the fall distance is set to 0 every tick, so the falls of a long hold above air do not
 * add up to a fatal landing. The game is reached only through {@link PlayerSource}, so every end reason is
 * tested with a fake player.
 *
 * <p>Server thread only: holds start from commands and tick at the server tick's end.
 */
public final class Holds {

    /** The longest hold, in ticks: one minute. */
    public static final int MAX_TICKS = 1200;

    /** Failure key for a turn ({@code client look}, {@code client face}) or a mount asked of a held player. */
    public static final String KEY_ACTIVE = "devtool.hold.active";
    /** Failure key for a waited hold that ended before its ticks ran out; the detail names why. */
    public static final String KEY_ENDED = "devtool.hold.ended";

    public static final String REASON_DONE = "done";
    public static final String REASON_RELEASED = "released";
    public static final String REASON_REPLACED = "replaced";
    public static final String REASON_DIED = "died";
    public static final String REASON_LEFT = "left";
    public static final String REASON_DIMENSION_CHANGED = "dimensionChanged";
    public static final String REASON_RIDING = "riding";
    public static final String REASON_MOVED = "moved";
    public static final String REASON_SESSION_STOPPED = "sessionStopped";
    public static final String REASON_SERVER_STOPPING = "serverStopping";

    /** {@link HeldPlayer#teleportCount} when the server's count cannot be read. */
    public static final int UNKNOWN_COUNT = -1;

    /** One online player, as a hold reads and moves them. */
    public interface HeldPlayer {
        boolean isDead();

        int dimension();

        /** Whether the player rides something now, mounted by any means. */
        boolean isRiding();

        /** Position and view now: x, y, z, yaw, pitch. */
        double[] place();

        /** Puts the player at the hold's position and view. */
        void teleport(Hold hold);

        /** The server's own count of the teleports it sent this player, or {@link #UNKNOWN_COUNT}. */
        int teleportCount();

        /** How far the player fell since {@link #clearFall}, in blocks. */
        double fallen();

        void clearFall();

        /** The context the player's records are stamped with. */
        RecordContext.Snapshot context();
    }

    /** Finds an online player by UUID; null when not online. */
    public interface PlayerSource {
        HeldPlayer find(UUID player);
    }

    private static final Map<UUID, Hold> HOLDS = new LinkedHashMap<UUID, Hold>();

    private Holds() {
    }

    /**
     * Starts a hold of an online player: a hold of the same player already running ends
     * {@code replaced} first, then the player is put in place at once and {@code started} is written.
     */
    public static void start(Hold hold, HeldPlayer player) {
        Hold old = HOLDS.remove(hold.getPlayer());
        if (old != null) {
            end(old, REASON_REPLACED, player.context());
        }
        HOLDS.put(hold.getPlayer(), hold);
        player.teleport(hold);
        hold.countTeleport();
        hold.inPlaceAt(player.teleportCount());
        player.clearFall();
        LogRecord record = record(hold, "started", player.context());
        record.addDecimal("x", hold.getX());
        record.addDecimal("y", hold.getY());
        record.addDecimal("z", hold.getZ());
        record.addDecimal("yaw", hold.getYaw());
        record.addDecimal("pitch", hold.getPitch());
        if (hold.hasEnd()) {
            record.add("ticks", hold.getTicks());
        }
        ToolkitLog.write(record);
    }

    /** Ends this player's hold as released; null when the player is not held. */
    public static Hold release(UUID player, RecordContext.Snapshot context) {
        Hold hold = HOLDS.remove(player);
        if (hold != null) {
            end(hold, REASON_RELEASED, context);
        }
        return hold;
    }

    /** Whether this player is held now. */
    public static boolean isHeld(UUID player) {
        return player != null && HOLDS.containsKey(player);
    }

    /** Whether any hold runs, so the tick costs one check while none does. */
    public static boolean any() {
        return !HOLDS.isEmpty();
    }

    /** One tick end for every hold, as {@link Holds} describes. */
    public static void tick(PlayerSource players) {
        if (HOLDS.isEmpty()) {
            return;
        }
        for (Hold hold : new ArrayList<Hold>(HOLDS.values())) {
            HeldPlayer player = players.find(hold.getPlayer());
            String ended = endReason(hold, player);
            if (ended != null) {
                HOLDS.remove(hold.getPlayer());
                end(hold, ended, player == null ? RecordContext.Snapshot.NONE : player.context());
                continue;
            }
            if (HoldDrift.judge(hold.target(), player.place()) != HoldDrift.State.IN_PLACE) {
                // A little off, or fallen: a player moved away by something else has ended the hold above.
                player.teleport(hold);
                hold.countTeleport();
            }
            hold.inPlaceAt(player.teleportCount());
            player.clearFall();
            hold.countTick();
            if (hold.getHeldTicks() >= hold.getTicks()) {
                HOLDS.remove(hold.getPlayer());
                end(hold, REASON_DONE, player.context());
            }
        }
    }

    /** Why a hold cannot go on with this player as they are now; null when it can. */
    static String endReason(Hold hold, HeldPlayer player) {
        if (player == null) {
            return REASON_LEFT;
        }
        if (player.isDead()) {
            return REASON_DIED;
        }
        if (player.dimension() != hold.getDimension()) {
            return REASON_DIMENSION_CHANGED;
        }
        if (player.isRiding()) {
            // Checked before the drift: a vehicle sets its rider's position every tick, so a held
            // rider would be put back every tick, or seen as moved away, and neither says why.
            return REASON_RIDING;
        }
        double[] now = player.place();
        boolean moved = HoldDrift.judge(hold.target(), now) == HoldDrift.State.MOVED
                && !HoldDrift.fell(hold.target(), now, hold.teleportedSince(player.teleportCount()), player.fallen());
        return moved ? REASON_MOVED : null;
    }

    /** Ends every hold with this reason, as at a session's stop or the server's. */
    public static void endAll(String reason, PlayerSource players) {
        for (Hold hold : new ArrayList<Hold>(HOLDS.values())) {
            HOLDS.remove(hold.getPlayer());
            HeldPlayer player = players == null ? null : players.find(hold.getPlayer());
            end(hold, reason, player == null ? RecordContext.Snapshot.NONE : player.context());
        }
    }

    private static void end(Hold hold, String reason, RecordContext.Snapshot context) {
        hold.end(reason);
        LogRecord record = record(hold, "ended", context);
        record.add("reason", reason);
        record.add("heldTicks", hold.getHeldTicks());
        if (hold.hasEnd()) {
            record.add("ticks", hold.getTicks());
        }
        record.add("teleports", hold.getTeleports());
        ToolkitLog.write(record);
    }

    private static LogRecord record(Hold hold, String action, RecordContext.Snapshot context) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.HOLD), context);
        SessionStamp.apply(record);
        record.add("action", action);
        record.add("player", hold.getPlayerName());
        record.add("playerUuid", hold.getPlayer().toString());
        record.add("dimension", hold.getDimension());
        return record;
    }

    /**
     * Forgets every hold without a record, as a server starts. Holds end with records when a server
     * stops; any left then belong to a server that ended without its stop and name players of a
     * world that is gone.
     */
    public static void clear() {
        HOLDS.clear();
    }

    /** The holds that run, for a test that checks what is left. */
    static List<Hold> running() {
        return new ArrayList<Hold>(HOLDS.values());
    }
}
