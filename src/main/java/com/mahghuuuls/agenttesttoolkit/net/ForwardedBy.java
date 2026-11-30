package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;

/**
 * The trailing {@code forwardedBy} of the client step messages: the name of the player who sent
 * the step to another player's client, empty when the step is the client's own player's.
 *
 * <p>The one owner of how the field travels, so every step message adds it the same way. It is
 * the last field of a message, written only when it has a value and only to a client that said
 * hello with 1.11.0 or later, and read only when bytes remain. So a 1.9.0 or 1.10.0 client is
 * sent exactly the bytes it read before, and a 1.11.0 client reads a message without the field
 * as a step of its own player's.
 */
public final class ForwardedBy {

    /** A player's name has at most 16 characters; this leaves room and still bounds the read. */
    public static final int MAX_LENGTH = 64;

    private ForwardedBy() {
    }

    /** The value to send to a client that said hello with this version: empty for an older client or no hello. */
    static String forTarget(String forwardedBy, String helloVersion) {
        if (forwardedBy == null || !ToolkitChannel.saidAtLeast(helloVersion, ToolkitChannel.VERSION_1_11_0)) {
            return "";
        }
        return forwardedBy;
    }

    /** A value a step may carry: empty, or a name of at most {@link #MAX_LENGTH} characters without control characters. */
    static boolean isValid(String forwardedBy) {
        if (forwardedBy == null || forwardedBy.length() > MAX_LENGTH) {
            return false;
        }
        for (int i = 0; i < forwardedBy.length(); i++) {
            if (Character.isISOControl(forwardedBy.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * A name the client accepts, from any sender's name: control characters become {@code _} and
     * the name is cut to {@link #MAX_LENGTH}. A client drops a step whose name it would refuse, so
     * the server fits the name before sending rather than leave a waiting step only to time out.
     */
    public static String fit(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(Math.min(name.length(), MAX_LENGTH));
        for (int i = 0; i < name.length() && out.length() < MAX_LENGTH; i++) {
            char c = name.charAt(i);
            out.append(Character.isISOControl(c) ? '_' : c);
        }
        return out.toString();
    }

    /** Whether the field goes on the wire at all; when not, the message keeps its older layout. */
    static boolean isWritten(String forwardedBy) {
        return forwardedBy != null && !forwardedBy.isEmpty();
    }

    /** Writes the field. The caller writes it last, and only when {@link #isWritten}. */
    static void write(ByteBuf buf, String forwardedBy) {
        ByteBufUtils.writeUTF8String(buf, forwardedBy);
    }

    /** The field when bytes remain, as from a 1.11.0 server; empty for the older layout. */
    static String read(ByteBuf buf) {
        return buf.isReadable() ? ByteBufUtils.readUTF8String(buf) : "";
    }
}
