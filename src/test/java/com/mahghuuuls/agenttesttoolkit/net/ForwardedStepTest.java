package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A step sent to another player's client, on the wire and in the server's memory: the lifecycle
 * message's trailing name after its logout byte, the bytes an older client is sent, who forwarded
 * a step remembered until its final answer, and the server's record of a hello.
 */
class ForwardedStepTest {

    private static final UUID TARGET = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @BeforeEach
    @AfterEach
    void reset() {
        ClientCapabilities.resetForTesting();
    }

    private static byte[] bytes(ByteBuf buf) {
        byte[] out = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), out);
        return out;
    }

    /** The bytes a 1.10.0 server writes for a lifecycle step, with or without the logout byte. */
    private static byte[] oldLifecycle(String step, boolean logout) {
        ByteBuf buf = Unpooled.buffer();
        ByteBufUtils.writeUTF8String(buf, step);
        buf.writeInt(0);
        ByteBufUtils.writeUTF8String(buf, "");
        buf.writeLong(42L);
        if (logout) {
            buf.writeBoolean(true);
        }
        return bytes(buf);
    }

    @Test
    @DisplayName("a lifecycle step without a name, or to an older client, is the bytes 1.10.0 wrote")
    void lifecycleOldBytes() {
        ByteBuf plain = Unpooled.buffer();
        new ClientActionRequest("close", 0, "", 42L).toBytes(plain);
        assertArrayEquals(oldLifecycle("close", false), bytes(plain));

        ClientActionRequest toOld = new ClientActionRequest("close", 0, "", 42L).withForwardedBy("Alex");
        toOld.keepForwardedByFor("1.10.0");
        ByteBuf old = Unpooled.buffer();
        toOld.toBytes(old);
        assertArrayEquals(oldLifecycle("close", false), bytes(old), "the name is never sent to a 1.10.0 client");

        ClientActionRequest read = new ClientActionRequest();
        read.fromBytes(Unpooled.wrappedBuffer(oldLifecycle("reconnect", true)));
        assertTrue(read.isLogout());
        assertEquals("", read.getForwardedBy(), "older bytes read as the client's own step");
    }

    @Test
    @DisplayName("a named lifecycle step writes the logout byte, false if need be, then the name")
    void lifecycleWithName() {
        ClientActionRequest named = new ClientActionRequest("respawn", 0, "", 42L).withForwardedBy("Alex");
        named.keepForwardedByFor("1.11.0");
        ByteBuf buf = Unpooled.buffer();
        named.toBytes(buf);
        ByteBuf tail = Unpooled.buffer();
        tail.writeBoolean(false);
        ByteBufUtils.writeUTF8String(tail, "Alex");
        assertArrayEquals(bytes(Unpooled.wrappedBuffer(Unpooled.wrappedBuffer(oldLifecycle("respawn", false)), tail)),
                bytes(buf));
        ClientActionRequest back = new ClientActionRequest();
        back.fromBytes(buf);
        assertFalse(buf.isReadable(), "every byte read");
        assertFalse(back.isLogout());
        assertEquals("Alex", back.getForwardedBy());
        assertTrue(back.isValid());

        ByteBuf withLogout = Unpooled.buffer();
        new ClientActionRequest("reconnect", 5, "abc", 42L, true).withForwardedBy("Alex").toBytes(withLogout);
        ClientActionRequest both = new ClientActionRequest();
        both.fromBytes(withLogout);
        assertTrue(both.isLogout());
        assertEquals("Alex", both.getForwardedBy());
        assertFalse(new ClientActionRequest("close", 0, "", 1L).withForwardedBy("a\nb").isValid(),
                "a name with a control character is dropped by the client");
    }

    private static String forwardedBy(ClientActionReport report) {
        ClientCapabilities.Outstanding answered = ClientCapabilities.settle(TARGET, report);
        return answered == null ? null : answered.forwardedBy;
    }

    @Test
    @DisplayName("who forwarded a step is kept on its outstanding request until its final answer, a hold's started answer included")
    void forwardedUntilFinalAnswer() {
        ClientCapabilities.expectAction(TARGET, "hold", 10L, "tok", "Alex");
        ClientCapabilities.expectAction(TARGET, "use", 12L, "own");
        assertEquals("Alex", forwardedBy(new ClientActionReport("hold", "started", "", "", "", "tok", 10L)));
        assertEquals("Alex", forwardedBy(new ClientActionReport("hold", "done", "", "", "", "tok", 10L)));
        assertNull(forwardedBy(new ClientActionReport("hold", "done", "", "", "", "tok", 10L)),
                "settled by the final answer");
        assertEquals("", forwardedBy(new ClientActionReport("use", "done", "", "", "", "own", 12L)),
                "the client's own step names nobody");

        ClientCapabilities.expect(TARGET, "close", 11L, "server");
        assertEquals("server", forwardedBy(new ClientActionReport("close", "done", "", "", "", "", 11L)));

        // A reconnect's left answer carries no token and its done answer does: both are its.
        ClientCapabilities.expect(TARGET, "reconnect", 13L, "Alex");
        assertEquals("Alex", forwardedBy(new ClientActionReport("reconnect", "left", "", "", "", "", 13L)));
        assertEquals("Alex", forwardedBy(new ClientActionReport("reconnect", "done", "", "", "", "abcd", 13L)));
        assertNull(forwardedBy(new ClientActionReport("reconnect", "done", "", "", "", "abcd", 13L)));
    }

    @Test
    @DisplayName("a logout forgets a forwarded close and the forwarded actions, as it forgets every unanswered step")
    void logoutForgets() {
        ClientCapabilities.expect(TARGET, "close", 20L, "Alex");
        ClientCapabilities.loggedOut(TARGET);
        assertNull(forwardedBy(new ClientActionReport("close", "done", "", "", "", "", 20L)));
    }

    @Test
    @DisplayName("a respawn or close still waiting for its answer keeps a second of its kind from being sent, until answered or stale")
    void stepPending() {
        long now = System.currentTimeMillis();
        ClientCapabilities.expect(TARGET, "respawn", 30L, "");
        assertTrue(ClientCapabilities.isStepPending(TARGET, "respawn", now), "same kind, same tick or later");
        assertFalse(ClientCapabilities.isStepPending(TARGET, "close", now), "another kind is not held back");
        assertFalse(ClientCapabilities.isStepPending(TARGET, "respawn",
                now + ClientCapabilities.PENDING_STEP_MILLIS + 1000L), "an answer lost on the way stops blocking");
        ClientCapabilities.settle(TARGET, new ClientActionReport("respawn", "done", "", "", "", "", 30L));
        assertFalse(ClientCapabilities.isStepPending(TARGET, "respawn", now), "answered");
        ClientCapabilities.expect(TARGET, "quit", 31L, "");
        assertFalse(ClientCapabilities.isStepPending(TARGET, "quit", now), "only respawn and close");
    }

    @Test
    @DisplayName("one key for every answer: token steps by step, tick and token; lifecycle steps by step and tick")
    void answerKey() {
        assertEquals("use@5#t", ClientCapabilities.answerKey("use", 5L, "t"));
        assertEquals("close@5", ClientCapabilities.answerKey("close", 5L, ""));
        assertEquals("reconnect@5", ClientCapabilities.answerKey("reconnect", 5L, "abcd"));
    }

    @Test
    @DisplayName("CLIENT_HELLO names the player, the uuid, the connection, the version and allowActions")
    void helloRecord() {
        ClientCapabilities.connected(TARGET);
        LogRecord record = ClientCapabilities.helloRecord(LogRecord.of(EventType.CLIENT_HELLO), "Bob", TARGET,
                "1.11.0", true);
        Map<String, String> fields = record.getFields();
        assertEquals("Bob", fields.get("player"));
        assertEquals(TARGET.toString(), fields.get("playerUuid"));
        assertTrue(fields.containsKey("connection"));
        assertEquals("1.11.0", fields.get("clientVersion"));
        assertEquals("true", fields.get("allowActions"));
        assertEquals("none", ClientCapabilities.helloRecord(LogRecord.of(EventType.CLIENT_HELLO), "Bob", TARGET,
                "", false).getFields().get("clientVersion"));
    }
}
