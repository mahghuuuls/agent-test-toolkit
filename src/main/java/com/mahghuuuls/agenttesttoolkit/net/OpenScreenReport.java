package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

import java.util.UUID;

/**
 * Client to server: the class of the screen open on this client, or {@code none}. Sent once the
 * server said hello and again each time it changes, so the server knows it at a run's end without
 * asking and waiting. Sent only to a server that said hello with 1.15.0 or later, which has a
 * handler for it; an older one would drop the connection on it.
 */
public final class OpenScreenReport implements IMessage {

    static final int MAX_SCREEN = 128;

    private String screen = "";

    /** For Forge, which builds the message before reading it. */
    public OpenScreenReport() {
    }

    /** @param screen the screen's class, or {@code none} */
    public OpenScreenReport(String screen) {
        this.screen = screen == null ? "" : screen;
    }

    public String getScreen() {
        return screen;
    }

    boolean isValid() {
        return isScreenName(screen);
    }

    /** A class name or {@code none}: short, and with nothing that could break a record's line. */
    static boolean isScreenName(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_SCREEN) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i)) || Character.isWhitespace(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        screen = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, screen);
    }

    /** Runs on the network thread; the name is kept on the server thread, in the order the messages came. */
    public static final class Handler implements IMessageHandler<OpenScreenReport, IMessage> {
        @Override
        public IMessage onMessage(final OpenScreenReport message, MessageContext ctx) {
            EntityPlayerMP sent = ctx.getServerHandler().player;
            final UUID player = sent == null ? null : sent.getUniqueID();
            final MinecraftServer server = sent == null ? null : sent.getServer();
            if (server == null || !message.isValid()) {
                return null;
            }
            server.addScheduledTask(() -> {
                ToolkitChannel.OpenScreenReceiver receiver = ToolkitChannel.openScreenReceiver();
                // Not for a player who left in the meantime: nothing would forget them again.
                if (receiver != null && server.getPlayerList().getPlayerByUUID(player) != null) {
                    receiver.receive(player, message.getScreen());
                }
            });
            return null;
        }
    }
}
