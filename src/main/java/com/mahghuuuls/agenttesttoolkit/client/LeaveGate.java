package com.mahghuuuls.agenttesttoolkit.client;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Holds back what the connection still delivers once a leave has begun to end. Asking the
 * connection to stop reading does not end it at once: single player's in-process connection hands
 * over one more batch at the server's next write, however long that takes, and a packet handled
 * after the world is gone is an error in the log. So the gate stands in front of the game's own
 * packet handler and keeps what comes.
 *
 * <p>In the pipeline only from the end of a leave until the connection closes, which drops what it
 * kept, or until the leave is given up, which hands it on in order. Both methods run on the
 * connection's own thread, so no packet is between them.
 */
final class LeaveGate extends ChannelInboundHandlerAdapter {

    static final String NAME = "agenttesttoolkit:leave_gate";
    /** The game's name for its own handler, the last of the pipeline. */
    static final String GAME_HANDLER = "packet_handler";

    /** Whole packets, read out of their buffers before this handler, so dropping them leaks nothing. */
    private final Queue<Object> kept = new ArrayDeque<Object>();

    private LeaveGate() {
    }

    /** Nothing that arrives after this reaches the game. */
    static void close(Channel channel) {
        if (channel.pipeline().context(NAME) == null && channel.pipeline().context(GAME_HANDLER) != null) {
            channel.pipeline().addBefore(GAME_HANDLER, NAME, new LeaveGate());
        }
    }

    /** What was kept reaches the game in its order, then the gate is gone. Nothing when it is not there. */
    static void open(Channel channel) {
        ChannelHandlerContext context = channel.pipeline().context(NAME);
        if (context == null) {
            return;
        }
        Queue<Object> kept = ((LeaveGate) context.handler()).kept;
        for (Object message = kept.poll(); message != null; message = kept.poll()) {
            context.fireChannelRead(message);
        }
        channel.pipeline().remove(NAME);
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) {
        kept.add(message);
    }
}
