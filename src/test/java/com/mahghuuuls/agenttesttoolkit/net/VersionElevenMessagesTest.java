package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.11.0 wire: the version, the trailing {@code forwardedBy} of the three step messages
 * against the bytes a 1.10.0 server writes, the two log watch messages, and the report fields a
 * 1.10.0 server must not be sent.
 */
class VersionElevenMessagesTest {

    private static byte[] bytes(ByteBuf buf) {
        byte[] out = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), out);
        return out;
    }

    @Test
    @DisplayName("1.11.0 is newer than 1.10.0, and a missing hello is no version")
    void version() {
        assertEquals("1.11.0", ToolkitChannel.versionText(ToolkitChannel.VERSION_1_11_0));
        assertTrue(ToolkitChannel.saidAtLeast("1.11.0", ToolkitChannel.VERSION_1_11_0));
        assertTrue(ToolkitChannel.saidAtLeast("1.12.0", ToolkitChannel.VERSION_1_11_0));
        assertFalse(ToolkitChannel.saidAtLeast("1.10.0", ToolkitChannel.VERSION_1_11_0));
        assertFalse(ToolkitChannel.saidAtLeast("1.9.2", ToolkitChannel.VERSION_1_11_0));
        assertFalse(ToolkitChannel.saidAtLeast(null, ToolkitChannel.VERSION_1_11_0));
    }

    @Test
    @DisplayName("the forwarded name is kept only for a client that said hello with 1.11.0 or later")
    void forwardedByForTarget() {
        assertEquals("Alex", ForwardedBy.forTarget("Alex", "1.11.0"));
        assertEquals("", ForwardedBy.forTarget("Alex", "1.10.0"));
        assertEquals("", ForwardedBy.forTarget("Alex", null));
        assertEquals("", ForwardedBy.forTarget(null, "1.11.0"));
        assertTrue(ForwardedBy.isValid(""));
        assertFalse(ForwardedBy.isValid("a\nb"));
        assertFalse(ForwardedBy.isValid(new String(new char[ForwardedBy.MAX_LENGTH + 1]).replace('\0', 'a')));
    }

    @Test
    @DisplayName("a screen step without a forwarded name has exactly the bytes a 1.10.0 server wrote, and reads them")
    void screenRequestTrailingField() {
        ScreenOptions options = ScreenOptions.parse("click slot 3 shift".split(" "));
        // What a 1.10.0 server writes: the words, the token, the tick, and nothing after.
        ByteBuf old = Unpooled.buffer();
        InputRequest.writeWords(old, options.toWords().toArray(new String[0]));
        ByteBufUtils.writeUTF8String(old, "c0ffee");
        old.writeLong(99L);
        byte[] oldBytes = bytes(old);

        ByteBuf plain = Unpooled.buffer();
        new ScreenRequest(options, "c0ffee", 99L).toBytes(plain);
        assertArrayEquals(oldBytes, bytes(plain), "no field written without a name");

        ScreenRequest read = new ScreenRequest();
        read.fromBytes(Unpooled.wrappedBuffer(oldBytes));
        assertTrue(read.isValid());
        assertEquals("", read.getForwardedBy(), "1.10.0 bytes read as the client's own step");
        assertEquals("click", read.getStep());

        ScreenRequest forwarded = new ScreenRequest(options, "c0ffee", 99L).withForwardedBy("Alex");
        ByteBuf withName = Unpooled.buffer();
        forwarded.toBytes(withName);
        ScreenRequest back = new ScreenRequest();
        back.fromBytes(withName);
        assertFalse(withName.isReadable(), "every byte read");
        assertEquals("Alex", back.getForwardedBy());
        assertEquals(3, back.getOptions().getSlot());

        ScreenRequest toOld = new ScreenRequest(options, "c0ffee", 99L).withForwardedBy("Alex");
        toOld.keepForwardedByFor("1.10.0");
        ByteBuf oldTarget = Unpooled.buffer();
        toOld.toBytes(oldTarget);
        assertArrayEquals(oldBytes, bytes(oldTarget), "a 1.10.0 client is sent the bytes it always read");
    }

    @Test
    @DisplayName("an input step's forwarded name follows its aim, and the bytes a 1.10.0 server wrote read without one")
    void inputRequestTrailingField() {
        InputOptions face = InputOptions.parse("face @e[type=zombie,c=1]".split(" "));
        // What a 1.10.0 server writes: the words, the token, the tick, the aim, and nothing after.
        ByteBuf old = Unpooled.buffer();
        InputRequest.writeWords(old, face.toWords().toArray(new String[0]));
        ByteBufUtils.writeUTF8String(old, "beef");
        old.writeLong(7L);
        old.writeBoolean(true);
        old.writeDouble(1.5);
        old.writeDouble(64.0);
        old.writeDouble(-3.5);
        byte[] oldBytes = bytes(old);

        InputRequest read = new InputRequest();
        ByteBuf in = Unpooled.wrappedBuffer(oldBytes);
        read.fromBytes(in);
        assertFalse(in.isReadable(), "every byte read");
        assertTrue(read.isValid());
        assertEquals("", read.getForwardedBy());
        assertEquals(64.0, read.getAimY());

        ByteBuf plain = Unpooled.buffer();
        new InputRequest(face, "beef", 7L).withAim(1.5, 64.0, -3.5).toBytes(plain);
        assertArrayEquals(oldBytes, bytes(plain), "no field written without a name");

        ByteBuf named = Unpooled.buffer();
        new InputRequest(face, "beef", 7L).withAim(1.5, 64.0, -3.5).withForwardedBy("Steve").toBytes(named);
        InputRequest back = new InputRequest();
        back.fromBytes(named);
        assertFalse(named.isReadable(), "every byte read");
        assertEquals("Steve", back.getForwardedBy());
        assertTrue(back.isAimed());
        assertEquals(-3.5, back.getAimZ());

        InputRequest toOld = new InputRequest(face, "beef", 7L).withAim(1.5, 64.0, -3.5).withForwardedBy("Steve");
        toOld.keepForwardedByFor("1.9.0");
        ByteBuf oldTarget = Unpooled.buffer();
        toOld.toBytes(oldTarget);
        assertArrayEquals(oldBytes, bytes(oldTarget), "an older client is sent the bytes it always read");
    }

    /** A player action as a 1.10.0 server writes it, with the hide only when there is one. */
    private static byte[] oldPlayerAction(String screenshot, String hide) {
        ByteBuf old = Unpooled.buffer();
        ByteBufUtils.writeUTF8String(old, "select");
        old.writeInt(4);
        ByteBufUtils.writeUTF8String(old, "");
        old.writeInt(0);
        old.writeInt(0);
        ByteBufUtils.writeUTF8String(old, screenshot);
        old.writeInt(0);
        ByteBufUtils.writeUTF8String(old, "c0ffee");
        old.writeLong(99L);
        if (!hide.isEmpty()) {
            ByteBufUtils.writeUTF8String(old, hide);
        }
        return bytes(old);
    }

    @Test
    @DisplayName("a player action from a 1.10.0 server reads without a name, with and without its hide")
    void playerActionFromOldServer() {
        PlayerActionRequest read = new PlayerActionRequest();
        ByteBuf in = Unpooled.wrappedBuffer(oldPlayerAction("", ""));
        read.fromBytes(in);
        assertFalse(in.isReadable());
        assertEquals("", read.getForwardedBy());
        assertEquals("", read.getScreenshotHide());
        assertTrue(read.isValid());

        PlayerActionRequest hidden = new PlayerActionRequest();
        ByteBuf withHide = Unpooled.wrappedBuffer(oldPlayerAction("shot", "chat"));
        hidden.fromBytes(withHide);
        assertFalse(withHide.isReadable());
        assertEquals("chat", hidden.getScreenshotHide(), "a hide from a 1.10.0 server");
        assertEquals("", hidden.getForwardedBy(), "and no name after it");
        assertTrue(hidden.isValid());

        ByteBuf plain = Unpooled.buffer();
        new PlayerActionRequest("select", 4, "", 0, "c0ffee", 99L).toBytes(plain);
        assertArrayEquals(oldPlayerAction("", ""), bytes(plain), "no field written without a name");
        ByteBuf withHideNow = Unpooled.buffer();
        new PlayerActionRequest(com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions.parse(
                "select 4 screenshot=shot screenshotHide=chat".split(" ")), "c0ffee", 99L).toBytes(withHideNow);
        assertArrayEquals(oldPlayerAction("shot", "chat"), bytes(withHideNow), "a hide alone is written as before");
    }

    @Test
    @DisplayName("a player action's name comes after its hide, which is written empty when there is none")
    void playerActionWithName() {
        ByteBuf named = Unpooled.buffer();
        new PlayerActionRequest("select", 4, "", 0, "c0ffee", 99L).withForwardedBy("Alex").toBytes(named);
        ByteBuf expected = Unpooled.wrappedBuffer(oldPlayerAction("", ""));
        ByteBuf tail = Unpooled.buffer();
        ByteBufUtils.writeUTF8String(tail, "");
        ByteBufUtils.writeUTF8String(tail, "Alex");
        assertArrayEquals(bytes(Unpooled.wrappedBuffer(expected, tail)), bytes(named), "an empty hide, then the name");
        PlayerActionRequest back = new PlayerActionRequest();
        back.fromBytes(named);
        assertFalse(named.isReadable(), "every byte read");
        assertEquals("", back.getScreenshotHide(), "the empty hide reads as no hide");
        assertEquals("Alex", back.getForwardedBy());
        assertTrue(back.isValid());

        ByteBuf both = Unpooled.buffer();
        new PlayerActionRequest(com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions.parse(
                "select 4 screenshot=shot screenshotHide=chat".split(" ")), "c0ffee", 99L).withForwardedBy("Alex")
                .toBytes(both);
        PlayerActionRequest hideAndName = new PlayerActionRequest();
        hideAndName.fromBytes(both);
        assertFalse(both.isReadable());
        assertEquals("chat", hideAndName.getScreenshotHide(), "a hide followed by a name");
        assertEquals("Alex", hideAndName.getForwardedBy());

        PlayerActionRequest toOld = new PlayerActionRequest("select", 4, "", 0, "c0ffee", 99L).withForwardedBy("Alex");
        toOld.keepForwardedByFor("1.10.0");
        ByteBuf old = Unpooled.buffer();
        toOld.toBytes(old);
        assertArrayEquals(oldPlayerAction("", ""), bytes(old), "an older client is sent the bytes it always read");
    }

    @Test
    @DisplayName("the log watch and its answer survive the wire, and their bounds hold")
    void logWatchMessages() {
        ByteBuf buf = Unpooled.buffer();
        new LogWatchRequest("c0ffee", "Saved screenshot", 200).toBytes(buf);
        LogWatchRequest read = new LogWatchRequest();
        read.fromBytes(buf);
        assertFalse(buf.isReadable());
        assertTrue(read.isValid());
        assertEquals("c0ffee", read.getToken());
        assertEquals("Saved screenshot", read.getText());
        assertEquals(200, read.getDeadlineTicks());
        assertFalse(new LogWatchRequest("c0ffee", "", 200).isValid(), "no text");
        assertFalse(new LogWatchRequest("c0ffee", "a\tb", 200).isValid(), "a control character");
        assertFalse(new LogWatchRequest("c0ffee", "a", 0).isValid());
        assertFalse(new LogWatchRequest("c0ffee", "a", LogWatchRequest.MAX_DEADLINE_TICKS + 1).isValid());
        assertFalse(new LogWatchRequest("not a token", "a", 10).isValid());

        ByteBuf reply = Unpooled.buffer();
        StringBuilder longLine = new StringBuilder();
        for (int i = 0; i < 1200; i++) {
            longLine.append('x');
        }
        new LogWatchReport("c0ffee", longLine.toString(), 12345L).toBytes(reply);
        LogWatchReport report = new LogWatchReport();
        report.fromBytes(reply);
        assertFalse(reply.isReadable());
        assertTrue(report.isValid());
        assertEquals(LogWatchReport.MAX_LINE, report.getLine().length(), "cut before it is sent");
        assertEquals(12345L, report.getClientTick());
        assertEquals("c0ffee", report.getToken());
    }

    @Test
    @DisplayName("a hover's and a fallback's report fields go only to a 1.11.0 server, and are known names")
    void reportFieldsByServerVersion() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("route", "direct");
        fields.put("fallback", "focusLost");
        fields.put("placed", "true");
        fields.put("tooltip", "drawn");
        fields.put("picture", "notAsked");
        fields.put("restored", "true");
        fields.put("parked", "false");
        fields.put("alive", "true");
        assertEquals(fields, ClientActionReport.fieldsFor("1.11.0", fields));
        Map<String, String> toTen = ClientActionReport.fieldsFor("1.10.0", fields);
        assertEquals("direct", toTen.get("route"));
        assertEquals("true", toTen.get("alive"));
        for (String name : ClientActionReport.FIELDS_FROM_1_11_0) {
            assertFalse(toTen.containsKey(name), name);
            assertTrue(ClientActionReport.FIELD_NAMES.contains(name), name);
        }
        assertFalse(ClientActionReport.fieldsFor(null, fields).containsKey("alive"), "before any hello");
        assertTrue(new ClientActionReport("hover", "done", "", "x", "", "c0ffee", 1L).withFields(fields).isValid());
        assertTrue(ClientCapabilities.isTokenStep("hover") && ClientCapabilities.isTokenStep("pointer"),
                "the hover's and pointer's reports are matched by token");
    }
}
