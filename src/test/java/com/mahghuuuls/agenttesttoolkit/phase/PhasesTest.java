package com.mahghuuuls.agenttesttoolkit.phase;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The numbers, the file and every end of a phase, from tick times the test gives. */
class PhasesTest {

    private static final long MS = 1_000_000L;

    @TempDir
    File directory;
    private long now;
    private long units;
    private long worldTick = 100;
    private final Phases phases = new Phases(() -> now, () -> units);

    @BeforeEach
    void start() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    private RecordContext.Snapshot context() {
        return new RecordContext.Snapshot(RecordContext.SERVER, worldTick);
    }

    private void tick(long nanos, int players) {
        worldTick++;
        now += 50 * MS;
        phases.tick(nanos, players, directory, context());
    }

    private static List<String> ends() {
        List<String> found = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[TICK_TIME]") && line.contains("action=ended")) {
                found.add(line);
            }
        }
        return found;
    }

    private List<String> file(String name) throws IOException {
        return Files.readAllLines(new File(directory, name).toPath(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a stop in another case ends the phase, and its records keep the name it was started with")
    void anyCase() {
        phases.start("Fight", context());
        assertTrue(phases.isRunning("fight"));
        tick(MS, 0);
        phases.stop("fight", directory, context());
        assertTrue(phases.isEmpty());
        assertTrue(ends().get(0).contains("phase=Fight "), ends().get(0));
    }

    @Test
    @DisplayName("one slow tick is named with its time, and the mean alone would hide it")
    void slowTick() throws IOException {
        phases.start("load", context());
        for (int i = 1; i <= 200; i++) {
            if (i == 120) {
                phases.chunkLoaded();
                phases.chunkLoaded();
                phases.chunkDecorated();
            }
            tick(i == 120 ? 310 * MS : 2 * MS, i == 50 ? 3 : 1);
        }
        phases.stop("load", directory, context());
        String record = ends().get(0);
        assertTrue(record.contains(" phase=load ticks=200 seconds=10.00 avgMs=3.54 medianMs=2.00 p95Ms=2.00 p99Ms=2.00"
                + " maxMs=310.00 maxTick=220 over50Ms=1 chunksLoaded=2 chunksDecorated=1 players=3 ownWork=false"
                + " file=phase-load-300.csv"), record);
        List<String> lines = file("phase-load-300.csv");
        assertEquals("tick,ms,chunksLoaded,chunksDecorated", lines.get(0));
        assertEquals(201, lines.size());
        assertEquals("101,2.000,0,0", lines.get(1));
        assertEquals("220,310.000,2,1", lines.get(120));
        assertEquals("221,2.000,0,0", lines.get(121));
        assertTrue(phases.isEmpty());
    }

    @Test
    @DisplayName("phases that overlap have their own numbers, and tell the toolkit's own work")
    void overlap() {
        phases.start("a", context());
        tick(10 * MS, 0);
        units++;
        phases.start("b", context());
        tick(20 * MS, 0);
        phases.stop("a", directory, context());
        tick(30 * MS, 0);
        phases.stop("b", directory, context());
        assertTrue(ends().get(0).contains(" phase=a ticks=2 ") && ends().get(0).contains(" maxMs=20.00 "), ends().get(0));
        assertTrue(ends().get(0).contains(" ownWork=true "));
        assertTrue(ends().get(1).contains(" phase=b ticks=2 ") && ends().get(1).contains(" avgMs=25.00 "), ends().get(1));
        assertTrue(ends().get(1).contains(" ownWork=false "));
    }

    @Test
    @DisplayName("a phase ends at its limit of ticks, with a line for each")
    void limit() throws IOException {
        phases.start("long", context());
        for (int i = 0; i < Phases.MAX_TICKS + 5; i++) {
            tick(MS, 0);
        }
        assertEquals(1, ends().size());
        assertTrue(ends().get(0).contains(" ticks=72000 ") && ends().get(0).contains(" endedBy=limit "), ends().get(0));
        assertEquals(72_001, file("phase-long-72100.csv").size());
        assertFalse(phases.isRunning("long"));
    }

    @Test
    @DisplayName("a server's stop ends every phase; one without a tick has no times")
    void serverStops() {
        phases.start("a", context());
        phases.start("b", context());
        phases.serverStopping(directory, context());
        assertEquals(2, ends().size());
        assertTrue(ends().get(0).contains(" ticks=0 ") && ends().get(0).contains(" endedBy=serverStopping "));
        assertFalse(ends().get(0).contains("maxMs"));
        assertTrue(phases.isEmpty());
    }

    @Test
    @DisplayName("no more than 8 at once")
    void full() {
        for (int i = 0; i < 8; i++) {
            assertFalse(phases.isFull());
            phases.start("p" + i, context());
        }
        assertTrue(phases.isFull());
    }
}
