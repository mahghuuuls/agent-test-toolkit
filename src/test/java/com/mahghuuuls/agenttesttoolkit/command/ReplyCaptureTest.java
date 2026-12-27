package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.inbox.ReplyLines;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.play.server.SPacketChat;
import net.minecraft.network.play.server.SPacketKeepAlive;
import net.minecraft.util.text.TextComponentString;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ReplyCaptureTest {

    @Test
    @DisplayName("every packet goes on as it is and in its order, and chat is read without its colours")
    void onlyLooks() {
        ReplyLines lines = new ReplyLines();
        EmbeddedChannel channel = new EmbeddedChannel(new ReplyCapture.Watching(lines));
        SPacketChat first = new SPacketChat(new TextComponentString("\u00a7aBuilt ").appendText("hut"));
        SPacketKeepAlive other = new SPacketKeepAlive(1L);
        SPacketChat broken = new SPacketChat();
        SPacketChat second = new SPacketChat(new TextComponentString("a\nb"));
        channel.writeOutbound(first, other, broken, second);
        assertSame(first, channel.readOutbound());
        assertSame(other, channel.readOutbound());
        assertSame(broken, channel.readOutbound());
        assertSame(second, channel.readOutbound());
        assertNull(channel.readOutbound());
        assertEquals(Arrays.asList("Built hut", "a", "b"), lines.getLines());
    }
}
