package com.mahghuuuls.agenttesttoolkit.client;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The gate of a leave in a real netty pipeline, before a handler with the game's own name. */
class LeaveGateTest {

    private final List<Object> game = new ArrayList<Object>();
    private final EmbeddedChannel channel = new EmbeddedChannel();

    LeaveGateTest() {
        channel.pipeline().addLast(LeaveGate.GAME_HANDLER, new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object message) {
                game.add(message);
            }
        });
    }

    @Test
    @DisplayName("a packet that comes after the leave closed the gate never reaches the game, also when the connection closes")
    void lateBatchIsDropped() {
        channel.writeInbound("before");
        LeaveGate.close(channel);
        channel.writeInbound("time", "chunk");
        channel.close();
        channel.runPendingTasks();
        assertEquals(Arrays.<Object>asList("before"), game);
    }

    @Test
    @DisplayName("a leave given up hands on every packet in its order, then the gate is gone")
    void givenUp() {
        LeaveGate.close(channel);
        LeaveGate.close(channel);
        channel.writeInbound("one", "two");
        LeaveGate.open(channel);
        channel.writeInbound("three");
        assertEquals(Arrays.<Object>asList("one", "two", "three"), game);
        assertNull(channel.pipeline().get(LeaveGate.NAME));
        LeaveGate.open(channel);
        LeaveGate.close(channel);
        channel.writeInbound("four");
        assertEquals(3, game.size(), "a second leave closes it again");
    }

    @Test
    @DisplayName("without the game's handler nothing is put in the pipeline")
    void noGameHandler() {
        EmbeddedChannel other = new EmbeddedChannel();
        LeaveGate.close(other);
        assertNull(other.pipeline().get(LeaveGate.NAME));
    }
}
