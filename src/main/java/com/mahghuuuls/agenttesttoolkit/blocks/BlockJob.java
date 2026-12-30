package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;

import java.io.IOException;

/**
 * What every job on a box of blocks shares: its life, its failure, and the reading of the box one
 * part of 16 x 16 x 16 at a time without ever loading a chunk.
 */
abstract class BlockJob implements ServerJob {

    /** Failure key for a chunk of the box that is not loaded; it is never taken for air. */
    static final String KEY_NOT_LOADED = "devtool.inspect.notLoaded";
    static final String KEY_FAILED = "devtool.blocks.failed";

    final BlockBox box;
    final BlockSource source;
    private long nextPart;
    private boolean working = true;
    private boolean over;
    private String failureKey;
    private String failureDetail;
    private int ticks;
    private long slowestTickNanos;
    long firstTick = -1L;
    long lastTick = -1L;

    BlockJob(BlockBox box, BlockSource source) {
        this.box = box;
        this.source = source;
    }

    /** The next piece of work; false when there is none left. */
    abstract boolean work() throws IOException;

    /** Whether what is left cannot go on in this tick, such as a file another program holds. */
    boolean waits() {
        return false;
    }

    /** Writes the records of a job that did all its work; may fail the job. */
    abstract void finish() throws IOException;

    /** Lets go of what a job that ended early still holds. */
    void abandon() {
    }

    /** One block of the box, in a loaded chunk. */
    interface Visitor {
        void visit(int x, int y, int z, Object state);
    }

    /**
     * Reads one part. A part that is all air is told block by block too, from one state, so no visitor
     * needs a second way.
     *
     * @return whether there is another part
     */
    final boolean readPart(Visitor visitor) {
        if (nextPart >= box.parts()) {
            return false;
        }
        BlockBox part = box.part(nextPart++);
        if (!source.isLoaded(part.chunkX(), part.chunkZ())) {
            // Loaded when the job started, and unloaded since.
            fail(KEY_NOT_LOADED, "chunk " + part.chunkX() + "," + part.chunkZ() + " in dimension " + source.dimension());
            return false;
        }
        if (firstTick < 0) {
            firstTick = source.worldTick();
        }
        lastTick = source.worldTick();
        boolean air = source.isAllAir(part.chunkX(), part.chunkZ(), part.y1 >> 4);
        for (int y = part.y1; y <= part.y2; y++) {
            for (int z = part.z1; z <= part.z2; z++) {
                for (int x = part.x1; x <= part.x2; x++) {
                    visitor.visit(x, y, z, air ? source.air() : source.stateAt(x, y, z));
                }
            }
        }
        return nextPart < box.parts();
    }

    /** The first chunk of the box that is not loaded, {@code x,z}; null when all are. */
    static String firstNotLoaded(BlockBox box, BlockSource source) {
        for (int z = box.z1 >> 4; z <= box.z2 >> 4; z++) {
            for (int x = box.x1 >> 4; x <= box.x2 >> 4; x++) {
                if (!source.isLoaded(x, z)) {
                    return x + "," + z;
                }
            }
        }
        return null;
    }

    @Override
    public final Step step() {
        if (working) {
            try {
                working = work() && !over;
            } catch (IOException e) {
                fail(KEY_FAILED, String.valueOf(e.getMessage()));
            }
        }
        return working && !over && !waits() ? Step.MORE : Step.REST;
    }

    @Override
    public final boolean tickEnded(long tickNanos) {
        ticks++;
        slowestTickNanos = Math.max(slowestTickNanos, tickNanos);
        if (!working && !over) {
            try {
                finish();
            } catch (IOException e) {
                fail(KEY_FAILED, String.valueOf(e.getMessage()));
            }
            over = true;
        }
        return over;
    }

    /** How long the work took and the longest server tick with it, before the records are written. */
    final LogRecord addTimes(LogRecord record) {
        return record.add("ticks", ticks).add("slowestTickMs", slowestTickNanos / 1_000_000L);
    }

    /** The remembered box this job reads or writes; null for a job without one. */
    String snapshotName() {
        return null;
    }

    final void fail(String key, String detail) {
        if (!over) {
            // Also when no run waits for the job: else nobody would learn that it ended.
            ToolkitLog.error("Work on blocks failed", key + " " + detail);
            end(key, detail);
        }
    }

    /** Ends the job as failed without a record, for a failure that its own record says. */
    final void end(String key, String detail) {
        over = true;
        working = false;
        failureKey = key;
        failureDetail = detail;
        abandon();
    }

    @Override
    public final void failed(String why) {
        fail(KEY_FAILED, why);
    }

    @Override
    public final void cancel(String reason) {
        fail(KEY_FAILED, reason);
    }

    @Override
    public final boolean isOver() {
        return over;
    }

    @Override
    public final String getFailureKey() {
        return failureKey;
    }

    @Override
    public final String getFailureDetail() {
        return failureDetail;
    }

    @Override
    public final String kind() {
        return "blocks";
    }

    /**
     * The job's numbers for the record of the wait. A run's result file gets that record, but not the
     * job's own, which are written between two commands.
     */
    abstract void addResult(LogRecord record);

    @Override
    public final void describe(LogRecord record) {
        record.add("dimension", source.dimension());
        record.add("box", box.toString());
        if (failureKey == null || firstTick >= 0) {
            addResult(record);
        }
        if (failureDetail != null) {
            record.add("detail", failureDetail);
        }
    }

    final LogRecord record(EventType type) {
        return SessionStamp.apply(RecordContext.stamp(LogRecord.of(type), source.context()));
    }

    static void write(LogRecord record) {
        ToolkitLog.write(record);
    }
}
