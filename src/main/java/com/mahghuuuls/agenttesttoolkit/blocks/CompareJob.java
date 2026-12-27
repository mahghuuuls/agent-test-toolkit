package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Compares a box with its file: what each changed block was and is. */
public final class CompareJob extends BlockJob {

    /** The most kinds of change written; the rest is counted. */
    static final int MAX_KINDS = 64;

    /** The failure key of every assertion. */
    static final String KEY_ASSERT = "devtool.assert.failed";

    /** What the words of the step ask for beside the name. */
    public static final class Request {
        final BlockFilter from;
        final BlockFilter to;
        final int limit;
        final Integer expect;

        /** Null filters let every change through; a null {@code expect} asks for no answer. */
        public Request(BlockFilter from, BlockFilter to, int limit, Integer expect) {
            this.from = from;
            this.to = to;
            this.limit = limit;
            this.expect = expect;
        }
    }

    private final String name;
    private final Request request;
    private final SnapshotFile.Reader reader;
    private final StateNames names;
    private final Totals<Long> kinds = new Totals<Long>();
    /** The filter's answer for each kind of change: it reads names, and a box can have millions of changes. */
    private final Map<Long, Boolean> passing = new HashMap<Long, Boolean>();
    private final List<int[]> places = new ArrayList<int[]>();
    private boolean fileRead;
    private long changed;
    private long matched;

    private CompareJob(String name, BlockSource source, Request request, SnapshotFile.Reader reader) {
        super(reader.getHead().box, source);
        this.name = name;
        this.request = request;
        this.reader = reader;
        this.names = new StateNames(reader.getNames());
    }

    /** A remembered box with its file open, before its world is looked up. */
    public static final class Opened {
        private final String name;
        private final SnapshotFile.Reader reader;

        private Opened(String name, SnapshotFile.Reader reader) {
            this.name = name;
            this.reader = reader;
        }

        public String getWorld() {
            return reader.getHead().world;
        }

        public int getDimension() {
            return reader.getHead().dimension;
        }

        public BlockBox getBox() {
            return reader.getHead().box;
        }

        /** The request's filters that name no block of this file. */
        public List<BlockFilter> unknownIn(Request request) {
            List<BlockFilter> unknown = new ArrayList<BlockFilter>();
            for (BlockFilter filter : new BlockFilter[] {request.from, request.to}) {
                if (filter != null && reader.getNames().stream().noneMatch(filter::isOf)) {
                    unknown.add(filter);
                }
            }
            return unknown;
        }

        public CompareJob compare(BlockSource source, Request request) {
            return new CompareJob(name, source, request, reader);
        }

        /** For a compare that is refused after the file was opened. */
        public void close() {
            try {
                reader.close();
            } catch (IOException ignored) {
                // Nothing was written.
            }
        }
    }

    /** Null when no box has this name. */
    public static Opened open(String name, File directory, long maxVolume) throws IOException {
        File file = SnapshotFile.of(directory, name);
        return file.isFile() ? new Opened(name, new SnapshotFile.Reader(file, maxVolume)) : null;
    }

    @Override
    boolean work() throws IOException {
        if (!fileRead) {
            if (!reader.read()) {
                fileRead = true;
                reader.close();
            }
            return true;
        }
        return readPart(this::compare);
    }

    private void compare(int x, int y, int z, Object state) {
        int before = reader.getNumbers()[box.index(x, y, z)] & 0xFFFF;
        int now = names.numberOf(state, source);
        if (before == now) {
            return;
        }
        changed++;
        long kind = ((long) before << 32) | now;
        if (!passing.computeIfAbsent(kind, one -> passes(before, now))) {
            return;
        }
        kinds.add(kind, 1);
        matched++;
        if (places.size() < request.limit) {
            places.add(new int[] {x, y, z, before, now});
        }
    }

    private boolean passes(int before, int now) {
        return (request.from == null || request.from.matches(names.name(before)))
                && (request.to == null || request.to.matches(names.name(now)));
    }

    @Override
    void finish() {
        boolean asExpected = request.expect == null || request.expect == matched;
        LogRecord record = record(EventType.BLOCK_COMPARE).add("name", name).add("dimension", source.dimension())
                .add("box", box.toString()).add("compared", box.volume()).add("changed", changed).add("matched", matched);
        if (request.from != null) {
            record.add("from", request.from.toString());
        }
        if (request.to != null) {
            record.add("to", request.to.toString());
        }
        if (request.expect != null) {
            record.add("expected", request.expect.intValue()).add("outcome", asExpected ? "passed" : "failed");
        }
        write(addTimes(record.add("firstTick", firstTick).add("lastTick", lastTick))
                .add("kinds", kinds.size()).add("listed", places.size()));
        List<Totals.Total<Long>> most = kinds.mostFirst();
        long left = 0;
        for (int i = 0; i < most.size(); i++) {
            Totals.Total<Long> total = most.get(i);
            if (i >= MAX_KINDS) {
                left += total.count;
                continue;
            }
            write(change((int) (total.key >> 32), total.key.intValue()).add("line", "kind").add("count", total.count));
        }
        if (left > 0) {
            write(record(EventType.BLOCK_CHANGE).add("name", name).add("line", "rest")
                    .add("kinds", most.size() - MAX_KINDS).add("count", left));
        }
        for (int[] place : places) {
            LogRecord line = change(place[3], place[4]).add("line", "place");
            line.addBlockPos("pos", place[0], place[1], place[2]);
            write(line);
        }
        if (!asExpected) {
            end(KEY_ASSERT, "blocks compare " + name + ": matched=" + matched + " expected=" + request.expect);
        }
    }

    private LogRecord change(int before, int now) {
        return record(EventType.BLOCK_CHANGE).add("name", name).add("from", names.name(before)).add("to", names.name(now));
    }

    @Override
    void addResult(LogRecord record) {
        record.add("name", name).add("changed", changed).add("matched", matched);
    }

    @Override
    String snapshotName() {
        return name;
    }

    @Override
    void abandon() {
        try {
            reader.close();
        } catch (IOException ignored) {
            // Nothing was written.
        }
    }
}
