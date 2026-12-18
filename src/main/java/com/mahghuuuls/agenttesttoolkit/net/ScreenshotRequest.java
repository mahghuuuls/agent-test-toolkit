package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

import java.util.regex.Pattern;

/**
 * Server to client: save a screenshot named after a label after a delay (ARC-017).
 *
 * <p>The label becomes a file name on the player's computer, so it is restricted to letters,
 * digits, underscore and hyphen: no path separator, no dot, no space. Both sides check it.
 */
public final class ScreenshotRequest implements IMessage {

    public static final int MAX_DELAY_TICKS = 600;
    /** No {@code hide}: the frame as the player sees it. What may be left out is {@link HideSet}'s. */
    public static final String HIDE_NONE = "";
    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9_-]{1,48}");

    private String label;
    private int delayTicks;
    private long requestTick;
    private String hide = HIDE_NONE;
    /** What to measure, the burst, the side and the clips, in {@link PictureOptions}' words; empty for none. */
    private String options = "";

    /** For Forge, which builds the message before reading it. */
    public ScreenshotRequest() {
    }

    public ScreenshotRequest(String label, int delayTicks, long requestTick) {
        this(label, delayTicks, requestTick, HIDE_NONE);
    }

    public ScreenshotRequest(String label, int delayTicks, long requestTick, String hide, PictureOptions options) {
        this(label, delayTicks, requestTick, hide);
        this.options = options.toText();
    }

    public ScreenshotRequest(String label, int delayTicks, long requestTick, String hide) {
        this.label = label;
        this.delayTicks = delayTicks;
        this.requestTick = requestTick;
        String set = HideSet.canonical(hide == null ? HIDE_NONE : hide);
        // Kept as given when it is no set, so isValid says no and the message is dropped.
        this.hide = set == null ? hide : set;
    }

    public static boolean isValidLabel(String label) {
        return label != null && LABEL.matcher(label).matches();
    }

    public static boolean isValidDelay(int delayTicks) {
        return delayTicks >= 0 && delayTicks <= MAX_DELAY_TICKS;
    }

    /** True when both fields are acceptable; a message failing this is dropped by the client. */
    public boolean isValid() {
        // An older client reads only chat or hud alone, so the server sends no other set to it.
        return isValidLabel(label) && isValidDelay(delayTicks) && HideSet.isValid(hide)
                && PictureOptions.parseText(options) != null;
    }

    /** {@code <label>-<requestTick>.png}, the file under the client's {@code screenshots} folder. */
    public String fileName() {
        return label + "-" + requestTick + ".png";
    }

    /** {@code <label>_<NN>-<requestTick>.png}, the file of one picture of a burst, counted from 1. */
    public String fileName(int frame) {
        return label + String.format(java.util.Locale.ROOT, "_%02d-", frame) + requestTick + ".png";
    }

    /** {@code <label>-<requestTick>}, which the files made of a whole burst begin with. */
    public String baseName() {
        return label + "-" + requestTick;
    }

    public String getLabel() {
        return label;
    }

    public int getDelayTicks() {
        return delayTicks;
    }

    public long getRequestTick() {
        return requestTick;
    }

    /** What the captured frame leaves out, a set written in a fixed order; empty for nothing. */
    public String getHide() {
        return hide;
    }

    /** What to measure, the burst, the side and the clips, in {@link PictureOptions}' words; empty for none. */
    public String getOptions() {
        return options;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        label = ByteBufUtils.readUTF8String(buf);
        delayTicks = buf.readInt();
        requestTick = buf.readLong();
        // Written only when there is something to hide, so the bytes of a plain request are
        // the same as before and an older server's message still reads.
        hide = buf.isReadable() ? ByteBufUtils.readUTF8String(buf) : HIDE_NONE;
        // Sent only to a client of 1.14.0 or later, with hide before it even when that is empty.
        options = buf.isReadable() ? ByteBufUtils.readUTF8String(buf) : "";
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, label);
        buf.writeInt(delayTicks);
        buf.writeLong(requestTick);
        if (!HIDE_NONE.equals(hide) || !options.isEmpty()) {
            ByteBufUtils.writeUTF8String(buf, hide);
        }
        if (!options.isEmpty()) {
            ByteBufUtils.writeUTF8String(buf, options);
        }
    }

    /**
     * Runs on the network thread, so it only hands the request to the receiver the client
     * installed; the capture itself happens on the client's main thread. On a dedicated server
     * no receiver is installed and nothing is referenced from the client.
     */
    public static final class Handler implements IMessageHandler<ScreenshotRequest, IMessage> {
        @Override
        public IMessage onMessage(ScreenshotRequest message, MessageContext ctx) {
            ToolkitChannel.ClientReceiver receiver = ToolkitChannel.clientReceiver();
            if (receiver != null && message.isValid()) {
                receiver.receive(message);
            }
            return null;
        }
    }
}
