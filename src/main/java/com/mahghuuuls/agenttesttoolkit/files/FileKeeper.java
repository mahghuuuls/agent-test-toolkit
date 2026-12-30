package com.mahghuuuls.agenttesttoolkit.files;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * Writes the files a program outside the game waits for, and does not lose one because another
 * program had it open for a moment.
 *
 * <p>A file is written beside its target and then renamed, so a reader never sees half of it. On
 * Windows both steps are refused while a scanner, an indexer or the reader itself holds the file.
 * The first try is made at once, in the caller; after a refusal the content waits here and is
 * tried again from the game's ticks, so neither the caller nor the game waits for the other
 * program. After {@link #GIVE_UP_MILLIS} one {@code ERROR} record says which file is missing.
 *
 * <p>Contents for one file are written in the order they were given. A content that only tells the
 * present state, such as a status, replaces one of the same file that is still waiting.
 */
public final class FileKeeper {

    /** How long a refused file is tried again. */
    public static final long GIVE_UP_MILLIS = 10_000L;
    /** Between two tries of one file: five ticks. */
    static final long RETRY_MILLIS = 250L;
    /** How long a stopping server or a closing game waits for its last files, all together. */
    public static final long DRAIN_MILLIS = 2_000L;
    /** What the tries of one tick may take together, so many blocked files cannot slow a tick. */
    private static final long TICK_BUDGET_MILLIS = 5L;
    private static final long DRAIN_STEP_MILLIS = 50L;
    static final String TEMPORARY_SUFFIX = ".tmp";

    /** The disk steps, so a test can refuse them. */
    interface Disk {
        void write(Path file, byte[] bytes) throws IOException;

        OutputStream open(Path file) throws IOException;

        void replace(Path from, Path to) throws IOException;

        void delete(Path file) throws IOException;
    }

    /** Writes a whole file, for content too large to keep in memory. */
    public interface Body {
        void writeTo(OutputStream out) throws IOException;
    }

    private static final Disk REAL = new Disk() {
        @Override
        public void write(Path file, byte[] bytes) throws IOException {
            Files.write(file, bytes);
        }

        @Override
        public OutputStream open(Path file) throws IOException {
            return Files.newOutputStream(file);
        }

        @Override
        public void replace(Path from, Path to) throws IOException {
            try {
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        @Override
        public void delete(Path file) throws IOException {
            Files.deleteIfExists(file);
        }
    };

    private static final FileKeeper GAME = new FileKeeper(REAL, () -> System.nanoTime() / 1_000_000L, millis -> {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    });

    /** One content, or a removal when it has no bytes. */
    private static final class Waiting {
        final byte[] bytes;
        final String title;
        /** Not written while this file waits; null for none. */
        final File named;
        long since;
        /** The temporary file is complete, so only the rename is left. */
        boolean written;

        Waiting(byte[] bytes, String title, long since, File named) {
            this.bytes = bytes;
            this.title = title;
            this.since = since;
            this.named = named;
        }
    }

    private static final class Line {
        final Deque<Waiting> contents = new ArrayDeque<Waiting>();
        long dueAt;
    }

    private final Disk disk;
    private final LongSupplier clock;
    private final LongConsumer sleep;
    private final Map<File, Line> lines = new LinkedHashMap<File, Line>();

    FileKeeper(Disk disk, LongSupplier clock, LongConsumer sleep) {
        this.disk = disk;
        this.clock = clock;
        this.sleep = sleep;
    }

    /**
     * Writes a file of its own, such as an answer: every content given for it is written, in order.
     *
     * @param errorTitle the {@code ERROR} record's message should the file never be written
     */
    public static void keep(File target, byte[] bytes, String errorTitle) {
        GAME.add(target, bytes, errorTitle, false, null);
    }

    /**
     * The same for a file that names another one: it comes only when the other no longer waits, so
     * who reads the name finds the file.
     *
     * @param named the file named in it; null for none
     */
    public static void keepAfter(File target, byte[] bytes, String errorTitle, File named) {
        GAME.add(target, bytes, errorTitle, false, named);
    }

    /** Writes a file that tells the present state, such as a status: one still waiting is replaced. */
    public static void keepLatest(File target, byte[] bytes, String errorTitle) {
        GAME.add(target, bytes, errorTitle, true, null);
    }

    /** Removes a file that tells the present state, and drops a content still waiting for it. */
    public static void remove(File target, String errorTitle) {
        GAME.add(target, null, errorTitle, true, null);
    }

    /** Whether a content still waits for this file, so its name is taken although no file is there. */
    public static boolean isWaiting(File target) {
        return GAME.waits(target);
    }

    /**
     * Writes a file now or not at all, for a caller whose next step depends on it.
     *
     * @throws IOException when the file is not there afterwards as given
     */
    public static void writeNow(File target, byte[] bytes) throws IOException {
        File temporary = temporaryOf(target);
        try {
            REAL.write(temporary.toPath(), bytes);
            REAL.replace(temporary.toPath(), target.toPath());
        } catch (IOException | RuntimeException e) {
            GAME.deleteQuietly(temporary);
            throw e;
        }
    }

    /** One try to put a complete file in its place, for work that comes back each tick by itself. */
    public static void replace(File complete, File target) throws IOException {
        REAL.replace(complete.toPath(), target.toPath());
    }

    /**
     * Writes a file from a thread of the caller's own, which waits here while another program holds
     * the file. Never from a game thread.
     */
    public static void writeWaiting(File target, Body body) throws IOException {
        GAME.waitFor(target, body);
    }

    /** One round of tries for the files that wait. Called from the game's ticks. */
    static void tickGame() {
        GAME.tick();
    }

    /**
     * Registers the last tries of a client: no event tells that the game closes, and an answer may
     * still wait for a blocked file then. The thread runs only while the process ends and touches
     * nothing of the game.
     *
     * <p>The log ends its own work at the same moment, so a record written after the last try may
     * reach nobody: what still waits is named first of all.
     */
    public static void drainWhenTheGameCloses() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            GAME.sayWaiting();
            drainGame();
        }, "Agent Test Toolkit files"));
    }

    /** Names each file that is still held, for a closing game whose log may not last until it is given up. */
    void sayWaiting() {
        List<String[]> waiting = new ArrayList<String[]>();
        synchronized (this) {
            for (Map.Entry<File, Line> line : lines.entrySet()) {
                Waiting first = line.getValue().contents.peek();
                waiting.add(new String[] {first.title, line.getKey().getName()
                        + ": still held by another program while the game closes, so it may "
                        + (first.bytes == null ? "stay" : "be missing")});
            }
        }
        report(waiting);
    }

    /** The last tries of a stopping server or a closing game. */
    public static void drainGame() {
        GAME.drain(DRAIN_MILLIS);
    }

    void add(File target, byte[] bytes, String errorTitle, boolean latest, File named) {
        File file = target.getAbsoluteFile();
        synchronized (this) {
            Waiting content = new Waiting(bytes, errorTitle, clock.getAsLong(),
                    named == null ? null : named.getAbsoluteFile());
            Line line = lines.get(file);
            if (line == null) {
                if (!lines.containsKey(content.named) && attempt(file, content) == null) {
                    return;
                }
                line = new Line();
                line.dueAt = content.since + RETRY_MILLIS;
                lines.put(file, line);
            } else if (latest) {
                line.contents.clear();
            }
            line.contents.add(content);
        }
    }

    synchronized boolean waits(File target) {
        return lines.containsKey(target.getAbsoluteFile());
    }

    void tick() {
        List<String[]> lost;
        synchronized (this) {
            if (lines.isEmpty()) {
                return;
            }
            lost = round(TICK_BUDGET_MILLIS, GIVE_UP_MILLIS);
        }
        report(lost);
    }

    void drain(long millis) {
        long end = clock.getAsLong() + millis;
        while (true) {
            List<String[]> lost;
            boolean last = clock.getAsLong() >= end;
            synchronized (this) {
                for (Line line : lines.values()) {
                    line.dueAt = Long.MIN_VALUE;
                }
                // The last round gives everything up that is still refused, so each lost file is named.
                lost = round(last ? Long.MAX_VALUE : Math.max(1L, end - clock.getAsLong()), last ? 0L : GIVE_UP_MILLIS);
                if (last) {
                    // What waited for a file given up just now has not had its own try.
                    lost.addAll(round(Long.MAX_VALUE, 0L));
                }
                last |= lines.isEmpty();
            }
            report(lost);
            if (last) {
                return;
            }
            sleep.accept(DRAIN_STEP_MILLIS);
        }
    }

    /** Tries every line that is due, longest untried first, until the budget is used. */
    private List<String[]> round(long budgetMillis, long giveUpMillis) {
        List<String[]> lost = new ArrayList<String[]>();
        Map<File, Line> refused = new LinkedHashMap<File, Line>();
        long start = clock.getAsLong();
        Iterator<Map.Entry<File, Line>> it = lines.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<File, Line> entry = it.next();
            long now = clock.getAsLong();
            if (now - start >= budgetMillis) {
                break;
            }
            Line line = entry.getValue();
            if (line.dueAt > now) {
                continue;
            }
            it.remove();
            while (!line.contents.isEmpty()) {
                Waiting content = line.contents.peek();
                if (lines.containsKey(content.named) || refused.containsKey(content.named)) {
                    // Its own ten seconds begin when the named file is written or given up.
                    content.since = now;
                    line.dueAt = now;
                    refused.put(entry.getKey(), line);
                    break;
                }
                String refusal = attempt(entry.getKey(), content);
                if (refusal != null) {
                    if (now - content.since < giveUpMillis) {
                        line.dueAt = now + RETRY_MILLIS;
                        refused.put(entry.getKey(), line);
                        break;
                    }
                    deleteQuietly(temporaryOf(entry.getKey()));
                    lost.add(new String[] {content.title, entry.getKey().getName() + ": " + refusal});
                }
                line.contents.remove();
            }
        }
        // Behind the ones not reached, so no file waits for ever behind the same others.
        lines.putAll(refused);
        return lost;
    }

    /** Outside the lock: a record's readers may ask for a file of their own. */
    private static void report(List<String[]> lost) {
        for (String[] one : lost) {
            ToolkitLog.error(one[0], one[1]);
        }
    }

    /** @return null when done, otherwise why it was refused */
    private String attempt(File target, Waiting content) {
        try {
            if (content.bytes == null) {
                disk.delete(target.toPath());
                return null;
            }
            Path temporary = temporaryOf(target).toPath();
            if (!content.written) {
                disk.write(temporary, content.bytes);
                // Not written again after a refused rename: a program that opens every changed file
                // would open it again and refuse the next rename too.
                content.written = true;
            }
            try {
                disk.replace(temporary, target.toPath());
            } catch (java.nio.file.NoSuchFileException gone) {
                // Something removed the temporary file or the folder: write it anew next time.
                content.written = false;
                throw gone;
            }
            return null;
        } catch (IOException | RuntimeException e) {
            return e.toString();
        }
    }

    void waitFor(File target, Body body) throws IOException {
        File temporary = temporaryOf(target);
        try {
            // Only the opening can be refused for a moment, and the content may be long work: opened
            // once and kept open, so a scanner that meets the new file cannot refuse the body.
            OutputStream[] opened = new OutputStream[1];
            untilTaken(() -> opened[0] = disk.open(temporary.toPath()));
            try (OutputStream out = opened[0]) {
                body.writeTo(out);
            }
            untilTaken(() -> disk.replace(temporary.toPath(), target.toPath()));
        } catch (IOException | RuntimeException | Error e) {
            // Errors too: what a body draws may lack a part of Java, and its file is unfinished.
            deleteQuietly(temporary);
            throw e;
        }
    }

    /** One disk step. */
    private interface Try {
        void run() throws IOException;
    }

    private void untilTaken(Try step) throws IOException {
        long since = clock.getAsLong();
        while (true) {
            try {
                step.run();
                return;
            } catch (IOException refused) {
                if (clock.getAsLong() - since >= GIVE_UP_MILLIS || Thread.currentThread().isInterrupted()) {
                    throw refused;
                }
            }
            sleep.accept(RETRY_MILLIS);
        }
    }

    private void deleteQuietly(File file) {
        try {
            disk.delete(file.toPath());
        } catch (IOException | RuntimeException ignored) {
            // The error that led here already says the file is missing.
        }
    }

    private static File temporaryOf(File target) {
        return new File(target.getPath() + TEMPORARY_SUFFIX);
    }
}
