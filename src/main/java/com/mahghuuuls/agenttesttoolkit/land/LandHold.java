package com.mahghuuuls.agenttesttoolkit.land;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;

/**
 * Loads a held area and its border, one chunk for each unit, and is ready when every chunk of the
 * area is loaded and decorated.
 *
 * <p>Each chunk is kept right after it is loaded and never before: the game loads every kept chunk
 * of a world at once at its next tick, so a kept area that is not loaded yet would stop the server
 * until all of it is made.
 */
public final class LandHold implements ServerJob {

    /** The failure of a hold that was not ready in time; the same key as any other wait. */
    public static final String KEY_TIMEOUT = "devtool.wait.timeout";
    public static final String KEY_ENDED = "devtool.land.ended";
    public static final String REASON_TIMEOUT = "timeout";

    /** Missing chunks named in a failure; the count tells the rest. */
    private static final int NAMED = 8;

    private final LandArea area;
    private final Ground ground;
    private final int waitTicks;
    private final Listener listener;
    private long next;
    private int generated;
    private int ticks;
    private long slowestTickNanos;
    private boolean ready;
    private String failureKey;
    private String failureDetail;

    /** Told how the loading ended, to write the record and to end a hold that failed. */
    interface Listener {
        void ready(LandHold hold);

        void failed(LandHold hold, String reason);
    }

    LandHold(LandArea area, Ground ground, int waitTicks, Listener listener) {
        this.area = area;
        this.ground = ground;
        this.waitTicks = waitTicks;
        this.listener = listener;
    }

    @Override
    public Step step() {
        if (next < area.chunksWithBorder()) {
            int[] chunk = area.borderChunk(next++);
            if (ground.loadAndKeep(chunk[0], chunk[1])) {
                generated++;
            }
        }
        return next < area.chunksWithBorder() ? Step.MORE : Step.REST;
    }

    @Override
    public boolean tickEnded(long tickNanos) {
        ticks++;
        slowestTickNanos = Math.max(slowestTickNanos, tickNanos);
        if (next >= area.chunksWithBorder() && missing(1).isEmpty()) {
            ready = true;
            listener.ready(this);
        } else if (ticks >= waitTicks) {
            timeOut();
        }
        return isOver();
    }

    private void timeOut() {
        end(KEY_TIMEOUT, "land not ready after " + ticks + " ticks, " + missingText(), REASON_TIMEOUT);
    }

    private void end(String key, String detail, String reason) {
        failureKey = key;
        failureDetail = detail;
        // Also when no run waits for the hold: else nobody would learn why the land was let go.
        ToolkitLog.error("Land could not be held", key + " " + detail);
        listener.failed(this, reason);
    }

    @Override
    public void failed(String why) {
        end(KEY_ENDED, why, "failed");
    }

    @Override
    public void cancel(String reason) {
        if (!isOver()) {
            end(KEY_ENDED, reason, reason);
        }
    }

    /** The hold was ended by its release, its session or the server while it still loaded. */
    void released(String reason) {
        if (!isOver()) {
            failureKey = KEY_ENDED;
            failureDetail = reason;
        }
    }

    /** The first chunks of the area not loaded or not decorated, x,z, at most {@code limit}. */
    private String missing(int limit) {
        StringBuilder names = new StringBuilder();
        int found = 0;
        for (int z = area.minChunkZ(); z <= area.maxChunkZ(); z++) {
            for (int x = area.minChunkX(); x <= area.maxChunkX(); x++) {
                if (!ground.isLoaded(x, z) || !ground.isDecorated(x, z)) {
                    names.append(found == 0 ? "" : " ").append(x).append(',').append(z);
                    if (++found >= limit) {
                        return names.toString();
                    }
                }
            }
        }
        return names.toString();
    }

    private long countMissing() {
        long count = 0;
        for (int z = area.minChunkZ(); z <= area.maxChunkZ(); z++) {
            for (int x = area.minChunkX(); x <= area.maxChunkX(); x++) {
                if (!ground.isLoaded(x, z) || !ground.isDecorated(x, z)) {
                    count++;
                }
            }
        }
        return count;
    }

    private String missingText() {
        return "missing=" + countMissing() + " of " + area.chunks() + " chunks, first " + missing(NAMED);
    }

    boolean isReady() {
        return ready;
    }

    int getGenerated() {
        return generated;
    }

    int getTicks() {
        return ticks;
    }

    long getSlowestTickMillis() {
        return slowestTickNanos / 1_000_000L;
    }

    @Override
    public boolean isOver() {
        return ready || failureKey != null;
    }

    @Override
    public String getFailureKey() {
        return failureKey;
    }

    @Override
    public String getFailureDetail() {
        return failureDetail;
    }

    @Override
    public String kind() {
        return "land";
    }

    @Override
    public void describe(LogRecord record) {
        record.add("dimension", ground.dimension());
        record.add("area", area.toString());
        record.add("chunks", area.chunks());
        record.add("loadedWithBorder", next);
        record.add("chunksWithBorder", area.chunksWithBorder());
        if (failureDetail != null) {
            record.add("detail", failureDetail);
        }
    }
}
