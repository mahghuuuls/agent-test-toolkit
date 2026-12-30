package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.walk.WalkRun;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The two messages of an owner's tour. */
class WalkMessagesTest {

    @Test
    @DisplayName("where the tour stands survives the wire, each value in its own field")
    void state() {
        ByteBuf buf = Unpooled.buffer();
        new WalkState("tour", "numpad", WalkRun.Phase.PLACE, 7, 2, 5, "roof", "Is it whole?", "good", 3).toBytes(buf);
        WalkState read = new WalkState();
        read.fromBytes(buf);
        assertTrue(read.isValid());
        assertEquals("tour numpad PLACE 7 2 5 roof Is it whole? good 3", read.getLabel() + " " + read.getKeys() + " "
                + read.getPhase() + " " + read.getStep() + " " + read.getIndex() + " " + read.getCount() + " "
                + read.getName() + " " + read.getText() + " " + read.getAnswer() + " " + read.getNotAnswered());
        assertEquals(0, buf.readableBytes());
    }

    @Test
    @DisplayName("a key survives the wire; one with a bad label is not taken")
    void press() {
        ByteBuf sent = Unpooled.buffer();
        WalkPress press = new WalkPress("tour", 7, WalkRun.Press.WRONG, "words", "file.png", "arrows", true);
        assertTrue(press.isValid());
        press.toBytes(sent);
        ByteBuf kept = sent.copy();
        WalkPress read = new WalkPress();
        read.fromBytes(sent);
        assertEquals(0, sent.readableBytes());
        // Written again it is the same only when every field was read into its own place.
        ByteBuf again = Unpooled.buffer();
        read.toBytes(again);
        assertEquals(kept, again);
        assertFalse(new WalkPress("no label", 1, WalkRun.Press.NEXT, "", "", "arrows", false).isValid());
    }
}
