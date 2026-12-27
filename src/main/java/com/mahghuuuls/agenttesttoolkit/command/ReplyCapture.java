package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.inbox.ReplyLines;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.util.concurrent.Future;
import net.minecraft.command.CommandResultStats;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.SPacketChat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

import java.io.IOException;
import java.util.function.Function;

/**
 * Runs one command and keeps a copy of what it says to its asker, who still gets every line.
 *
 * <p>The server is asked through a sender around it. A player must stay the real player, since many
 * commands need one, so their lines are read on the way out: a handler on their connection looks
 * at each chat packet and hands it on as it is. It is there only while the command runs. The game
 * writes packets on the network thread, so the handler is put in and taken out on that thread too:
 * what was sent before is then gone, and what the command sent has passed.
 */
final class ReplyCapture {

    private static final String HANDLER = "agenttesttoolkit:reply_lines";
    /** The game's own handler, the last of the pipeline: everything it sends passes the one before it. */
    private static final String GAME_HANDLER = "packet_handler";
    /** Far longer than the network thread needs, and short enough for the server to go on without it. */
    private static final long NETWORK_MILLIS = 2000L;

    private ReplyCapture() {
    }

    static <T> T during(ICommandSender asker, ReplyLines lines, Function<ICommandSender, T> command) {
        try {
            if (asker instanceof MinecraftServer) {
                return command.apply(new Listening((MinecraftServer) asker, lines));
            }
            Channel channel = asker instanceof EntityPlayerMP && ((EntityPlayerMP) asker).connection != null
                    ? ((EntityPlayerMP) asker).connection.netManager.channel() : null;
            if (channel == null) {
                return command.apply(asker);
            }
            onNetworkThread(channel, () -> {
                // Fails where the connection has no such handler, and the log then says why there are no replies.
                channel.pipeline().addBefore(GAME_HANDLER, HANDLER, new Watching(lines));
            });
            try {
                return command.apply(asker);
            } finally {
                onNetworkThread(channel, () -> {
                    if (channel.pipeline().context(HANDLER) != null) {
                        channel.pipeline().remove(HANDLER);
                    }
                });
            }
        } finally {
            lines.close();
        }
    }

    private static void onNetworkThread(Channel channel, Runnable step) {
        boolean over = false;
        try {
            Future<?> done = channel.eventLoop().submit(step);
            over = done.await(NETWORK_MILLIS);
            if (done.cause() != null) {
                ToolkitLog.error("Command replies could not be read", String.valueOf(done.cause()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            // A network thread that is shutting down takes no work.
            ToolkitLog.error("Command replies could not be read", String.valueOf(e));
            return;
        }
        if (!over) {
            ToolkitLog.error("Command replies may be incomplete", "the network thread did not answer in time");
        }
    }

    static String text(ITextComponent message) {
        return TextFormatting.getTextWithoutFormattingCodes(message.getUnformattedText());
    }

    /** Looks at the chat packets of one connection and changes, keeps and delays none. */
    static final class Watching extends ChannelOutboundHandlerAdapter {
        private final ReplyLines lines;

        Watching(ReplyLines lines) {
            this.lines = lines;
        }

        @Override
        public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
            try {
                if (message instanceof SPacketChat) {
                    lines.add(text(read((SPacketChat) message)));
                }
            } catch (IOException | RuntimeException e) {
                ToolkitLog.error("A command reply could not be read", String.valueOf(e));
            } finally {
                context.write(message, promise);
            }
        }

        /** The message as the client will read it: a server has no getter for it. */
        private static ITextComponent read(SPacketChat packet) throws IOException {
            ByteBuf bytes = Unpooled.buffer();
            try {
                PacketBuffer buffer = new PacketBuffer(bytes);
                packet.writePacketData(buffer);
                return buffer.readTextComponent();
            } finally {
                bytes.release();
            }
        }
    }

    /** The server, with its rights and its place, that also remembers what it is told. */
    private static final class Listening implements ICommandSender {
        private final MinecraftServer server;
        private final ReplyLines lines;

        Listening(MinecraftServer server, ReplyLines lines) {
            this.server = server;
            this.lines = lines;
        }

        @Override
        public void sendMessage(ITextComponent message) {
            lines.add(text(message));
            server.sendMessage(message);
        }

        @Override
        public String getName() {
            return server.getName();
        }

        @Override
        public ITextComponent getDisplayName() {
            return server.getDisplayName();
        }

        @Override
        public boolean canUseCommand(int level, String command) {
            return server.canUseCommand(level, command);
        }

        @Override
        public BlockPos getPosition() {
            return server.getPosition();
        }

        @Override
        public Vec3d getPositionVector() {
            return server.getPositionVector();
        }

        @Override
        public World getEntityWorld() {
            return server.getEntityWorld();
        }

        @Override
        public Entity getCommandSenderEntity() {
            return server.getCommandSenderEntity();
        }

        @Override
        public boolean sendCommandFeedback() {
            return server.sendCommandFeedback();
        }

        @Override
        public void setCommandStat(CommandResultStats.Type type, int amount) {
            server.setCommandStat(type, amount);
        }

        @Override
        public MinecraftServer getServer() {
            return server;
        }
    }
}
