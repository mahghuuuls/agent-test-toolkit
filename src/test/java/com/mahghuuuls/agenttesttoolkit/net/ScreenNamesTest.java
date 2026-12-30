package com.mahghuuuls.agenttesttoolkit.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The open screen's name on the way from the client. */
class ScreenNamesTest {

    private static ScreenshotReport through(ScreenshotReport report) {
        ByteBuf buf = Unpooled.buffer();
        report.toBytes(buf);
        ScreenshotReport read = new ScreenshotReport();
        read.fromBytes(buf);
        assertEquals(0, buf.readableBytes());
        return read;
    }

    @Test
    @DisplayName("a picture's report carries the frame's screen, and reads as before without it")
    void picture() {
        ScreenshotReport plain = new ScreenshotReport("a", 5L, "screenshots/a-5.png", true, 6L);
        assertEquals("", through(plain).getScreen());
        assertTrue(through(plain).isValid());
        ByteBuf without = Unpooled.buffer();
        plain.toBytes(without);
        int length = without.readableBytes();
        plain.withScreen(null);
        ByteBuf same = Unpooled.buffer();
        plain.toBytes(same);
        assertEquals(length, same.readableBytes(), "an older server gets the bytes it knows");
        ScreenshotReport named = through(plain.withScreen("a.Chest"));
        assertEquals("a.Chest", named.getScreen());
        assertEquals("screenshots/a-5.png", named.getFile());
        assertFalse(new ScreenshotReport("a", 5L, "f", true, 6L).withScreen("a b").isValid());
    }

    @Test
    @DisplayName("a picture's report carries the camera's block, also without a screen, and says when it does not")
    void eyes() {
        ScreenshotReport open = through(new ScreenshotReport("a", 5L, "f", true, 6L).withEyes("none", false));
        assertEquals("none", open.getEyesInBlock());
        assertEquals(Boolean.FALSE, open.getViewCovered());
        assertEquals("", open.getScreen());
        ScreenshotReport stone = through(new ScreenshotReport("a", 5L, "f", true, 6L).withScreen("a.Chest")
                .withEyes("minecraft:stone", true));
        assertTrue(stone.isValid());
        assertEquals("a.Chest", stone.getScreen());
        assertEquals(Boolean.TRUE, stone.getViewCovered());
        assertEquals(null, through(new ScreenshotReport("a", 5L, "f", true, 6L)).getViewCovered());
        assertFalse(new ScreenshotReport("a", 5L, "f", true, 6L).withEyes("a\nb", false).isValid());
    }

    @Test
    @DisplayName("an open screen's name is one short word")
    void openScreen() {
        ByteBuf buf = Unpooled.buffer();
        new OpenScreenReport("a.Chest").toBytes(buf);
        OpenScreenReport read = new OpenScreenReport();
        read.fromBytes(buf);
        assertEquals("a.Chest", read.getScreen());
        assertTrue(read.isValid());
        assertFalse(new OpenScreenReport().isValid());
        assertFalse(new OpenScreenReport("a\nb").isValid());
        assertFalse(new OpenScreenReport(new String(new char[129]).replace('\0', 'a')).isValid());
    }
}
