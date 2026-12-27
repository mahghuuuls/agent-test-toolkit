package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.lang.reflect.Field;

/**
 * Whether the server waits for a player's client to confirm a teleport.
 *
 * <p>While it does, the server ignores the rotation and position the client sends, and a move it
 * finds too long when the confirmation comes makes it send the position again with the rotation
 * the client last sent, which undoes a turn the client made in between. A turn sent then can be
 * reported done by the client and still never be seen by the server, so turns wait until no
 * teleport is pending.
 *
 * <p>The game keeps this in a private field of the player's connection, set by every teleport and
 * cleared by the confirmation; it is read by reflection, once found. When it cannot be read, the
 * answer is {@link State#UNKNOWN} and the caller goes on as before.
 */
public final class TeleportPending {

    /** What the server knows of a player's teleport. */
    public enum State {
        /** No teleport waits for the client's confirmation. */
        NONE,
        /** A teleport waits for it. */
        PENDING,
        /** The connection's field could not be read, or the player has no connection. */
        UNKNOWN
    }

    /** {@code NetHandlerPlayServer.targetPos}: the teleport's target while it is unconfirmed, else null. */
    private static final String TARGET_POS = "field_184362_y";

    private static volatile Field targetPos;
    private static volatile boolean unreadable;

    private TeleportPending() {
    }

    /** The state of this player's teleport now. Server thread. */
    public static State of(EntityPlayerMP player) {
        NetHandlerPlayServer connection = player == null ? null : player.connection;
        Field field = connection == null ? null : field();
        if (field == null) {
            return State.UNKNOWN;
        }
        try {
            return field.get(connection) != null ? State.PENDING : State.NONE;
        } catch (IllegalAccessException | RuntimeException unread) {
            return State.UNKNOWN;
        }
    }

    private static Field field() {
        Field field = targetPos;
        if (field != null || unreadable) {
            return field;
        }
        try {
            field = ObfuscationReflectionHelper.findField(NetHandlerPlayServer.class, TARGET_POS);
            targetPos = field;
            return field;
        } catch (RuntimeException e) {
            unreadable = true;
            ToolkitLog.error("The pending teleport cannot be read; turns are sent without waiting for it,"
                    + " and a very far teleport in single player can stop the game",
                    e.toString());
            return null;
        }
    }
}
