package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A picture's options and its measurements on the wire. */
class PictureReportTest {

    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private static PictureReport roundTrip(PictureReport sent) {
        ByteBuf buf = Unpooled.buffer();
        sent.toBytes(buf);
        PictureReport read = new PictureReport();
        read.fromBytes(buf);
        assertEquals(0, buf.readableBytes());
        return read;
    }

    @Test
    @DisplayName("counts, boxes and the hash survive the wire; a colour not looked for is none")
    void report() {
        PictureReport sent = new PictureReport("hud", 9L, 64);
        sent.addColor(0xFF0000, 400, "7,3,26,7");
        sent.addColor(0x00FF00, 0, "");
        sent.setHash(HASH);
        PictureReport read = roundTrip(sent);
        assertTrue(read.isValid());
        assertEquals(400, read.getColor(0xFF0000).count);
        assertEquals("7,3,26,7", read.getColor(0xFF0000).boxGui);
        assertEquals(0, read.getColor(0x00FF00).count);
        assertNull(read.getColor(0x0000FF));
        assertEquals(HASH, read.getHash());
        assertEquals(64, read.getTolerance());
        assertEquals(9L, read.getRequestTick());
        assertTrue(roundTrip(new PictureReport("hud", 9L, 0)).isValid(), "a region outside the picture measures nothing");
    }

    @Test
    @DisplayName("a report with text of the client's own is not valid")
    void invalid() {
        PictureReport hash = new PictureReport("hud", 9L, 0);
        hash.setHash("x");
        assertFalse(hash.isValid());
        PictureReport box = new PictureReport("hud", 9L, 0);
        box.addColor(1, 1, "1,2,3 observed=1");
        assertFalse(box.isValid());
        PictureReport many = new PictureReport("hud", 9L, 0);
        for (int i = 0; i < 9; i++) {
            many.addColor(i, 0, "");
        }
        assertFalse(many.isValid());
        assertFalse(new PictureReport("a b", 9L, 0).isValid());
    }

    @Test
    @DisplayName("a request carries its options after hide, and without any its bytes are as before")
    void requestOptions() {
        PictureOptions options = PictureOptions.parseText("find=#00FF00 region=1,2,3,4");
        for (String hide : new String[] {"", "hud"}) {
            ByteBuf buf = Unpooled.buffer();
            new ScreenshotRequest("a", 5, 9L, hide, options).toBytes(buf);
            ScreenshotRequest read = new ScreenshotRequest();
            read.fromBytes(buf);
            assertEquals(hide, read.getHide());
            assertEquals("find=#00FF00 region=1,2,3,4", read.getOptions());
            assertTrue(read.isValid());

            ByteBuf plain = Unpooled.buffer();
            new ScreenshotRequest("a", 5, 9L, hide, PictureOptions.parseText("")).toBytes(plain);
            ByteBuf before = Unpooled.buffer();
            new ScreenshotRequest("a", 5, 9L, hide).toBytes(before);
            assertEquals(before, plain);
        }
    }

    @Test
    @DisplayName("a burst's files count up from 01 and its clips begin with the plain name")
    void burstNames() {
        ScreenshotRequest request = new ScreenshotRequest("swing", 0, 9L, "");
        assertEquals("swing_01-9.png", request.fileName(1));
        assertEquals("swing_100-9.png", request.fileName(100));
        assertEquals("swing-9", request.baseName());
    }

    @Test
    @DisplayName("only a client of 1.14.0 or later measures")
    void version() {
        assertFalse(ToolkitChannel.measuresPictures(null));
        assertFalse(ToolkitChannel.measuresPictures("1.13.0"));
        assertTrue(ToolkitChannel.measuresPictures("1.14.0"));
    }
}
