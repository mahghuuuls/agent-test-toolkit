package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Client to server: a picture the server asked for was saved, or could not be.
 *
 * <p>Carries the request's label and tick, so the server can tie it to the request it sent, the
 * file under the client's game folder (empty when none was written), whether it was saved, and
 * the client tick of the captured frame, and for a failure the client's reason. Only a client at
 * 1.10.0 or later sends one, and the server ignores one from a client whose hello said an older
 * version.
 */
public final class ScreenshotReport implements IMessage {

    /** The longest file path accepted; the client writes {@code screenshots/<label>-<tick>.png}. */
    static final int MAX_FILE = 128;
    /** The longest reason accepted: a word, or an exception's simple name. */
    static final int MAX_REASON = 128;

    private String label;
    private long requestTick;
    private String file = "";
    private boolean saved;
    private long frameClientTick;
    private String reason = "";
    /** The screen open in the captured frame; empty when the client did not say. */
    private String screen = "";
    /** The block the camera stood in, or {@code none}; empty when the client did not say. */
    private String eyesInBlock = "";
    private boolean viewCovered;

    /** For Forge, which builds the message before reading it. */
    public ScreenshotReport() {
    }

    /** A report without a reason, as for a saved picture. */
    public ScreenshotReport(String label, long requestTick, String file, boolean saved, long frameClientTick) {
        this(label, requestTick, file, saved, frameClientTick, null);
    }

    /** @param reason why the picture was not saved, such as {@code noFile}; null or empty when it was */
    public ScreenshotReport(String label, long requestTick, String file, boolean saved, long frameClientTick,
                            String reason) {
        this.label = label;
        this.requestTick = requestTick;
        this.file = file == null ? "" : file;
        this.saved = saved;
        this.frameClientTick = frameClientTick;
        this.reason = fitReason(reason);
    }

    /**
     * With the screen open in the captured frame, or {@code none}. Only for a server that said
     * hello with 1.15.0 or later: an older one reads no such name.
     */
    public ScreenshotReport withScreen(String screen) {
        this.screen = screen == null ? "" : screen;
        return this;
    }

    /**
     * With the block the frame's camera stood in, or {@code none}, and whether the game covered the
     * view with it. Only for a server that said hello with 1.17.0 or later, as for the screen.
     */
    public ScreenshotReport withEyes(String block, boolean covered) {
        this.eyesInBlock = fitReason(block);
        this.viewCovered = covered;
        return this;
    }

    /** The id of the block the camera stood in, or {@code none}; empty when the client did not say. */
    public String getEyesInBlock() {
        return eyesInBlock;
    }

    /** Whether a block covered the view; null when the client did not say. */
    public Boolean getViewCovered() {
        return eyesInBlock.isEmpty() ? null : Boolean.valueOf(viewCovered);
    }

    /** The screen open in the captured frame, or {@code none}; empty when the client did not say. */
    public String getScreen() {
        return screen;
    }

    /**
     * A reason as a report carries it: empty for none, and cut to {@link #MAX_REASON} characters, so
     * a long exception name shortens the reason rather than making the whole report invalid.
     */
    static String fitReason(String reason) {
        if (reason == null) {
            return "";
        }
        return reason.length() <= MAX_REASON ? reason : reason.substring(0, MAX_REASON);
    }

    /**
     * The label follows the request's own rule, and the file is short and free of control
     * characters, so a report cannot write an unreadable record line.
     */
    public boolean isValid() {
        if (!ScreenshotRequest.isValidLabel(label) || file == null || file.length() > MAX_FILE
                || reason == null || reason.length() > MAX_REASON) {
            return false;
        }
        return !hasControlCharacter(file) && !hasControlCharacter(reason)
                && eyesInBlock.length() <= MAX_REASON && !hasControlCharacter(eyesInBlock)
                && (screen.isEmpty() || OpenScreenReport.isScreenName(screen));
    }

    private static boolean hasControlCharacter(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the server acts on this report from a client that said hello with this version:
     * only a valid one from a 1.10.0 client or later, since an older one was never asked to report.
     */
    boolean isAcceptedFrom(String helloVersion) {
        return isValid() && ToolkitChannel.readsNoticesAndSendsReports(helloVersion);
    }

    public String getLabel() {
        return label;
    }

    public long getRequestTick() {
        return requestTick;
    }

    /** The file under the client's game folder; empty when none was written. */
    public String getFile() {
        return file;
    }

    public boolean isSaved() {
        return saved;
    }

    /** The client tick of the frame that was captured. */
    public long getFrameClientTick() {
        return frameClientTick;
    }

    /** Why the picture was not saved; empty when it was, or when the client gave none. */
    public String getReason() {
        return reason;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        label = ByteBufUtils.readUTF8String(buf);
        requestTick = buf.readLong();
        file = ByteBufUtils.readUTF8String(buf);
        saved = buf.readBoolean();
        frameClientTick = buf.readLong();
        reason = ByteBufUtils.readUTF8String(buf);
        // Left out by a client older than 1.15.0, and when there is nothing to say.
        screen = buf.isReadable() ? ByteBufUtils.readUTF8String(buf) : "";
        eyesInBlock = buf.isReadable() ? ByteBufUtils.readUTF8String(buf) : "";
        viewCovered = buf.isReadable() && buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, label);
        buf.writeLong(requestTick);
        ByteBufUtils.writeUTF8String(buf, file);
        buf.writeBoolean(saved);
        buf.writeLong(frameClientTick);
        ByteBufUtils.writeUTF8String(buf, reason);
        if (!screen.isEmpty() || !eyesInBlock.isEmpty()) {
            ByteBufUtils.writeUTF8String(buf, screen);
        }
        if (!eyesInBlock.isEmpty()) {
            ByteBufUtils.writeUTF8String(buf, eyesInBlock);
            buf.writeBoolean(viewCovered);
        }
    }

    /**
     * Runs on the network thread; the report reaches the receiver on the server thread, with the
     * current player object. Dropped when invalid, when no receiver is installed, or when the
     * client's hello did not say 1.10.0 or later, since such a client was never asked to report.
     */
    public static final class Handler implements IMessageHandler<ScreenshotReport, IMessage> {
        @Override
        public IMessage onMessage(final ScreenshotReport message, MessageContext ctx) {
            MessageSender.onServerThread("ScreenshotReport", message.isValid(), new MessageSender.OnServer() {
                @Override
                public void run(EntityPlayerMP current) {
                    ToolkitChannel.ReportReceiver receiver = ToolkitChannel.reportReceiver();
                    if (receiver != null
                            && message.isAcceptedFrom(ClientCapabilities.helloVersion(current))) {
                        receiver.receive(current, message);
                    }
                }
            });
            return null;
        }
    }
}
