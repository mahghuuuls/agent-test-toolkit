package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.walk.WalkPlace;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import com.mahghuuuls.agenttesttoolkit.walk.Walks;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** Client to server: one key of the owner in their tour, sent only for a tour this server showed. */
public final class WalkPress implements IMessage {

    private String label = "";
    private int step;
    private int press;
    /** The owner's words, or why a wrong place has no picture. */
    private String text = "";
    private String file = "";
    private String keys = "";
    private boolean keysTaken;

    /** For Forge, which builds the message before reading it. */
    public WalkPress() {
    }

    public WalkPress(String label, int step, WalkRun.Press press, String text, String file, String keys,
                     boolean keysTaken) {
        this.label = label;
        this.step = step;
        this.press = press.ordinal();
        this.text = text;
        this.file = file;
        this.keys = keys;
        this.keysTaken = keysTaken;
    }

    boolean isValid() {
        return ScreenshotRequest.isValidLabel(label) && press >= 0 && press < WalkRun.Press.values().length
                && WalkPlace.isText(text) && WalkPlace.isText(file) && WalkPlace.isText(keys);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        label = ByteBufUtils.readUTF8String(buf);
        step = buf.readInt();
        press = buf.readUnsignedByte();
        text = ByteBufUtils.readUTF8String(buf);
        file = ByteBufUtils.readUTF8String(buf);
        keys = ByteBufUtils.readUTF8String(buf);
        keysTaken = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, label);
        buf.writeInt(step);
        buf.writeByte(press);
        ByteBufUtils.writeUTF8String(buf, text);
        ByteBufUtils.writeUTF8String(buf, file);
        ByteBufUtils.writeUTF8String(buf, keys);
        buf.writeBoolean(keysTaken);
    }

    /** Server thread, credited to the player whose connection sent it, so nobody answers for another. */
    public static final class Handler implements IMessageHandler<WalkPress, IMessage> {
        @Override
        public IMessage onMessage(final WalkPress message, MessageContext ctx) {
            MessageSender.onServerThread("WalkPress", message.isValid(), new MessageSender.OnServer() {
                @Override
                public void run(EntityPlayerMP current) {
                    Walks.press(current.getUniqueID(), message.label, message.step,
                            WalkRun.Press.values()[message.press], message.text, message.file, message.keys,
                            message.keysTaken);
                }
            });
            return null;
        }
    }
}
