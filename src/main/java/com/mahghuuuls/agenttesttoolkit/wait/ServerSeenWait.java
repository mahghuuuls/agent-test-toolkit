package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import net.minecraft.entity.player.EntityPlayerMP;

import java.util.UUID;
import java.util.function.Function;

/**
 * Waits until a client reports a turn or a selection done and the server then sees its result: the
 * player's rotation at the client's reported end yaw and pitch, or the held slot equal to the one
 * selected.
 *
 * <p>The client's answer is judged first, exactly as {@code wait=done} judges it, so a refusal or an
 * early release fails as it does there. After a {@code done} answer, the server's view is compared
 * at every poll through {@link ServerSeenDecision}. A server that has not seen the result when the
 * step's time is up fails the step with {@link ServerSeenDecision#KEY_SERVER_MISMATCH}, the
 * client's values beside the server's; a client that never answered times out as any wait does.
 */
public final class ServerSeenWait implements WaitCondition {

    /** The mode a record names for this wait. */
    public static final String MODE_SERVER = "server";
    /** No slot: the wait compares a rotation. */
    private static final int NO_SLOT = -1;

    private final ClientActionWait answer;
    private final UUID player;
    private final String token;
    private final Function<UUID, EntityPlayerMP> players;
    private final int selectedSlot;
    /**
     * The poll, counted from the wait's start, at which the step's time is up: the time limit of the
     * run that parks on this wait, told when it parks.
     */
    private int deadlineTicks = Integer.MAX_VALUE;
    private boolean answered;
    private Double clientYaw;
    private Double clientPitch;
    private double serverYaw;
    private double serverPitch;
    private int serverSlot = NO_SLOT;
    private boolean read;
    private boolean seen;

    private ServerSeenWait(ClientActionWait answer, UUID player, String token, Function<UUID, EntityPlayerMP> players,
                           int selectedSlot) {
        this.answer = answer;
        this.player = player;
        this.token = token;
        this.players = players;
        this.selectedSlot = selectedSlot;
    }

    /**
     * A wait on a turn the run keeps by this token, whose server rotation must reach the client's end
     * values; null when no step is kept by it.
     *
     * @param players the online player by UUID, null when gone
     */
    public static ServerSeenWait forRotation(UUID player, String token, Function<UUID, EntityPlayerMP> players) {
        return create(player, token, players, NO_SLOT);
    }

    /** A wait on a selection of this slot, kept by this token; null when no step is kept by it. */
    public static ServerSeenWait forSlot(UUID player, String token, int slot, Function<UUID, EntityPlayerMP> players) {
        return create(player, token, players, slot);
    }

    private static ServerSeenWait create(UUID player, String token, Function<UUID, EntityPlayerMP> players, int slot) {
        ClientActionWait answer = ClientActionWait.forToken(player, token, ClientWaitDecision.MODE_DONE, null);
        return answer == null ? null : new ServerSeenWait(answer, player, token, players, slot);
    }

    /** The run's time limit, at whose last poll a result the server has not seen fails the step. */
    @Override
    public void parked(int timeoutTicks) {
        deadlineTicks = timeoutTicks;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        Poll first = answer.poll(elapsedTicks);
        if (first.getStatus() != Status.SATISFIED) {
            return first;
        }
        if (!answered) {
            answered = true;
            ClientReports.Step kept = ClientReports.step(player, token);
            ClientReports.Report last = kept == null ? null : kept.last;
            clientYaw = last == null ? null : ServerSeenDecision.angle(last.field("endYaw"));
            clientPitch = last == null ? null : ServerSeenDecision.angle(last.field("endPitch"));
        }
        EntityPlayerMP now = players.apply(player);
        if (now == null) {
            return Poll.cancelled(answer.isForwarded() ? ClientActionWait.REASON_TARGET_LOST
                    : ClientActionWait.REASON_SENDER_LOST);
        }
        read = true;
        if (selectedSlot != NO_SLOT) {
            serverSlot = now.inventory == null ? NO_SLOT : now.inventory.currentItem;
            seen = ServerSeenDecision.slotSeen(selectedSlot, serverSlot);
        } else {
            serverYaw = now.rotationYaw;
            serverPitch = now.rotationPitch;
            seen = clientYaw != null && clientPitch != null && ServerSeenDecision.rotationSeen(
                    clientYaw.doubleValue(), clientPitch.doubleValue(), serverYaw, serverPitch);
        }
        if (seen) {
            return Poll.satisfied();
        }
        if (elapsedTicks >= deadlineTicks) {
            return Poll.failed(ServerSeenDecision.KEY_SERVER_MISMATCH, mismatch());
        }
        return Poll.pending();
    }

    private String mismatch() {
        return selectedSlot != NO_SLOT ? ServerSeenDecision.slotDetail(selectedSlot, serverSlot)
                : ServerSeenDecision.rotationDetail(clientYaw, clientPitch, serverYaw, serverPitch);
    }

    @Override
    public String kind() {
        return answer.kind();
    }

    @Override
    public void ended() {
        answer.ended();
    }

    @Override
    public String subject() {
        return answer.subject();
    }

    /** The client wait's fields, {@code mode=server}, and once read the client's values beside the server's. */
    @Override
    public void describe(LogRecord record) {
        answer.describe(record);
        record.add("mode", MODE_SERVER);
        if (!read) {
            return;
        }
        if (selectedSlot != NO_SLOT) {
            record.add("slot", selectedSlot);
            record.add("serverSlot", serverSlot);
        } else {
            record.add("clientYaw", clientYaw == null ? "none" : ServerSeenDecision.format(clientYaw.doubleValue()));
            record.add("clientPitch", clientPitch == null ? "none"
                    : ServerSeenDecision.format(clientPitch.doubleValue()));
            record.add("serverYaw", ServerSeenDecision.format(serverYaw));
            record.add("serverPitch", ServerSeenDecision.format(serverPitch));
        }
        record.add("serverSeen", seen);
    }
}
