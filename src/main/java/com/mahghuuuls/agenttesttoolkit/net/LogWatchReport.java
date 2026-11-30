package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Client to server: the first line of the client's own log that matched a watch, with the
 * watch's token and the client tick it was seen in. Sent only to a server that said hello with
 * 1.11.0 or later, which has a handler for it; an older one would drop the connection on it.
 */
public final class LogWatchReport implements IMessage {

    /** A matched line is cut to this many characters before it is sent. */
    public static final int MAX_LINE = 1000;

    private String token;
    private String line;
    private long clientTick;

    /** For Forge, which builds the message before reading it. */
    public LogWatchReport() {
    }

    public LogWatchReport(String token, String line, long clientTick) {
        this.token = token;
        this.line = cut(line);
        this.clientTick = clientTick;
    }

    /** The line as it is sent: at most {@link #MAX_LINE} characters; null as empty. */
    static String cut(String line) {
        if (line == null) {
            return "";
        }
        return line.length() <= MAX_LINE ? line : line.substring(0, MAX_LINE);
    }

    public boolean isValid() {
        return ClientActionRequest.isValidToken(token) && line != null && line.length() <= MAX_LINE;
    }

    public String getToken() {
        return token;
    }

    public String getLine() {
        return line;
    }

    public long getClientTick() {
        return clientTick;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        token = ByteBufUtils.readUTF8String(buf);
        line = ByteBufUtils.readUTF8String(buf);
        clientTick = buf.readLong();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, token);
        ByteBufUtils.writeUTF8String(buf, line);
        buf.writeLong(clientTick);
    }

    /**
     * Runs on the network thread; a valid report reaches the receiver on the server thread, with
     * the current player object. Dropped when no receiver is installed, or when the client's hello
     * did not say 1.11.0 or later, since such a client was never sent a watch.
     */
    public static final class Handler implements IMessageHandler<LogWatchReport, IMessage> {
        @Override
        public IMessage onMessage(final LogWatchReport message, MessageContext ctx) {
            EntityPlayerMP sent = ctx.getServerHandler().player;
            final java.util.UUID player = sent == null ? null : sent.getUniqueID();
            final MinecraftServer server = sent == null ? null : sent.getServer();
            if (server == null || !message.isValid()) {
                return null;
            }
            server.addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    EntityPlayerMP current = server.getPlayerList().getPlayerByUUID(player);
                    ToolkitChannel.LogWatchReportReceiver receiver = ToolkitChannel.logWatchReportReceiver();
                    if (current != null && receiver != null && ToolkitChannel.saidAtLeast(
                            ClientCapabilities.helloVersion(current), ToolkitChannel.VERSION_1_11_0)) {
                        receiver.receive(current, message);
                    }
                }
            });
            return null;
        }
    }
}
