package com.mahghuuuls.agenttesttoolkit.phase;

import com.mahghuuuls.agenttesttoolkit.logging.Durations;
import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongSupplier;

/**
 * The phases that run now, by name. Each ends with one {@code TICK_TIME} record and one file: when a
 * step stops it, at its limit of ticks, or when the server stops.
 */
final class Phases {

    static final int MAX_PHASES = 8;
    static final int MAX_TICKS = 72_000;

    static final String ENDED_BY_LIMIT = "limit";
    static final String ENDED_BY_SERVER = "serverStopping";

    private static final class Phase {
        /** As it was started: a stop in another case still ends the phase of this name. */
        final String name;
        final PhaseTicks ticks = new PhaseTicks();
        final long startedNanos;
        final long unitsBefore;

        Phase(String name, long startedNanos, long unitsBefore) {
            this.name = name;
            this.startedNanos = startedNanos;
            this.unitsBefore = unitsBefore;
        }
    }

    /** One phase for a name in any case, since its file's name is the same file on some systems. */
    private final Map<String, Phase> running = new TreeMap<String, Phase>(String.CASE_INSENSITIVE_ORDER);
    private final LongSupplier clock;
    /** How many units of long work the toolkit has done, so a phase can say that it did some itself. */
    private final LongSupplier unitsRun;

    Phases(LongSupplier clock, LongSupplier unitsRun) {
        this.clock = clock;
        this.unitsRun = unitsRun;
    }

    boolean isRunning(String name) {
        return running.containsKey(name);
    }

    boolean isEmpty() {
        return running.isEmpty();
    }

    boolean isFull() {
        return running.size() >= MAX_PHASES;
    }

    void start(String name, RecordContext.Snapshot context) {
        running.put(name, new Phase(name, clock.getAsLong(), unitsRun.getAsLong()));
        ToolkitLog.write(record("started", name, context));
    }

    /** @return the record of the end */
    LogRecord stop(String name, File directory, RecordContext.Snapshot context) {
        return end(running.remove(name), directory, context, null);
    }

    void chunkLoaded() {
        for (Phase phase : running.values()) {
            phase.ticks.chunkLoaded();
        }
    }

    void chunkDecorated() {
        for (Phase phase : running.values()) {
            phase.ticks.chunkDecorated();
        }
    }

    void tick(long nanos, int players, File directory, RecordContext.Snapshot context) {
        List<String> full = new ArrayList<String>();
        for (Map.Entry<String, Phase> entry : running.entrySet()) {
            PhaseTicks ticks = entry.getValue().ticks;
            ticks.tick(context.getWorldTick(), nanos, players);
            if (ticks.times().count() >= MAX_TICKS) {
                full.add(entry.getKey());
            }
        }
        for (String name : full) {
            end(running.remove(name), directory, context, ENDED_BY_LIMIT);
        }
    }

    void serverStopping(File directory, RecordContext.Snapshot context) {
        for (Phase phase : new ArrayList<Phase>(running.values())) {
            end(phase, directory, context, ENDED_BY_SERVER);
        }
        running.clear();
    }

    void clear() {
        running.clear();
    }

    private LogRecord end(Phase phase, File directory, RecordContext.Snapshot context, String endedBy) {
        String name = phase.name;
        PhaseTicks ticks = phase.ticks;
        Durations times = ticks.times();
        LogRecord record = record("ended", name, context).add("ticks", times.count())
                .addDecimal("seconds", (clock.getAsLong() - phase.startedNanos) / 1.0e9);
        if (times.count() > 0) {
            record.addDecimal("avgMs", times.averageMillis())
                    .addDecimal("medianMs", times.percentileMillis(50))
                    .addDecimal("p95Ms", times.percentileMillis(95))
                    .addDecimal("p99Ms", times.percentileMillis(99))
                    .addDecimal("maxMs", times.percentileMillis(100))
                    .add("maxTick", ticks.longestTick())
                    .add("over50Ms", times.over(50));
        }
        record.add("chunksLoaded", ticks.chunksLoaded()).add("chunksDecorated", ticks.chunksDecorated())
                .add("players", ticks.players())
                .add("ownWork", unitsRun.getAsLong() != phase.unitsBefore)
                .add("endedBy", endedBy)
                .add("file", write(name, ticks, directory, context));
        ToolkitLog.write(record);
        return record;
    }

    private static LogRecord record(String action, String name, RecordContext.Snapshot context) {
        return SessionStamp.apply(RecordContext.stamp(LogRecord.of(EventType.TICK_TIME), context))
                .add("action", action).add("phase", name);
    }

    /** @return the file's name, or null when it could not be written: the record's numbers still stand */
    private static String write(String name, PhaseTicks ticks, File directory, RecordContext.Snapshot context) {
        File file = new File(directory, "phase-" + name + "-" + context.getWorldTick() + ".csv");
        try {
            Files.createDirectories(directory.toPath());
            FileKeeper.keep(file, ticks.csv().getBytes(StandardCharsets.UTF_8), "The phase's file could not be written");
            return file.getName();
        } catch (IOException e) {
            ToolkitLog.error("The phase's file could not be written", file.getName() + ": " + e.getMessage());
            return null;
        }
    }
}
