package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.work.ServerJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Remembering, comparing, counting and updating boxes over fake blocks, with real files. */
class BlockJobsTest {

    private static final String AIR = "minecraft:air";
    private static final String STONE = "minecraft:stone[variant=stone]";
    private static final String GRANITE = "minecraft:stone[variant=granite]";
    private static final String LAVA = "minecraft:lava[level=0]";

    /** A world that is air where nothing was put; a name is its own state object, as a game's state is. */
    private static final class FakeBlocks implements BlockSource {
        final Map<String, String> put = new HashMap<String, String>();
        final Set<String> unloaded = new HashSet<String>();
        final List<String> updates = new ArrayList<String>();
        long tick = 100;
        /** Stored light by place; no entry is dark for block light and 15 for sky light. */
        final Map<String, Integer> blockLight = new HashMap<String, Integer>();
        final Map<String, Integer> skyLight = new HashMap<String, Integer>();
        final Set<String> lightOpen = new HashSet<String>();
        /** What an update does, for lava that spreads. */
        String spreads;

        void set(int x, int y, int z, String state) {
            put.put(x + "," + y + "," + z, state.intern());
        }

        @Override
        public boolean isLoaded(int chunkX, int chunkZ) {
            return !unloaded.contains(chunkX + "," + chunkZ);
        }

        @Override
        public boolean isAllAir(int chunkX, int chunkZ, int section) {
            for (String at : put.keySet()) {
                String[] xyz = at.split(",");
                if (Integer.parseInt(xyz[0]) >> 4 == chunkX && Integer.parseInt(xyz[2]) >> 4 == chunkZ
                        && Integer.parseInt(xyz[1]) >> 4 == section) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public Object stateAt(int x, int y, int z) {
            assertTrue(isLoaded(x >> 4, z >> 4), "read of land that is not loaded");
            String state = put.get(x + "," + y + "," + z);
            return state == null ? AIR : state;
        }

        @Override
        public Object air() {
            return AIR;
        }

        @Override
        public String nameOf(Object state) {
            return (String) state;
        }

        @Override
        public void update(int x, int y, int z) {
            updates.add(x + "," + y + "," + z);
            if (spreads != null) {
                set(x + 1, y, z, spreads);
            }
        }

        @Override
        public int blockLight(int x, int y, int z) {
            assertTrue(isLoaded(x >> 4, z >> 4), "light of land that is not loaded");
            Integer light = blockLight.get(x + "," + y + "," + z);
            return light == null ? 0 : light;
        }

        @Override
        public int skyLight(int x, int y, int z) {
            Integer light = skyLight.get(x + "," + y + "," + z);
            return light == null ? 15 : light;
        }

        @Override
        public boolean isLightFinished(int chunkX, int chunkZ) {
            return !lightOpen.contains(chunkX + "," + chunkZ);
        }

        @Override
        public int dimension() {
            return 0;
        }

        @Override
        public long worldTick() {
            return tick;
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.Snapshot.NONE;
        }
    }

    @TempDir
    File directory;
    private final FakeBlocks world = new FakeBlocks();
    /** Over a chunk corner and below zero, where a wrong shift shows. */
    private final BlockBox box = new BlockBox(-3, 14, -2, 18, 17, 1);

    @BeforeEach
    void start() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static <J extends ServerJob> J run(J job) {
        int guard = 0;
        do {
            while (job.step() == ServerJob.Step.MORE) {
                assertTrue(++guard < 100_000, "the job never ends");
            }
        } while (!job.tickEnded(0));
        return job;
    }

    private static List<String> lines(String type, String containing) {
        List<String> found = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[" + type + "]") && line.contains(containing)) {
                found.add(line);
            }
        }
        return found;
    }

    private void save() {
        ServerJob job = run(Snapshots.save("s", box, world, "world|1", directory));
        assertNull(job.getFailureKey(), job.getFailureDetail());
    }

    private ServerJob compare(CompareJob.Request request) throws IOException {
        return run(CompareJob.open("s", directory, 1_000_000).compare(world, request));
    }

    private static CompareJob.Request all(int limit) {
        return new CompareJob.Request(null, null, limit, null);
    }

    @Test
    @DisplayName("the parts of a box hold each of its blocks once, and the index is a different number for each")
    void parts() {
        Set<Integer> seen = new HashSet<Integer>();
        for (long i = 0; i < box.parts(); i++) {
            BlockBox part = box.part(i);
            assertEquals(part.x1 >> 4, part.x2 >> 4);
            assertEquals(part.y1 >> 4, part.y2 >> 4);
            assertEquals(part.z1 >> 4, part.z2 >> 4);
            for (int y = part.y1; y <= part.y2; y++) {
                for (int z = part.z1; z <= part.z2; z++) {
                    for (int x = part.x1; x <= part.x2; x++) {
                        assertTrue(seen.add(box.index(x, y, z)));
                    }
                }
            }
        }
        assertEquals(box.volume(), seen.size());
        assertEquals(box.volume() - 1, box.index(box.x2, box.y2, box.z2));
    }

    @Test
    @DisplayName("an unchanged box has no change; three changed blocks are named with their kind and place")
    void changes() throws IOException {
        world.set(0, 15, 0, STONE);
        world.set(17, 16, 1, STONE);
        save();
        compare(all(16));
        assertEquals(1, lines("BLOCK_COMPARE", " compared=" + box.volume() + " changed=0 matched=0 ").size());

        world.set(0, 15, 0, GRANITE);
        world.set(17, 16, 1, GRANITE);
        world.set(-3, 14, -2, LAVA);
        compare(all(16));
        assertEquals(1, lines("BLOCK_COMPARE", " changed=3 matched=3 ").size());
        List<String> kinds = lines("BLOCK_CHANGE", " line=kind ");
        assertEquals(2, kinds.size());
        // Most first.
        assertTrue(kinds.get(0).contains(STONE) && kinds.get(0).contains(GRANITE) && kinds.get(0).contains(" count=2"),
                kinds.get(0));
        assertTrue(kinds.get(1).contains(LAVA) && kinds.get(1).contains(" count=1"), kinds.get(1));
        List<String> places = lines("BLOCK_CHANGE", " line=place ");
        assertEquals(3, places.size());
        assertTrue(places.get(2).endsWith(" posX=17 posY=16 posZ=1"), places.toString());
    }

    @Test
    @DisplayName("a filter counts only its changes, by block or by state, and expect fails the step on another number")
    void filterAndExpect() throws IOException {
        world.set(0, 15, 0, STONE);
        save();
        world.set(0, 15, 0, LAVA);
        world.set(1, 15, 0, LAVA);
        world.set(2, 15, 0, GRANITE);
        BlockFilter air = BlockFilter.parse("air");
        BlockFilter lava = BlockFilter.parse("minecraft:lava");
        ServerJob failed = compare(new CompareJob.Request(air, lava, 16, 0));
        assertEquals("devtool.assert.failed", failed.getFailureKey());
        assertTrue(failed.getFailureDetail().contains("matched=1 expected=0"), failed.getFailureDetail());
        assertEquals(1, lines("BLOCK_COMPARE", " changed=3 matched=1 ").size());
        assertEquals(1, lines("BLOCK_CHANGE", " line=place ").size());
        assertNull(compare(new CompareJob.Request(air, lava, 16, 1)).getFailureKey());
        assertNull(compare(new CompareJob.Request(null, BlockFilter.parse("stone[variant=granite]"), 0, 1)).getFailureKey());
        assertNull(compare(new CompareJob.Request(null, BlockFilter.parse("stone[variant=diorite]"), 0, 0)).getFailureKey());
    }

    @Test
    @DisplayName("the places are cut at the limit and the kinds at 64, with the rest counted")
    void limits() throws IOException {
        save();
        for (int i = 0; i < 70; i++) {
            world.set(-3 + i % 20, 14 + i / 20, 0, "test:block" + i);
        }
        compare(all(5));
        assertEquals(5, lines("BLOCK_CHANGE", " line=place ").size());
        assertEquals(64, lines("BLOCK_CHANGE", " line=kind ").size());
        assertEquals(1, lines("BLOCK_CHANGE", " line=rest kinds=6 count=6").size());
    }

    @Test
    @DisplayName("a chunk that is not loaded fails the step and is never air")
    void notLoaded() throws IOException {
        world.set(0, 15, 0, STONE);
        save();
        world.unloaded.add("1,0");
        assertEquals("1,0", Snapshots.firstChunkMissing(box, world));
        ServerJob compared = compare(all(16));
        assertEquals("devtool.inspect.notLoaded", compared.getFailureKey());
        assertTrue(lines("BLOCK_COMPARE", "").isEmpty());
        ServerJob saved = run(Snapshots.save("t", box, world, "world|1", directory));
        assertEquals("devtool.inspect.notLoaded", saved.getFailureKey());
        assertNull(CompareJob.open("t", directory, 1_000_000));
    }

    @Test
    @DisplayName("the file keeps the world, the dimension and the box, and has no other name while it is written")
    void file() throws IOException {
        save();
        CompareJob.Opened opened = CompareJob.open("s", directory, 1_000_000);
        assertEquals("world|1", opened.getWorld());
        assertEquals(0, opened.getDimension());
        assertEquals(box.toString(), opened.getBox().toString());
        opened.close();
        assertEquals(1, directory.list().length);

        SnapshotJob half = new SnapshotJob("s", box, world, "world|2", directory);
        for (long i = 0; i < box.parts(); i++) {
            half.step();
        }
        // The old file is whole until the new one is.
        CompareJob.Opened whole = CompareJob.open("s", directory, 1_000_000);
        assertEquals("world|1", whole.getWorld());
        whole.close();
        half.cancel("test");
        assertEquals(1, directory.list().length);
        assertTrue(Snapshots.forget("s", directory));
        assertFalse(Snapshots.forget("s", directory));
        assertNull(CompareJob.open("s", directory, 1_000_000));
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    @DisplayName("a snapshot whose file another program holds rests each tick and is saved when it is free")
    void heldFile() throws IOException {
        save();
        SnapshotJob job = new SnapshotJob("s", box, world, "world|2", directory);
        try (java.io.FileInputStream held = new java.io.FileInputStream(SnapshotFile.of(directory, "s"))) {
            for (int tick = 0; tick < 3; tick++) {
                long steps = 0;
                while (job.step() == ServerJob.Step.MORE) {
                    assertTrue(steps++ <= box.parts() + 2, "it goes on trying within one tick");
                }
                assertFalse(job.tickEnded(0L));
            }
        }
        job.step();
        assertTrue(job.tickEnded(0L));
        assertNull(job.getFailureKey(), job.getFailureDetail());
        CompareJob.Opened opened = CompareJob.open("s", directory, 1_000_000);
        assertEquals("world|2", opened.getWorld());
        opened.close();
        assertEquals(1, directory.list().length);
    }

    @Test
    @DisplayName("a file of another format, or no snapshot at all, is refused with the reason")
    void otherFiles() throws IOException {
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(
                new FileOutputStream(SnapshotFile.of(directory, "future"))))) {
            out.writeInt(SnapshotFile.MAGIC);
            out.writeInt(SnapshotFile.FORMAT + 1);
        }
        IOException format = assertThrows(IOException.class, () -> CompareJob.open("future", directory, 1_000_000));
        assertTrue(format.getMessage().contains("format 2"), format.getMessage());
        Files.write(SnapshotFile.of(directory, "text").toPath(), "hello".getBytes("UTF-8"));
        assertThrows(IOException.class, () -> CompareJob.open("text", directory, 1_000_000));
        save();
        assertThrows(IOException.class, () -> CompareJob.open("s", directory, 10));
    }

    @Test
    @DisplayName("a count adds up to every block, by block or by state, and skips land that is not loaded")
    void count() throws IOException {
        world.set(0, 15, 0, STONE);
        world.set(1, 15, 0, GRANITE);
        world.set(2, 15, 0, LAVA);
        run(new CountJob(box, world, false, directory));
        assertEquals(1, lines("BLOCK_COUNT", " blocks=" + box.volume() + " kinds=3 ").size());
        assertEquals(1, lines("BLOCK_COUNT", " chunksSkipped=0 complete=true ").size());
        assertEquals(1, lines("BLOCK_TOTAL", " block=minecraft:stone count=2").size());
        assertEquals(1, lines("BLOCK_TOTAL", " block=minecraft:air count=" + (box.volume() - 3)).size());
        run(new CountJob(box, world, true, directory));
        assertEquals(1, lines("BLOCK_TOTAL", GRANITE).size());

        world.unloaded.add("1,0");
        ServerJob part = run(new CountJob(box, world, false, directory));
        assertNull(part.getFailureKey());
        // 3 x 2 columns of 4 blocks of that chunk are in the box.
        assertEquals(1, lines("BLOCK_COUNT", " blocks=" + (box.volume() - 24) + " ").size());
        assertEquals(1, lines("BLOCK_COUNT", " chunksRead=5 chunksSkipped=1 complete=false ").size());
        String csv = null;
        for (File file : directory.listFiles()) {
            csv = new String(Files.readAllBytes(file.toPath()), "UTF-8");
        }
        assertNotNull(csv);
        assertTrue(csv.startsWith("count,block\n"));
    }

    @Test
    @DisplayName("an update reaches each block found before the first update once, also when they spread")
    void update() {
        for (int i = 0; i < 200; i += 2) {
            world.set(i % 20 - 2, 14 + i / 80, i / 20 % 4 - 2, LAVA);
        }
        int lava = world.put.size();
        world.spreads = LAVA;
        ServerJob job = run(new UpdateJob(BlockFilter.parse("lava"), box, world));
        assertNull(job.getFailureKey(), job.getFailureDetail());
        assertEquals(lava, world.updates.size());
        assertEquals(lava, new HashSet<String>(world.updates).size());
        assertEquals(1, lines("BLOCK_UPDATE", " found=" + lava + " updated=" + lava + " ").size());
    }

    @Test
    @DisplayName("an update needs the land beside the box too, since a block looks at its neighbours")
    void updateNeedsNeighbours() {
        BlockBox atEdge = new BlockBox(0, 10, 0, 15, 10, 15);
        world.unloaded.add("-1,0");
        assertNull(Snapshots.firstChunkMissing(atEdge, world));
        assertEquals("-1,0", UpdateJob.firstChunkMissing(atEdge, world));
    }

    @Test
    @DisplayName("a filter takes a name with or without its mod and properties, and refuses anything else")
    void filters() {
        assertTrue(BlockFilter.parse("Stone").matches(GRANITE));
        assertFalse(BlockFilter.parse("stone").matches("minecraft:stonebrick[variant=stone]"));
        assertFalse(BlockFilter.parse("stone").matches("other:stone"));
        assertTrue(BlockFilter.parse("minecraft:x[b=2,a=1]").matches("minecraft:x[a=1,b=2,c=3]"));
        assertFalse(BlockFilter.parse("minecraft:x[b=2]").matches("minecraft:x[b=22]"));
        assertNull(BlockFilter.parse("stone["));
        assertNull(BlockFilter.parse("stone[variant]"));
        assertNull(BlockFilter.parse("sto ne"));
        assertNull(BlockFilter.parse(""));
    }

    @Test
    @DisplayName("a failed job writes one error record, also when nobody waits for it")
    void failureIsWritten() {
        ServerJob job = Snapshots.save("s", box, world, "world|1", directory);
        world.unloaded.add("0,0");
        run2(job);
        assertEquals("devtool.inspect.notLoaded", job.getFailureKey());
        assertEquals(1, lines("ERROR", "devtool.inspect.notLoaded chunk 0,0").size());
    }

    private static void run2(ServerJob job) {
        for (int i = 0; i < 100 && !job.isOver(); i++) {
            job.step();
            job.tickEnded(0);
        }
    }

    @Test
    @DisplayName("a job is found by its snapshot's name in any case, and a count has none")
    void usedNames() {
        ServerJob job = Snapshots.save("Before", box, world, "world|1", directory);
        assertTrue(Snapshots.uses("before").test(job));
        assertFalse(Snapshots.uses("after").test(job));
        assertFalse(Snapshots.uses("before").test(new CountJob(box, world, false, directory)));
    }

    @Test
    @DisplayName("two counts of one corner in one tick have a file each, and the longest tick is told")
    void twoCounts() {
        CountJob first = new CountJob(box, world, false, directory);
        while (first.step() == ServerJob.Step.MORE) {
        }
        first.tickEnded(61_000_000L);
        run(new CountJob(box, world, true, directory));
        List<String> counts = lines("BLOCK_COUNT", "");
        assertTrue(counts.get(0).contains(" slowestTickMs=61 file=blocks-0--3_14_-2-100.csv"), counts.get(0));
        assertTrue(counts.get(1).contains(" file=blocks-0--3_14_-2-100-2.csv"), counts.get(1));
    }

    @Test
    @DisplayName("a block is not updated when land beside it was unloaded after the start")
    void neighbourUnloaded() {
        world.set(0, 15, 0, LAVA);
        world.set(8, 15, 0, LAVA);
        UpdateJob job = new UpdateJob(BlockFilter.parse("lava"), box, world);
        for (long part = 0; part < box.parts(); part++) {
            job.step();
        }
        assertTrue(world.updates.isEmpty());
        world.unloaded.add("-1,0");
        while (job.step() == ServerJob.Step.MORE) {
        }
        assertEquals(java.util.Collections.singletonList("8,15,0"), world.updates);
    }

    private static CountFilter only(String block, String blockLight, String skyLight) {
        return new CountFilter(block == null ? null : BlockFilter.parse(block),
                blockLight == null ? null : CountFilter.Range.parse(blockLight),
                skyLight == null ? null : CountFilter.Range.parse(skyLight));
    }

    private void count(CountFilter filter, int places) {
        run(new CountJob(box, world, false, directory, filter, places));
    }

    @Test
    @DisplayName("dark lava is counted, and its first places are written in order with both lights")
    void countByLight() {
        world.set(0, 15, 0, LAVA);
        world.set(1, 15, 0, LAVA);
        world.set(17, 16, 1, LAVA);
        world.set(2, 15, 0, STONE);
        world.blockLight.put("1,15,0", 15);
        world.blockLight.put("0,15,0", 7);
        world.skyLight.put("0,15,0", 4);
        world.lightOpen.add("1,0");
        world.lightOpen.add("9,9");
        count(only("minecraft:lava", "0-7", null), 8);
        assertEquals(1, lines("BLOCK_COUNT", " blocks=2 kinds=1 block=minecraft:lava blockLight=0-7 lightUnfinished=1 blocksRead="
                + box.volume()).size());
        assertEquals(1, lines("BLOCK_TOTAL", " block=minecraft:lava count=2 blockLight=0-7 lightUnfinished=1").size());
        List<String> places = lines("BLOCK_COUNT_PLACE", "");
        assertEquals(2, places.size());
        assertTrue(places.get(0).contains("posX=0 posY=15 posZ=0 blockLight=7 skyLight=4"), places.get(0));
        assertTrue(places.get(1).contains("posX=17 posY=16 posZ=1 blockLight=0 skyLight=15"), places.get(1));
    }

    @Test
    @DisplayName("no more places than asked are written, and the count goes on")
    void fewPlaces() {
        for (int x = 0; x < 5; x++) {
            world.set(x, 15, 0, STONE);
        }
        world.lightOpen.add("0,0");
        count(only("minecraft:stone", null, null), 2);
        assertEquals(1, lines("BLOCK_COUNT", " blocks=5 ").size());
        assertEquals(1, lines("BLOCK_COUNT", " lightUnfinished=1 ").size(), "the places say their light");
        assertEquals(2, lines("BLOCK_COUNT_PLACE", "").size());
    }

    @Test
    @DisplayName("air counts by its light too, also in a part that is nothing but air")
    void airByLight() {
        world.blockLight.put("-3,14,-2", 9);
        count(only(null, "9-9", null), 1);
        assertEquals(1, lines("BLOCK_COUNT", " blocks=1 ").size());
        assertEquals(1, lines("BLOCK_COUNT_PLACE", "block=minecraft:air posX=-3 posY=14 posZ=-2").size());
        count(only("minecraft:air", null, "15-15"), 0);
        assertEquals(1, lines("BLOCK_COUNT", " blocks=" + box.volume() + " ").size());
    }

    @Test
    @DisplayName("without a filter the record is what it was before")
    void unfiltered() {
        count(CountFilter.ALL, 0);
        assertEquals(1, lines("BLOCK_COUNT", "").size());
        for (String field : new String[] {"blocksRead", "blockLight", "skyLight", "lightUnfinished"}) {
            assertEquals(0, lines("BLOCK_COUNT", field).size(), field);
        }
        assertTrue(lines("BLOCK_COUNT_PLACE", "").isEmpty());
    }

    @Test
    @DisplayName("a range of light is min-max within 0 to 15")
    void ranges() {
        assertEquals("0-15", String.valueOf(CountFilter.Range.parse("0-15")));
        for (String wrong : new String[] {"7", "0-16", "8-7", "-1-3", "0-", "a-b", "00-7", ""}) {
            assertNull(CountFilter.Range.parse(wrong), wrong);
        }
    }
}
