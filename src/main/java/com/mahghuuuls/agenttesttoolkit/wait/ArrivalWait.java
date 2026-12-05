package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.UUID;
import java.util.function.Function;

/**
 * {@code dimension move ... wait=arrived}: parks a bundle until the moved player's client has
 * confirmed the arrival, then writes the move's record with {@code outcome=arrived} and where the
 * player stands then.
 *
 * <p>A move ends with the server placing the player and waiting for the client to confirm that
 * position; until it does, the player is invulnerable and the server ignores the client's moves.
 * Confirmed is when no teleport of the player is pending any more ({@link TeleportPending}). When
 * the server cannot read that, the arrival is taken as confirmed and the record says
 * {@code confirmed=unknown}. A player who leaves, or is moved to yet another dimension first,
 * cancels the wait; a wait that ends without an arrival writes the record with
 * {@code outcome=notArrived}, so a move never goes unrecorded.
 */
public final class ArrivalWait implements WaitCondition {

    public static final String KIND = "arrived";
    static final String REASON_DIMENSION_CHANGED = "dimensionChanged";
    public static final String OUTCOME_ARRIVED = "arrived";
    public static final String OUTCOME_NOT_ARRIVED = "notArrived";

    private final UUID player;
    private final String playerName;
    private final int dimension;
    /** The move's record, all but its outcome and where the player stands; written once. */
    private final LogRecord record;
    private final Function<UUID, EntityPlayerMP> players;
    private boolean written;

    /**
     * @param record  the move's record, without {@code outcome} and the arrived position
     * @param players the online player with a UUID, or null
     */
    public ArrivalWait(UUID player, String playerName, int dimension, LogRecord record,
                       Function<UUID, EntityPlayerMP> players) {
        this.player = player;
        this.playerName = playerName;
        this.dimension = dimension;
        this.record = record;
        this.players = players;
    }

    /** The run's time limit: enough for a dimension to load and a slow client to draw its terrain. */
    public static final int TIMEOUT_TICKS = 600;

    @Override
    public Poll poll(int elapsedTicks) {
        EntityPlayerMP now = players.apply(player);
        if (now == null) {
            return Poll.cancelled(ClientActionWait.REASON_TARGET_LOST);
        }
        if (now.dimension != dimension) {
            return Poll.cancelled(REASON_DIMENSION_CHANGED);
        }
        TeleportPending.State state = TeleportPending.of(now);
        if (state == TeleportPending.State.PENDING) {
            return Poll.pending();
        }
        record.add("confirmed", state == TeleportPending.State.NONE ? "true" : "unknown");
        write(now, OUTCOME_ARRIVED);
        return Poll.satisfied();
    }

    /** The move is recorded even when no arrival was seen, as the wait ends. */
    @Override
    public void ended() {
        if (!written) {
            write(players.apply(player), OUTCOME_NOT_ARRIVED);
        }
    }

    private void write(EntityPlayerMP now, String outcome) {
        written = true;
        if (now != null) {
            writeNow(record, now, outcome);
            return;
        }
        record.add("outcome", outcome);
        ToolkitLog.write(record);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public String subject() {
        return "player=" + playerName;
    }

    @Override
    public void describe(LogRecord await) {
        await.add("player", playerName);
        await.add("dimension", dimension);
    }

    /**
     * Writes a move's record at once, with where the player stands now: for a move that does not
     * wait, and for one a mod cancelled. The same fields as an arrival's, so a reader reads one shape.
     */
    public static void writeNow(LogRecord record, EntityPlayerMP player, String outcome) {
        record.addEntityPos("arrived", player.posX, player.posY, player.posZ);
        record.add("arrivedDimension", player.dimension);
        record.add("outcome", outcome);
        ToolkitLog.write(record);
    }
}
