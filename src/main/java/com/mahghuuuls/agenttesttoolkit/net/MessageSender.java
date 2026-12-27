package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import io.netty.channel.Channel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.INetHandler;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.network.FMLIndexedMessageToMessageCodec;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.internal.FMLProxyPacket;
import net.minecraftforge.fml.relauncher.Side;

import java.lang.ref.WeakReference;
import java.util.UUID;

/**
 * Whose message the server is handling, and the way every message from a client reaches the server
 * thread.
 *
 * <p>Forge's own answer, the handler in the message context, cannot be used on a server: it is kept
 * in one place that every connection of the channel shares, and each connection has a network
 * thread of its own. Two messages at the same moment can so swap their senders. The packet a
 * thread is reading is kept for each thread apart, and it knows the connection that carried it, so
 * the sender is read from there. A sender that cannot be read is never guessed: the message is
 * dropped, with one {@code ERROR} record.
 */
final class MessageSender {

    /** What a message does, on the server thread, with its sender as they are now. */
    interface OnServer {
        void run(EntityPlayerMP current);
    }

    private MessageSender() {
    }

    /**
     * Called by a server-bound message's handler, on the network thread that read it. The player is
     * looked up again on the server thread, since one who respawned in the meantime is another
     * object; for one who left, nothing runs.
     *
     * @param message the kind of message, as an {@code ERROR} record names it
     * @param valid   whether the message could be read; one that could not is dropped
     */
    static void onServerThread(String message, boolean valid, final OnServer action) {
        if (!valid) {
            return;
        }
        INetHandler handler = handlerOf(NetworkRegistry.INSTANCE.getChannel(ToolkitChannel.NAME, Side.SERVER));
        if (!(handler instanceof NetHandlerPlayServer)) {
            ToolkitLog.error("A client's message was dropped: its sender is not known", message);
            return;
        }
        EntityPlayerMP sent = ((NetHandlerPlayServer) handler).player;
        final MinecraftServer server = sent == null ? null : sent.getServer();
        if (server == null) {
            return;
        }
        final UUID player = sent.getUniqueID();
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                EntityPlayerMP current = server.getPlayerList().getPlayerByUUID(player);
                if (current != null) {
                    action.run(current);
                }
            }
        });
    }

    /** The handler of the connection whose packet this thread is reading on the channel; null when there is none. */
    static INetHandler handlerOf(Channel channel) {
        ThreadLocal<WeakReference<FMLProxyPacket>> reading = channel == null ? null
                : channel.attr(FMLIndexedMessageToMessageCodec.INBOUNDPACKETTRACKER).get();
        WeakReference<FMLProxyPacket> packet = reading == null ? null : reading.get();
        FMLProxyPacket read = packet == null ? null : packet.get();
        return read == null ? null : read.handler();
    }
}
