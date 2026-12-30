package com.mahghuuuls.agenttesttoolkit.client;

import java.io.IOException;
import java.util.TreeSet;

/**
 * The view distance a test sets, and the player's own that always comes back.
 *
 * <p>The game saves all its settings whenever one changes, so a test's value can reach the player's
 * options file at any time. The player's value is therefore on the disk, in a note of its own, before
 * the game's number changes; a start after a crash finds the note and puts the value back. A number that
 * is not the last one set here was chosen by the player: it stays, and the note goes. Pure.
 */
final class DistanceKeeper {

    /** The game's setting. */
    interface Game {
        int distance();

        void setDistance(int chunks);

        /** Writes the options file; the game says nothing when it cannot. */
        void save();

        /** What the options file says; null when it cannot be read or does not say. */
        Integer savedDistance();
    }

    /** The note on the disk. */
    interface Note {
        void write(String text);

        /** Whether what was written still waits for its file. */
        boolean isWriting();

        /** Null when there is none; throws when there is one that cannot be read now. */
        String read() throws IOException;

        void remove();
    }

    /** What {@link #lookBack} found. */
    enum Left {
        /** No note is left. */
        NOTHING,
        /** The player's value is back in the game; its file may still wait, see {@link #isLeft}. */
        RESTORED,
        /** The note or the options file is held by something: look again later. */
        HELD
    }

    enum Answer {
        /** The game shows this distance now. */
        DONE,
        /** The note is not on the disk yet; ask {@link #poll} again. */
        WAITING,
        /** The note could not be written, so nothing was changed. */
        NOT_KEPT
    }

    /** So often {@link #lookBack} tries a held options file; every try can cost the game's save a line in the log. */
    static final int MAX_LOOKS = 10;

    private final Game game;
    private final Note note;
    /** The player's own value; null while no test value is set or asked. */
    private Integer own;
    /** Every value a test set that the options file may still have: after a crash one of them may be there. */
    private final TreeSet<Integer> tests = new TreeSet<Integer>();
    private Integer last;
    private Integer asked;
    private String written;
    /** A note may be there that no test value of this game goes with. */
    private boolean left = true;
    /** The game has the player's value again, and only its options file does not. */
    private boolean back;
    private int looks;
    /** The player's value that never reached the options file, once that is no longer tried; else null. */
    private Integer unsaved;

    DistanceKeeper(Game game, Note note) {
        this.game = game;
        this.note = note;
    }

    /** Whether {@link #lookBack} is still to be asked: at the game's start, and after a file was held. */
    boolean isLeft() {
        return left;
    }

    /**
     * Whether a test's value of an earlier game may still be set, because its note could not be read
     * yet. False when only the options file misses the player's value.
     */
    boolean isUnread() {
        return left && !back;
    }

    /**
     * Deals with a note that was left: puts the player's value back when the game still has a test's.
     * The note goes only when the options file has the value too, since the game says nothing about a
     * file it could not write.
     */
    Left lookBack() {
        if (back) {
            // Whatever is set now was put back here or chosen by the player since; only the file waits.
            if (save(game.distance())) {
                note.remove();
                tests.clear();
                settled();
            } else if (++looks >= MAX_LOOKS) {
                // The note stays for the next start, unless the player chooses another value before.
                unsaved = Integer.valueOf(game.distance());
                settled();
            }
            return left ? Left.HELD : Left.NOTHING;
        }
        String text;
        try {
            text = note.read();
        } catch (IOException held) {
            return Left.HELD;
        }
        boolean restored = false;
        if (text != null) {
            String[] parts = text.trim().split(" ");
            try {
                int players = Integer.parseInt(parts[0]);
                boolean test = false;
                for (int i = 1; i < parts.length; i++) {
                    int one = Integer.parseInt(parts[i]);
                    tests.add(Integer.valueOf(one));
                    test |= one == game.distance();
                }
                if (test && game.distance() != players) {
                    game.setDistance(players);
                    restored = true;
                }
                // Any other number was chosen by the player since.
                if (parts.length > 1 && game.distance() == players && !save(players)) {
                    waitForFile();
                    return restored ? Left.RESTORED : Left.HELD;
                }
            } catch (NumberFormatException broken) {
                // Not a note of ours: it says nothing.
            }
            tests.clear();
            note.remove();
        }
        settled();
        return restored ? Left.RESTORED : Left.NOTHING;
    }

    private void waitForFile() {
        left = true;
        back = true;
        looks = 0;
    }

    private void settled() {
        left = false;
        back = false;
    }

    /** @return whether the options file has this value now */
    private boolean save(int players) {
        if (!isSaved(players)) {
            game.save();
        }
        return isSaved(players);
    }

    private boolean isSaved(int players) {
        Integer saved = game.savedDistance();
        return saved != null && saved.intValue() == players;
    }

    /** Whether a value asked still waits for the note. */
    boolean isAsked() {
        return asked != null;
    }

    /** Asks for a test's value; not to be called while one waits, nor while an old note {@link #isLeft}. */
    Answer set(int chunks) {
        if (own == null) {
            own = Integer.valueOf(game.distance());
        }
        unsaved = null;
        tests.add(Integer.valueOf(chunks));
        StringBuilder text = new StringBuilder(own.toString());
        for (Integer test : tests) {
            text.append(' ').append(test);
        }
        written = text.toString();
        asked = Integer.valueOf(chunks);
        note.write(written);
        return poll();
    }

    /** What became of the value asked. */
    Answer poll() {
        if (note.isWriting()) {
            return Answer.WAITING;
        }
        if (!isNoted()) {
            asked = null;
            if (last == null) {
                forget();
            }
            return Answer.NOT_KEPT;
        }
        last = asked;
        asked = null;
        game.setDistance(last.intValue());
        return Answer.DONE;
    }

    private boolean isNoted() {
        try {
            String there = note.read();
            return there != null && there.trim().equals(written);
        } catch (IOException held) {
            return false;
        }
    }

    /** The test's value now set; null when none is. */
    Integer testValue() {
        return last;
    }

    /**
     * Whether the player chose another value since a test's was asked, also while the note still waits;
     * theirs stays, nothing is put back any more, and a value that waits is dropped.
     */
    boolean playerChanged() {
        if (unsaved != null && game.distance() != unsaved.intValue()) {
            forget();
        }
        if (own == null || game.distance() == (last == null ? own : last).intValue()) {
            return false;
        }
        forget();
        return true;
    }

    /** Puts the player's own value back. @return whether a test's value was set */
    boolean restore() {
        boolean set = last != null;
        if (set) {
            int players = own.intValue();
            game.setDistance(players);
            if (!save(players)) {
                // The note stays until the file takes it, or for the next start.
                drop();
                waitForFile();
                return true;
            }
        }
        if (own != null) {
            forget();
        }
        return set;
    }

    /**
     * The world goes, and no tick may follow when the game closes: the options file gets the player's
     * value now. The test's value stays set, since the player may only change the dimension.
     */
    void worldGoes() {
        if (last == null || playerChanged()) {
            return;
        }
        game.setDistance(own.intValue());
        game.save();
        game.setDistance(last.intValue());
    }

    /** The value set now is the player's. The note goes only when the options file has it too. */
    private void forget() {
        drop();
        unsaved = null;
        if (!save(game.distance())) {
            waitForFile();
            return;
        }
        tests.clear();
        note.remove();
    }

    private void drop() {
        own = null;
        last = null;
        asked = null;
    }
}
