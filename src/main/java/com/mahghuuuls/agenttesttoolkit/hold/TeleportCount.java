package com.mahghuuuls.agenttesttoolkit.hold;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.lang.reflect.Field;

/**
 * The server's own count of the teleports it sent a player, whoever asked for them.
 *
 * <p>The game numbers every teleport of a player in a private field of the connection, so an
 * unchanged number says that nothing teleported them: they moved by themselves. It is read by
 * reflection. When it cannot be read, the count is {@link Holds#UNKNOWN_COUNT}, and a hold then
 * takes only a fall the server counted for a fall.
 */
final class TeleportCount {

    /** {@code NetHandlerPlayServer.teleportId}. */
    private static final String TELEPORT_ID = "field_184363_z";

    private static volatile Field teleportId;
    private static volatile boolean unreadable;

    private TeleportCount() {
    }

    /** Server thread. */
    static int of(EntityPlayerMP player) {
        NetHandlerPlayServer connection = player.connection;
        Field field = connection == null ? null : field();
        if (field == null) {
            return Holds.UNKNOWN_COUNT;
        }
        try {
            return field.getInt(connection);
        } catch (IllegalAccessException | RuntimeException unread) {
            return Holds.UNKNOWN_COUNT;
        }
    }

    private static Field field() {
        Field field = teleportId;
        if (field != null || unreadable) {
            return field;
        }
        try {
            field = ObfuscationReflectionHelper.findField(NetHandlerPlayServer.class, TELEPORT_ID);
            teleportId = field;
            return field;
        } catch (RuntimeException e) {
            unreadable = true;
            ToolkitLog.error("The count of a player's teleports cannot be read; a hold near the ground can end moved"
                    + " when the server stands still for a moment", e.toString());
            return null;
        }
    }
}
