package com.mahghuuuls.agenttesttoolkit.land;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Held and watched land over a fake ground: the plan, the limits, the loading, and every end. */
class LandsTest {

    /** Land that is made when it is asked for. */
    private static final class FakeGround implements Ground {
        final Set<String> loaded = new HashSet<String>();
        final Set<String> onDisk = new HashSet<String>();
        final Set<String> neverDecorated = new HashSet<String>();
        final List<String> kept = new ArrayList<String>();
        boolean letGo;
        String broken;

        @Override
        public boolean loadAndKeep(int x, int z) {
            if (broken != null) {
                throw new IllegalStateException(broken);
            }
            loaded.add(x + "," + z);
            kept.add(x + "," + z);
            return !onDisk.contains(x + "," + z);
        }

        @Override
        public boolean isLoaded(int x, int z) {
            return loaded.contains(x + "," + z);
        }

        @Override
        public boolean isDecorated(int x, int z) {
            return !neverDecorated.contains(x + "," + z);
        }

        @Override
        public void letGo() {
            letGo = true;
            kept.clear();
        }

        @Override
        public boolean letGoOne() {
            if (!kept.isEmpty()) {
                kept.remove(0);
            }
            letGo = kept.isEmpty();
            return !letGo;
        }

        @Override
        public int dimension() {
            return -1;
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.Snapshot.NONE;
        }
    }

    private final List<ServerJob> queued = new ArrayList<ServerJob>();
    private final List<Boolean> listened = new ArrayList<Boolean>();
    private long tick;
    private final FakeGround ground = new FakeGround();
    private final LandArea area = new LandArea(0, 0, 31, 15);

    @BeforeEach
    void start() {
        Lands.serverStarting();
        Lands.install(listened::add, () -> tick, queued::add);
        queued.clear();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        Lands.install(on -> { }, () -> 0L, job -> { });
        Lands.serverStarting();
        ToolkitLog.stopCaptureForTesting();
    }

    private static List<String> records(String action) {
        List<String> found = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[LAND]") && line.contains(" action=" + action + " ")) {
                found.add(line);
            }
        }
        return found;
    }

    /** Runs what the ends put in the queue; whether the ground keeps nothing after it. */
    private boolean givenBack() {
        for (ServerJob job : queued) {
            while (job.step() == ServerJob.Step.MORE) {
            }
        }
        return ground.letGo;
    }

    private static void load(LandHold hold) {
        while (hold.step() == ServerJob.Step.MORE) {
            // One unit after another.
        }
    }

    @Test
    @DisplayName("an area is the chunks its blocks touch, corners in any order, also below zero")
    void areaChunks() {
        LandArea mixed = new LandArea(17, -1, -1, 0);
        assertEquals(-1, mixed.minChunkX());
        assertEquals(1, mixed.maxChunkX());
        assertEquals(-1, mixed.minChunkZ());
        assertEquals(0, mixed.maxChunkZ());
        assertEquals(6, mixed.chunks());
        assertEquals(20, mixed.chunksWithBorder());
        assertEquals("-1,-1..17,0", mixed.toString());
        // A slipped digit keeps its true size.
        assertEquals(3_750_001L * 3_750_001L, new LandArea(-30_000_000, -30_000_000, 30_000_000, 30_000_000).chunks());
    }

    @Test
    @DisplayName("the border list has every chunk once, each inside the area widened by one")
    void borderChunks() {
        Set<String> seen = new HashSet<String>();
        for (long i = 0; i < area.chunksWithBorder(); i++) {
            int[] chunk = area.borderChunk(i);
            assertTrue(chunk[0] >= -1 && chunk[0] <= 2 && chunk[1] >= -1 && chunk[1] <= 1);
            seen.add(chunk[0] + "," + chunk[1]);
        }
        assertEquals(12, seen.size());
    }

    @Test
    @DisplayName("the limit counts whole tickets, and says what is asked, what is free and which setting")
    void limits() {
        // The scale target: 1,024 chunks and their border, with Forge's own numbers.
        LandLimit scale = new LandLimit(new LandArea(0, 0, 511, 511).chunksWithBorder(), 200, 25);
        assertTrue(scale.allows());
        assertEquals(47, scale.tickets());
        LandLimit one = new LandLimit(26, 1, 25);
        assertFalse(one.allows());
        assertTrue(one.describe().contains("asked=26 "));
        assertTrue(one.describe().contains("free=25 "));
        assertTrue(one.describe().contains("maximumTicketCount"));
        assertTrue(new LandLimit(25, 1, 25).allows());
        assertFalse(new LandLimit(1, 0, 25).allows());
        // Forge reads 0 chunks for a ticket as no limit.
        assertTrue(new LandLimit(1156, 1, 0).allows());
        assertEquals(1, new LandLimit(1156, 1, 0).tickets());
    }

    @Test
    @DisplayName("a hold loads the area with its border, counts the new chunks, and says ready once")
    void holdGetsReady() {
        ground.onDisk.add("0,0");
        LandHold hold = Lands.hold("nether", area, ground, 100);
        // The first chunk is loaded at once, so a dimension started for the hold is not stopped again.
        assertEquals(1, ground.kept.size());
        assertFalse(hold.isOver());
        load(hold);
        assertTrue(hold.tickEnded(61_000_000L));
        assertEquals(12, ground.kept.size());
        assertNull(hold.getFailureKey());
        assertEquals(1, records("ready").size());
        String ready = records("ready").get(0);
        assertTrue(ready.contains(" chunks=2 border=10 generated=11 ticks=1 slowestTickMs=61"), ready);
        assertTrue(ready.contains(" dimension=-1 area=0,0..31,15 "), ready);
    }

    @Test
    @DisplayName("a chunk that is never decorated ends the hold at its limit, names it, and lets the land go")
    void timeout() {
        ground.neverDecorated.add("1,0");
        LandHold hold = Lands.hold("a", area, ground, 3);
        load(hold);
        assertFalse(hold.tickEnded(0));
        assertFalse(hold.tickEnded(0));
        assertTrue(hold.tickEnded(0));
        assertEquals("devtool.wait.timeout", hold.getFailureKey());
        assertTrue(hold.getFailureDetail().contains("missing=1 of 2 chunks, first 1,0"), hold.getFailureDetail());
        assertTrue(givenBack());
        assertTrue(records("released").get(0).contains(" reason=timeout"));
        assertTrue(records("ready").isEmpty());
        assertTrue(Lands.names().isEmpty());
    }

    @Test
    @DisplayName("a session's end while the land still loads ends the loading too")
    void endedWhileLoading() {
        LandHold hold = Lands.hold("a", area, ground, 100);
        Lands.endAll(Lands.REASON_SESSION_STOPPED);
        assertTrue(hold.isOver());
        assertEquals("devtool.land.ended", hold.getFailureKey());
        assertTrue(givenBack());
        assertEquals(1, records("released").size());
        // Never ready, so it says nothing about sleep.
        assertTrue(records("watched").isEmpty());
        assertNull(Lands.asleepDuring(1000));
    }

    @Test
    @DisplayName("land that breaks while its first chunk is made ends the hold, says why, and lets the land go")
    void brokenAtOnce() {
        ground.broken = "bad structure";
        LandHold hold = Lands.hold("a", area, ground, 100);
        assertTrue(hold.isOver());
        assertEquals("devtool.land.ended", hold.getFailureKey());
        assertTrue(hold.getFailureDetail().contains("bad structure"));
        assertTrue(records("released").get(0).contains(" reason=failed"));
        assertTrue(ToolkitLog.capturedForTesting().stream()
                .anyMatch(line -> line.contains("[ERROR]") && line.contains("bad structure")));
        assertTrue(givenBack());
    }

    @Test
    @DisplayName("an ended area is given back one chunk for each unit, and the rest at once when that cannot wait")
    void givenBackInParts() {
        load(Lands.hold("a", area, ground, 100));
        int kept = ground.kept.size();
        Lands.end("a", Lands.REASON_RELEASED);
        assertEquals(kept, ground.kept.size());
        ServerJob release = queued.get(0);
        assertEquals(ServerJob.Step.MORE, release.step());
        assertEquals(kept - 1, ground.kept.size());
        assertFalse(release.tickEnded(0));
        Lands.finishReleases();
        assertTrue(ground.letGo);
        assertTrue(release.isOver());
        // The server's stop fails the queue's jobs.
        Ground other = new FakeGround();
        Lands.hold("b", area, other, 100);
        Lands.end("b", Lands.REASON_SERVER_STOPPING);
        queued.get(1).failed("serverStopping");
        assertTrue(((FakeGround) other).letGo);
    }

    @Test
    @DisplayName("the same name again ends the first hold")
    void replaced() {
        Lands.hold("a", area, ground, 100);
        Lands.hold("a", area, new FakeGround(), 100);
        assertTrue(givenBack());
        assertTrue(records("released").get(0).contains(" reason=replaced"));
        assertEquals(1, Lands.names().size());
    }

    @Test
    @DisplayName("a watch tells the first unloaded chunk at once and counts different ones at its end")
    void watch() {
        ground.loaded.add("0,0");
        ground.loaded.add("1,0");
        Lands.watch("w", area, ground);
        assertTrue(ground.kept.isEmpty());
        Lands.chunkUnloaded(0, 0, 0);
        Lands.chunkUnloaded(-1, 2, 0);
        assertTrue(records("unloaded").isEmpty());
        Lands.chunkUnloaded(-1, 1, 0);
        Lands.chunkUnloaded(-1, 1, 0);
        Lands.chunkUnloaded(-1, 0, 0);
        assertEquals(1, records("unloaded").size());
        assertTrue(records("unloaded").get(0).contains(" chunk=1,0"));
        assertTrue(Lands.end("w", Lands.REASON_RELEASED));
        assertTrue(records("watched").get(0).contains(" unloaded=2 notLoadedAtStart=0 asleep=true"));
        assertTrue(records("released").isEmpty());
        assertFalse(Lands.end("w", Lands.REASON_RELEASED));
    }

    @Test
    @DisplayName("land that was not loaded at the start of a watch was not awake")
    void notLoadedAtStart() {
        ground.loaded.add("0,0");
        Lands.watch("w", area, ground);
        Lands.end("w", Lands.REASON_RELEASED);
        assertTrue(records("watched").get(0).contains(" unloaded=0 notLoadedAtStart=1 asleep=true"));
    }

    @Test
    @DisplayName("a ready hold is watched as well; its loading is not a sleep")
    void holdIsWatched() {
        LandHold hold = Lands.hold("a", area, ground, 100);
        Lands.chunkUnloaded(-1, 0, 0);
        load(hold);
        hold.tickEnded(0);
        Lands.end("a", Lands.REASON_RELEASED);
        assertTrue(records("watched").get(0).contains(" unloaded=0 notLoadedAtStart=0 asleep=false"));
    }

    @Test
    @DisplayName("a run's end hears of land that slept in it, also when the run ended the session itself")
    void asleepDuringRun() {
        ground.loaded.add("0,0");
        ground.loaded.add("1,0");
        assertNull(Lands.asleepDuring(100));
        Lands.watch("w", area, ground);
        assertEquals(Boolean.FALSE, Lands.asleepDuring(100));
        Lands.chunkUnloaded(-1, 0, 0);
        assertEquals(Boolean.TRUE, Lands.asleepDuring(100));
        tick = 50;
        Lands.endAll(Lands.REASON_SESSION_STOPPED);
        assertEquals(Boolean.TRUE, Lands.asleepDuring(10));
        // A later run without land of its own says nothing.
        tick = 500;
        assertNull(Lands.asleepDuring(100));
        // Land that stayed awake and ended in the run was watched too.
        Lands.watch("v", area, ground);
        Lands.end("v", Lands.REASON_RELEASED);
        assertEquals(Boolean.FALSE, Lands.asleepDuring(100));
        tick = 700;
        assertNull(Lands.asleepDuring(100));
    }

    @Test
    @DisplayName("unloads are listened to only while land is held or watched")
    void listening() {
        listened.clear();
        Lands.watch("w", area, ground);
        Lands.watch("v", area, ground);
        Lands.end("w", Lands.REASON_RELEASED);
        assertEquals(java.util.Arrays.asList(true), listened);
        Lands.end("v", Lands.REASON_RELEASED);
        assertEquals(java.util.Arrays.asList(true, false), listened);
    }
}
