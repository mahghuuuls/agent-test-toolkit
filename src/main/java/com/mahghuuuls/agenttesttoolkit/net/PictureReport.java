package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Client to server: what the client measured in a picture the server asked to be measured. Sent
 * before the picture's {@link ScreenshotReport}, so a wait that passes on that one finds these
 * numbers. Only a client of 1.14.0 or later is ever asked, and only its report is read.
 */
public final class PictureReport implements IMessage {

    private static final Pattern HASH = Pattern.compile("(?:[0-9a-f]{64})?");
    private static final Pattern BOX = Pattern.compile("(?:[0-9]{1,5}(?:,[0-9]{1,5}){3})?");

    /** One colour's count, and its box in GUI points; empty when the colour is absent. */
    public static final class Color {
        public final int count;
        public final String boxGui;

        Color(int count, String boxGui) {
            this.count = count;
            this.boxGui = boxGui;
        }
    }

    private String label;
    private long requestTick;
    private int tolerance;
    private String hash = "";
    private final Map<Integer, Color> colors = new LinkedHashMap<Integer, Color>();

    /** For Forge, which builds the message before reading it. */
    public PictureReport() {
    }

    public PictureReport(String label, long requestTick, int tolerance) {
        this.label = label;
        this.requestTick = requestTick;
        this.tolerance = tolerance;
    }

    public void addColor(int color, int count, String boxGui) {
        colors.put(color, new Color(count, boxGui));
    }

    public void setHash(String hash) {
        this.hash = hash;
    }

    public String getLabel() {
        return label;
    }

    public long getRequestTick() {
        return requestTick;
    }

    public int getTolerance() {
        return tolerance;
    }

    /** The region's hash; empty when no region was measured. */
    public String getHash() {
        return hash;
    }

    /** What was counted for this colour; null when it was not looked for. */
    public Color getColor(int color) {
        return colors.get(color);
    }

    public boolean isValid() {
        if (!ScreenshotRequest.isValidLabel(label) || !HASH.matcher(hash).matches()
                || colors.size() > PictureOptions.MAX_COLORS) {
            return false;
        }
        for (Color color : colors.values()) {
            if (color.count < 0 || !BOX.matcher(color.boxGui).matches()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        label = ByteBufUtils.readUTF8String(buf);
        requestTick = buf.readLong();
        tolerance = buf.readUnsignedByte();
        hash = ByteBufUtils.readUTF8String(buf);
        int count = buf.readUnsignedByte();
        for (int i = 0; i < count; i++) {
            addColor(buf.readInt(), buf.readInt(), ByteBufUtils.readUTF8String(buf));
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, label);
        buf.writeLong(requestTick);
        buf.writeByte(tolerance);
        ByteBufUtils.writeUTF8String(buf, hash);
        buf.writeByte(colors.size());
        for (Map.Entry<Integer, Color> color : colors.entrySet()) {
            buf.writeInt(color.getKey());
            buf.writeInt(color.getValue().count);
            ByteBufUtils.writeUTF8String(buf, color.getValue().boxGui);
        }
    }

    /** Runs on the network thread; the report is kept on the server thread, in the order the messages came. */
    public static final class Handler implements IMessageHandler<PictureReport, IMessage> {
        @Override
        public IMessage onMessage(final PictureReport message, MessageContext ctx) {
            EntityPlayerMP sent = ctx.getServerHandler().player;
            final UUID player = sent == null ? null : sent.getUniqueID();
            final MinecraftServer server = sent == null ? null : sent.getServer();
            if (server == null || !message.isValid()) {
                return null;
            }
            server.addScheduledTask(() -> {
                EntityPlayerMP current = server.getPlayerList().getPlayerByUUID(player);
                ToolkitChannel.ReportReceiver receiver = ToolkitChannel.reportReceiver();
                if (current != null && receiver != null
                        && ToolkitChannel.measuresPictures(ClientCapabilities.helloVersion(current))) {
                    receiver.receive(current, message);
                }
            });
            return null;
        }
    }
}
