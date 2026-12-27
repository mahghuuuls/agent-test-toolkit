package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.List;

/**
 * The lines a command said to its asker, as plain text and within bounds, so that a command that
 * talks without end cannot fill the answer file. Written by the network thread for a player and
 * read by the server's, so it is locked.
 */
public final class ReplyLines {

    public static final int MAX_LINES = 200;
    public static final int MAX_LENGTH = 500;

    private final List<String> lines = new ArrayList<String>();
    private int leftOut;
    private boolean closed;

    /** One message; a message of several lines counts as so many. Nothing after {@link #close}. */
    public synchronized void add(String message) {
        if (closed) {
            return;
        }
        for (String line : message.split("\r?\n", -1)) {
            if (lines.size() == MAX_LINES) {
                leftOut++;
            } else {
                lines.add(line.length() <= MAX_LENGTH ? line : line.substring(0, MAX_LENGTH));
            }
        }
    }

    /** The command is over: a line that comes later is not its answer. */
    public synchronized void close() {
        closed = true;
    }

    public synchronized List<String> getLines() {
        return new ArrayList<String>(lines);
    }

    public synchronized int getLeftOut() {
        return leftOut;
    }
}
