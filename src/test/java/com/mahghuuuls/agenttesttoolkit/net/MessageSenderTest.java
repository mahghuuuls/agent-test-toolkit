package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.INetHandler;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.fml.common.network.FMLEmbeddedChannel;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.internal.FMLProxyPacket;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleChannelHandlerWrapper;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleIndexedCodec;
import net.minecraftforge.fml.relauncher.Side;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The sender of a message through Forge's own channel, codec and handler, with two connections'
 * threads on one channel, as a server with two clients has it.
 */
class MessageSenderTest {

    /** One connection, known by its number. */
    private static final class Connection implements INetHandler {
        final int number;

        Connection(int number) {
            this.number = number;
        }

        @Override
        public void onDisconnect(ITextComponent reason) {
        }
    }

    /** When set, both threads meet after Forge noted their handlers and before either is handled. */
    private static volatile CyclicBarrier meeting;
    private static final AtomicInteger WRONG_BY_PACKET = new AtomicInteger();
    private static final AtomicInteger WRONG_BY_CONTEXT = new AtomicInteger();
    private static final AtomicInteger HANDLED = new AtomicInteger();

    /** Carries the number of the connection it was sent on. */
    public static final class Numbered implements IMessage {
        int number;

        @Override
        public void fromBytes(ByteBuf buf) {
            number = buf.readInt();
            CyclicBarrier now = meeting;
            if (now != null) {
                try {
                    now.await(10L, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(number);
        }
    }

    private static FMLEmbeddedChannel channel(String name) {
        SimpleIndexedCodec codec = new SimpleIndexedCodec();
        codec.addDiscriminator(0, Numbered.class);
        final FMLEmbeddedChannel channel = NetworkRegistry.INSTANCE.newChannel(null, name, codec).get(Side.SERVER);
        channel.pipeline().addLast(new SimpleChannelHandlerWrapper<Numbered, IMessage>(
                new IMessageHandler<Numbered, IMessage>() {
                    @Override
                    public IMessage onMessage(Numbered message, MessageContext ctx) {
                        HANDLED.incrementAndGet();
                        if (((Connection) MessageSender.handlerOf(channel)).number != message.number) {
                            WRONG_BY_PACKET.incrementAndGet();
                        }
                        if (((Connection) ctx.netHandler).number != message.number) {
                            WRONG_BY_CONTEXT.incrementAndGet();
                        }
                        return null;
                    }
                }, Side.SERVER, Numbered.class));
        WRONG_BY_PACKET.set(0);
        WRONG_BY_CONTEXT.set(0);
        HANDLED.set(0);
        return channel;
    }

    private static void sendFromTwoThreads(final String name, final int each) throws InterruptedException {
        Thread[] threads = new Thread[2];
        for (int i = 0; i < 2; i++) {
            final Connection connection = new Connection(i);
            threads[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    for (int n = 0; n < each; n++) {
                        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
                        data.writeByte(0);
                        data.writeInt(connection.number);
                        FMLProxyPacket packet = new FMLProxyPacket(data, name);
                        packet.setTarget(Side.SERVER);
                        packet.processPacket(connection);
                    }
                }
            });
        }
        for (Thread thread : threads) {
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join(60000L);
        }
    }

    @Test
    @DisplayName("two connections whose messages meet: each names its own connection by the packet, while the message context names the other one for one of them")
    void meeting() throws InterruptedException {
        channel("att_meeting");
        meeting = new CyclicBarrier(2);
        try {
            sendFromTwoThreads("att_meeting", 1);
        } finally {
            meeting = null;
        }
        assertEquals(2, HANDLED.get());
        assertEquals(0, WRONG_BY_PACKET.get());
        assertEquals(1, WRONG_BY_CONTEXT.get(), "Forge's own answer is wrong for one, which is why it is not used");
    }

    @Test
    @DisplayName("10,000 messages of each of two connections at the same time all name their own connection")
    void many() throws InterruptedException {
        channel("att_many");
        sendFromTwoThreads("att_many", 10000);
        assertEquals(20000, HANDLED.get());
        assertEquals(0, WRONG_BY_PACKET.get());
    }

    @Test
    @DisplayName("a thread that reads no packet has no sender, and neither has no channel")
    void unknown() {
        assertNotNull(channel("att_unknown"));
        assertNull(MessageSender.handlerOf(NetworkRegistry.INSTANCE.getChannel("att_unknown", Side.SERVER)));
        assertNull(MessageSender.handlerOf(null));
        assertTrue(HANDLED.get() == 0);
    }
}
