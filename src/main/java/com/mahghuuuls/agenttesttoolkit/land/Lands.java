package com.mahghuuuls.agenttesttoolkit.land;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The land held and watched by name, and every way one ends, each with its {@code LAND} record.
 *
 * <p>Test state: all of it ends with the session or the server. A hold is watched as a watch is, so
 * land that sleeps although it is held, as when another mod unloads it, is reported too. Server
 * thread only.
 */
public final class Lands {

    /** Failure key for a release of a name nothing has. */
    public static final String KEY_UNKNOWN = "devtool.land.unknown";
    /** Failure key for an area Forge's limits do not allow, or too large to watch. */
    public static final String KEY_LIMIT = "devtool.land.limit";

    /** The most chunks a watch may cover: a mistake in a number must not walk over millions of them. */
    public static final long MAX_WATCHED = 65_536L;

    public static final String REASON_RELEASED = "released";
    public static final String REASON_REPLACED = "replaced";
    public static final String REASON_SESSION_STOPPED = "sessionStopped";
    public static final String REASON_SERVER_STOPPING = "serverStopping";

    /** Starts and stops hearing about unloaded chunks; the game's event bus behind it. */
    public interface Listening {
        void listen(boolean on);
    }

    /** The server's ticks since its start, to tell what ended during a run. */
    public interface Ticks {
        long now();
    }

    /** One held or watched area. */
    private static final class Entry {
        private final String name;
        private final LandArea area;
        private final Ground ground;
        /** Null for a watch. */
        private LandHold hold;
        private long notLoadedAtStart;
        private final Set<Long> unloaded = new HashSet<Long>();

        Entry(String name, LandArea area, Ground ground) {
            this.name = name;
            this.area = area;
            this.ground = ground;
        }

        boolean isAsleep() {
            return !unloaded.isEmpty() || notLoadedAtStart > 0;
        }

        /** A hold's own loading is not a sleep, so it is watched from the moment it is ready. */
        boolean isWatched() {
            return hold == null || hold.isReady();
        }
    }

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<String, Entry>();
    private static Listening listening = on -> { };
    private static Ticks serverTicks = () -> 0L;
    private static Consumer<ServerJob> queue = job -> { };
    /** Areas that are still being given back. */
    private static final List<LandRelease> RELEASES = new ArrayList<LandRelease>();
    /** The server tick at which the last entry of each answer ended; negative when none did. */
    private static long lastAsleepEnd = -1L;
    private static long lastAwakeEnd = -1L;

    private Lands() {
    }

    /** Connects the game, once at mod start. */
    public static void install(Listening bus, Ticks ticks, Consumer<ServerJob> workQueue) {
        queue = workQueue;
        listening = bus;
        serverTicks = ticks;
    }

    /**
     * Starts a hold; one with the same name ends first. The first chunk is loaded here and not in the
     * queue: a dimension just started for this hold has no chunk, and the game stops such a dimension
     * at its next tick.
     *
     * @return the loading, for the work queue and a run that waits for it
     */
    public static LandHold hold(String name, LandArea area, Ground ground, int waitTicks) {
        end(name, REASON_REPLACED);
        final Entry entry = new Entry(name, area, ground);
        entry.hold = new LandHold(area, ground, waitTicks, new LandHold.Listener() {
            @Override
            public void ready(LandHold hold) {
                ToolkitLog.write(record(entry, "ready")
                        .add("chunks", entry.area.chunks())
                        .add("border", entry.area.chunksWithBorder() - entry.area.chunks())
                        .add("generated", hold.getGenerated())
                        .add("ticks", hold.getTicks())
                        .add("slowestTickMs", hold.getSlowestTickMillis()));
            }

            @Override
            public void failed(LandHold hold, String reason) {
                if (ENTRIES.get(entry.name) == entry) {
                    end(entry.name, reason);
                }
            }
        });
        add(entry);
        ToolkitLog.write(record(entry, "started").add("chunks", area.chunks())
                .add("chunksWithBorder", area.chunksWithBorder()));
        try {
            entry.hold.step();
        } catch (RuntimeException e) {
            entry.hold.failed(String.valueOf(e));
        }
        return entry.hold;
    }

    /** Starts a watch; one with the same name ends first. Loads nothing. */
    public static void watch(String name, LandArea area, Ground ground) {
        end(name, REASON_REPLACED);
        Entry entry = new Entry(name, area, ground);
        for (int z = area.minChunkZ(); z <= area.maxChunkZ(); z++) {
            for (int x = area.minChunkX(); x <= area.maxChunkX(); x++) {
                if (!ground.isLoaded(x, z)) {
                    entry.notLoadedAtStart++;
                }
            }
        }
        add(entry);
        ToolkitLog.write(record(entry, "started").add("chunks", area.chunks())
                .add("notLoadedAtStart", entry.notLoadedAtStart));
    }

    private static void add(Entry entry) {
        if (ENTRIES.isEmpty()) {
            listening.listen(true);
        }
        ENTRIES.put(entry.name, entry);
    }

    /** Ends the hold or watch of this name; false when there is none. */
    public static boolean end(String name, String reason) {
        Entry entry = ENTRIES.remove(name);
        if (entry == null) {
            return false;
        }
        if (entry.hold != null) {
            boolean wasReady = entry.hold.isReady();
            entry.hold.released(reason);
            release(entry.ground);
            ToolkitLog.write(record(entry, "released").add("reason", reason).add("wasReady", wasReady));
        }
        if (entry.isWatched()) {
            ToolkitLog.write(record(entry, "watched").add("reason", reason)
                    .add("unloaded", entry.unloaded.size())
                    .add("notLoadedAtStart", entry.notLoadedAtStart)
                    .add("asleep", entry.isAsleep()));
            if (entry.isAsleep()) {
                lastAsleepEnd = serverTicks.now();
            } else {
                lastAwakeEnd = serverTicks.now();
            }
        }
        if (ENTRIES.isEmpty()) {
            listening.listen(false);
        }
        return true;
    }

    private static void release(Ground ground) {
        LandRelease release = new LandRelease(ground);
        RELEASES.removeIf(LandRelease::isOver);
        RELEASES.add(release);
        queue.accept(release);
    }

    /** Gives back at once what ended areas still keep, for a new one that needs the room. */
    public static void finishReleases() {
        for (LandRelease release : RELEASES) {
            release.finish();
        }
        RELEASES.clear();
    }

    public static void endAll(String reason) {
        for (String name : new ArrayList<String>(ENTRIES.keySet())) {
            end(name, reason);
        }
    }

    /** A new server: its ticks count from 0 again, so what ended before says nothing about its runs. */
    public static void serverStarting() {
        ENTRIES.clear();
        RELEASES.clear();
        listening.listen(false);
        lastAsleepEnd = -1L;
        lastAwakeEnd = -1L;
    }

    /** The game unloads this chunk. */
    public static void chunkUnloaded(int dimension, int chunkX, int chunkZ) {
        for (Entry entry : ENTRIES.values()) {
            if (entry.ground.dimension() != dimension || !entry.isWatched() || !entry.area.containsChunk(chunkX, chunkZ)) {
                continue;
            }
            boolean first = entry.unloaded.isEmpty();
            entry.unloaded.add(((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL));
            if (first) {
                ToolkitLog.write(record(entry, "unloaded").add("chunk", chunkX + "," + chunkZ));
            }
        }
    }

    /** Writes every hold and watch; the number of them. */
    public static int list() {
        for (Entry entry : ENTRIES.values()) {
            LogRecord record = record(entry, "listed").add("chunks", entry.area.chunks());
            if (entry.hold != null) {
                record.add("ready", entry.hold.isReady());
            }
            record.add("unloaded", entry.unloaded.size());
            ToolkitLog.write(record);
        }
        return ENTRIES.size();
    }

    /** Whether a hold keeps this chunk, ready or still loading. */
    public static boolean isHeld(int dimension, int chunkX, int chunkZ) {
        for (Entry entry : ENTRIES.values()) {
            if (entry.hold != null && entry.ground.dimension() == dimension && entry.area.containsChunk(chunkX, chunkZ)) {
                return true;
            }
        }
        return false;
    }

    /** The names now held or watched. */
    public static List<String> names() {
        return new ArrayList<String>(ENTRIES.keySet());
    }

    /**
     * Whether land held or watched during the last ticks slept, for the end of a run: true when some
     * did, false when all stayed awake, null when nothing was held or watched. A run that ends its own
     * session has ended its holds before this is asked, so those count too.
     */
    public static Boolean asleepDuring(long lastTicks) {
        long since = serverTicks.now() - lastTicks;
        boolean any = lastAwakeEnd >= 0 && lastAwakeEnd >= since;
        if (lastAsleepEnd >= 0 && lastAsleepEnd >= since) {
            return Boolean.TRUE;
        }
        for (Entry entry : ENTRIES.values()) {
            if (entry.isWatched()) {
                any = true;
                if (entry.isAsleep()) {
                    return Boolean.TRUE;
                }
            }
        }
        return any ? Boolean.FALSE : null;
    }

    private static LogRecord record(Entry entry, String action) {
        LogRecord record = SessionStamp.apply(RecordContext.stamp(LogRecord.of(EventType.LAND), entry.ground.context()));
        return record.add("action", action)
                .add("name", entry.name)
                .add("kind", entry.hold == null ? "watch" : "hold")
                .add("dimension", entry.ground.dimension())
                .add("area", entry.area.toString());
    }
}
