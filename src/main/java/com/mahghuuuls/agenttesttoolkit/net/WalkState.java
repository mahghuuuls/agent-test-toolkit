package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.walk.WalkPlace;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** Server to client: where the owner's tour stands, for the panel and the keys. Only to a 1.17.0 client. */
public final class WalkState implements IMessage {

    private String label = "";
    /** The key set asked for; empty lets the client choose. */
    private String keys = "";
    private int phase;
    private int step;
    private int index;
    private int count;
    private String name = "";
    private String text = "";
    /** The answer the place has now. */
    private String answer = "";
    private int notAnswered;

    /** For Forge, which builds the message before reading it. */
    public WalkState() {
    }

    public WalkState(String label, String keys, WalkRun.Phase phase, int step, int index, int count, String name,
                     String text, String answer, int notAnswered) {
        this.label = label;
        this.keys = keys;
        this.phase = phase.ordinal();
        this.step = step;
        this.index = index;
        this.count = count;
        this.name = name;
        this.text = text;
        this.answer = answer;
        this.notAnswered = notAnswered;
    }

    public boolean isValid() {
        return ScreenshotRequest.isValidLabel(label) && phase >= 0 && phase < WalkRun.Phase.values().length
                && WalkPlace.isText(name) && WalkPlace.isText(text) && WalkPlace.isText(answer) && WalkPlace.isText(keys);
    }

    public String getLabel() {
        return label;
    }

    public String getKeys() {
        return keys;
    }

    public WalkRun.Phase getPhase() {
        return WalkRun.Phase.values()[phase];
    }

    public int getStep() {
        return step;
    }

    public int getIndex() {
        return index;
    }

    public int getCount() {
        return count;
    }

    public String getName() {
        return name;
    }

    public String getText() {
        return text;
    }

    public String getAnswer() {
        return answer;
    }

    public int getNotAnswered() {
        return notAnswered;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        label = ByteBufUtils.readUTF8String(buf);
        keys = ByteBufUtils.readUTF8String(buf);
        phase = buf.readUnsignedByte();
        step = buf.readInt();
        index = buf.readInt();
        count = buf.readInt();
        name = ByteBufUtils.readUTF8String(buf);
        text = ByteBufUtils.readUTF8String(buf);
        answer = ByteBufUtils.readUTF8String(buf);
        notAnswered = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, label);
        ByteBufUtils.writeUTF8String(buf, keys);
        buf.writeByte(phase);
        buf.writeInt(step);
        buf.writeInt(index);
        buf.writeInt(count);
        ByteBufUtils.writeUTF8String(buf, name);
        ByteBufUtils.writeUTF8String(buf, text);
        ByteBufUtils.writeUTF8String(buf, answer);
        buf.writeInt(notAnswered);
    }

    /** Network thread: handed to the client's receiver, when one is installed. */
    public static final class Handler implements IMessageHandler<WalkState, IMessage> {
        @Override
        public IMessage onMessage(WalkState message, MessageContext ctx) {
            ToolkitChannel.WalkReceiver receiver = ToolkitChannel.walkReceiver();
            if (receiver != null && message.isValid()) {
                receiver.receive(message);
            }
            return null;
        }
    }
}
