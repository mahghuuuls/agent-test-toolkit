package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player's own view distance comes back in every end, and never over their own change. */
class DistanceKeeperTest {

    /** The setting and the options file. */
    private static final class FakeGame implements DistanceKeeper.Game {
        int now;
        int file;
        boolean fileHeld;

        FakeGame(int own) {
            now = own;
            file = own;
        }

        @Override
        public int distance() {
            return now;
        }

        @Override
        public void setDistance(int chunks) {
            now = chunks;
        }

        @Override
        public void save() {
            if (!fileHeld) {
                file = now;
            }
        }

        @Override
        public Integer savedDistance() {
            return file;
        }
    }

    private static final class FakeNote implements DistanceKeeper.Note {
        String text;
        String waiting;
        boolean held;
        boolean lost;
        boolean unreadable;

        @Override
        public void write(String written) {
            if (held) {
                waiting = written;
            } else if (!lost) {
                text = written;
            }
        }

        @Override
        public boolean isWriting() {
            return waiting != null;
        }

        @Override
        public String read() throws IOException {
            if (unreadable) {
                throw new IOException("held");
            }
            return text;
        }

        @Override
        public void remove() {
            text = null;
            waiting = null;
        }
    }

    private final FakeGame game = new FakeGame(12);
    private final FakeNote note = new FakeNote();
    private final DistanceKeeper keeper = new DistanceKeeper(game, note);

    /** The game starts again: its number is what the file says. */
    private boolean restart() {
        game.now = game.file;
        return new DistanceKeeper(game, note).lookBack() == DistanceKeeper.Left.RESTORED;
    }

    @Test
    @DisplayName("a reset puts back the value from before the first of several test values")
    void reset() {
        assertEquals(DistanceKeeper.Answer.DONE, keeper.set(16));
        assertEquals(DistanceKeeper.Answer.DONE, keeper.set(4));
        assertEquals(4, game.now);
        assertEquals("12 4 16", note.text);
        game.save();
        assertTrue(keeper.restore());
        assertEquals(12, game.now);
        assertEquals(12, game.file);
        assertNull(note.text);
        assertFalse(keeper.restore(), "nothing is left to put back");
    }

    @Test
    @DisplayName("after a crash the value comes back, also when the options were saved with an earlier test value")
    void crash() {
        keeper.set(16);
        game.save();
        keeper.set(4);
        assertTrue(restart());
        assertEquals(12, game.now);
        assertEquals(12, game.file);
        assertNull(note.text);
    }

    @Test
    @DisplayName("after a crash without a save nothing is changed, and the note goes")
    void crashUnsaved() {
        keeper.set(16);
        assertFalse(restart());
        assertEquals(12, game.now);
        assertNull(note.text);
        assertFalse(restart(), "no note, nothing to do");
    }

    @Test
    @DisplayName("a value the player set in the menu stays, now and after a restart")
    void playerChanges() {
        keeper.set(16);
        game.now = 9;
        game.save();
        assertTrue(keeper.playerChanged());
        assertFalse(keeper.playerChanged(), "said once");
        assertFalse(keeper.restore());
        assertEquals(9, game.now);
        assertFalse(restart());
        assertEquals(9, game.file);
    }

    @Test
    @DisplayName("a player's change is not overwritten in the moment the world goes, nor by a crash after it")
    void playerChangesThenLeaves() {
        keeper.set(16);
        game.now = 9;
        keeper.worldGoes();
        assertEquals(9, game.now);

        keeper.set(16);
        game.now = 7;
        game.save();
        assertFalse(restart(), "the note names no such test value");
        assertEquals(7, game.now);
    }

    @Test
    @DisplayName("the world goes: the file has the player's value at once, and the test's value goes on in another dimension")
    void worldGoes() {
        keeper.set(16);
        game.save();
        keeper.worldGoes();
        assertEquals(12, game.file);
        assertEquals(16, game.now);
        assertFalse(keeper.playerChanged());
        keeper.restore();
        assertEquals(12, game.now);
    }

    @Test
    @DisplayName("nothing changes before the note is on the disk, nor when it never gets there")
    void noteHeld() {
        note.held = true;
        assertEquals(DistanceKeeper.Answer.WAITING, keeper.set(16));
        assertTrue(keeper.isAsked());
        assertEquals(12, game.now);
        note.text = note.waiting;
        note.waiting = null;
        assertEquals(DistanceKeeper.Answer.DONE, keeper.poll());
        assertEquals(16, game.now);

        assertEquals(DistanceKeeper.Answer.WAITING, keeper.set(8));
        note.waiting = null;
        assertEquals(DistanceKeeper.Answer.NOT_KEPT, keeper.poll());
        assertEquals(16, game.now, "the earlier test value stays");
        assertTrue(keeper.restore());
        assertEquals(12, game.now);
    }

    @Test
    @DisplayName("a player's change while the note still waits stays, and the value that waited is dropped")
    void playerChangesWhileWaiting() {
        note.held = true;
        assertEquals(DistanceKeeper.Answer.WAITING, keeper.set(16));
        game.now = 9;
        assertTrue(keeper.playerChanged());
        assertFalse(keeper.isAsked());
        assertFalse(keeper.restore());
        assertEquals(9, game.now);
        assertNull(note.waiting);
    }

    @Test
    @DisplayName("a note that is held at the start is looked at again until the player's value is back")
    void noteUnreadableAtStart() {
        keeper.set(16);
        game.save();
        game.now = game.file;
        note.unreadable = true;
        DistanceKeeper next = new DistanceKeeper(game, note);
        assertEquals(DistanceKeeper.Left.HELD, next.lookBack());
        assertTrue(next.isLeft());
        assertTrue(next.isUnread(), "a reset cannot say done now");
        assertEquals(16, game.now);
        note.unreadable = false;
        assertEquals(DistanceKeeper.Left.RESTORED, next.lookBack());
        assertFalse(next.isLeft());
        assertEquals(12, game.file);
        assertNull(note.text);
    }

    @Test
    @DisplayName("the note stays until the options file really has the player's value")
    void optionsHeld() {
        keeper.set(16);
        game.save();
        game.fileHeld = true;
        assertTrue(keeper.restore());
        assertEquals(12, game.now);
        assertEquals("12 16", note.text, "or a crash now would keep the 16");
        assertTrue(keeper.isLeft());
        assertEquals(DistanceKeeper.Left.HELD, keeper.lookBack());
        game.fileHeld = false;
        assertEquals(DistanceKeeper.Left.NOTHING, keeper.lookBack(), "it was back already");
        assertEquals(12, game.file);
        assertNull(note.text);

        note.text = "12 16";
        game.now = 16;
        game.file = 16;
        game.fileHeld = true;
        DistanceKeeper next = new DistanceKeeper(game, note);
        assertEquals(DistanceKeeper.Left.RESTORED, next.lookBack(), "told when it happens, not when the file has it");
        assertTrue(next.isLeft());
        assertFalse(next.isUnread());
        assertEquals(12, game.now);
        game.fileHeld = false;
        assertEquals(DistanceKeeper.Left.NOTHING, next.lookBack());
        assertFalse(next.isLeft());
        assertEquals(12, game.file);
        assertNull(note.text);
    }

    @Test
    @DisplayName("while the file waits, a number a test had used is the player's own choice")
    void playerChoosesWhileFileWaits() {
        keeper.set(14);
        keeper.set(16);
        game.save();
        game.fileHeld = true;
        keeper.restore();
        game.now = 14;
        assertEquals(DistanceKeeper.Left.HELD, keeper.lookBack());
        assertEquals(14, game.now);
        game.now = 9;
        game.fileHeld = false;
        assertEquals(DistanceKeeper.Left.NOTHING, keeper.lookBack());
        assertEquals(9, game.now);
        assertEquals(9, game.file);
        assertNull(note.text);
    }

    @Test
    @DisplayName("an options file that is never written is not tried for ever; the note stays for the next start")
    void fileNeverWritten() {
        keeper.set(16);
        game.save();
        game.fileHeld = true;
        keeper.restore();
        int looks = 0;
        while (keeper.isLeft()) {
            keeper.lookBack();
            looks++;
        }
        assertEquals(DistanceKeeper.MAX_LOOKS, looks);
        assertEquals("12 16", note.text);
        game.fileHeld = false;
        assertTrue(restart());
        assertEquals(12, game.file);
    }

    /** Sets 16, and tries to put 12 back until it gives up. */
    private void giveUp() {
        keeper.set(16);
        game.save();
        game.fileHeld = true;
        keeper.restore();
        while (keeper.isLeft()) {
            keeper.lookBack();
        }
        game.fileHeld = false;
    }

    @Test
    @DisplayName("after it gave up, a value the player chooses stays, also one that a test had set")
    void playerChoosesAfterGivingUp() {
        giveUp();
        assertFalse(keeper.playerChanged());
        assertEquals("12 16", note.text);
        game.now = 16;
        assertFalse(keeper.playerChanged(), "no test's value was changed");
        assertNull(note.text);
        game.save();
        restart();
        assertEquals(16, game.now);
    }

    @Test
    @DisplayName("a choice whose own save was held reaches the file later, and never leaves a test's value there")
    void choiceWhileFileHeld() {
        keeper.set(16);
        game.save();
        game.fileHeld = true;
        game.now = 20;
        game.save();
        assertTrue(keeper.playerChanged());
        assertEquals("12 16", note.text, "the file still has the test's value");
        game.fileHeld = false;
        keeper.lookBack();
        assertEquals(20, game.file);
        assertNull(note.text);
    }

    @Test
    @DisplayName("a note that cannot be written, after it gave up, does not leave a test's value in the file")
    void noteFailsAfterGivingUp() {
        giveUp();
        note.lost = true;
        assertEquals(DistanceKeeper.Answer.NOT_KEPT, keeper.set(9));
        restart();
        assertEquals(12, game.now);
    }

    @Test
    @DisplayName("a reset while a note waits, after it gave up, does not leave a test's value in the file")
    void resetWhileNoteWaitsAfterGivingUp() {
        giveUp();
        note.held = true;
        assertEquals(DistanceKeeper.Answer.WAITING, keeper.set(9));
        keeper.restore();
        restart();
        assertEquals(12, game.now);
    }

    @Test
    @DisplayName("a test after it gave up still knows what the options file may have")
    void testAfterGivingUp() {
        giveUp();
        assertEquals(DistanceKeeper.Answer.DONE, keeper.set(9));
        assertEquals("12 9 16", note.text);
        game.now = game.file;
        assertTrue(restart());
        assertEquals(12, game.now);
    }

    @Test
    @DisplayName("a close with a test value that is the player's own is no crash")
    void sameAsOwn() {
        keeper.set(16);
        keeper.set(12);
        keeper.worldGoes();
        assertFalse(restart());
        assertEquals(12, game.now);
        assertNull(note.text);
    }

    @Test
    @DisplayName("a reset while the first value still waits leaves everything as it was")
    void resetWhileWaiting() {
        note.held = true;
        keeper.set(16);
        assertFalse(keeper.restore());
        assertFalse(keeper.isAsked());
        assertEquals(12, game.now);
        assertNull(note.waiting);
    }

    @Test
    @DisplayName("a note that is not one is removed and changes nothing")
    void broken() {
        for (String text : new String[] {"", "x 12", "x", "12"}) {
            note.text = text;
            assertFalse(restart(), text);
            assertEquals(12, game.now);
            assertNull(note.text);
        }
    }
}
