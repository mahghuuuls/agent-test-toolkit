package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Server to client: watch this client's own log for a line that contains a text, and say the
 * first one. Sent only to a client that said hello with 1.11.0 or later, which has a handler for
 * it; an older one would drop the connection on it.
 *
 * <p>The token tells the answer apart from the answer to another watch; the client stops
 * watching after {@code deadlineTicks} client ticks, so a watch whose server went away does not
 * stay armed.
 */
public final class LogWatchRequest implements IMessage {

    /** The longest text a watch looks for. */
    public static final int MAX_TEXT = 256;
    /** The longest watch, in client ticks: five minutes, the longest a bundle waits. */
    public static final int MAX_DEADLINE_TICKS = 6000;

    private String token;
    private String text;
    private int deadlineTicks;

    /** For Forge, which builds the message before reading it. */
    public LogWatchRequest() {
    }

    public LogWatchRequest(String token, String text, int deadlineTicks) {
        this.token = token;
        this.text = text;
        this.deadlineTicks = deadlineTicks;
    }

    /** A usable token, a text of 1 to {@link #MAX_TEXT} characters without control characters, and a deadline in bounds. */
    public boolean isValid() {
        return ClientActionRequest.isValidToken(token) && isText(text) && deadlineTicks >= 1
                && deadlineTicks <= MAX_DEADLINE_TICKS;
    }

    static boolean isText(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_TEXT) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public String getToken() {
        return token;
    }

    public String getText() {
        return text;
    }

    /** Client ticks the client watches before it gives up. */
    public int getDeadlineTicks() {
        return deadlineTicks;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        token = ByteBufUtils.readUTF8String(buf);
        text = ByteBufUtils.readUTF8String(buf);
        deadlineTicks = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, token);
        ByteBufUtils.writeUTF8String(buf, text);
        buf.writeInt(deadlineTicks);
    }

    /**
     * Network thread: hands a valid watch to the client's receiver. With none installed the
     * watch is dropped, so the server's wait runs out on its own time limit.
     */
    public static final class Handler implements IMessageHandler<LogWatchRequest, IMessage> {
        @Override
        public IMessage onMessage(LogWatchRequest message, MessageContext ctx) {
            ToolkitChannel.LogWatchReceiver receiver = ToolkitChannel.logWatchReceiver();
            if (receiver != null && message.isValid()) {
                receiver.receive(message);
            }
            return null;
        }
    }
}
