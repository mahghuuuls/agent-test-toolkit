package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Counts the blocks of a box by name, all or those that a filter lets through; chunks that are not loaded
 * are left out and counted as such.
 */
public final class CountJob extends BlockJob {

    /** The most kinds written to the log; the file has all. */
    static final int MAX_KINDS = 128;

    private final boolean byState;
    private final File directory;
    /** One counter for each state object: a name is made once for each, not for every block. */
    private final Totals<Object> states = Totals.byObject();
    private long chunk;
    private int section;
    private long chunksRead;
    private long chunksSkipped;
    /** The blocks let through. */
    private long blocks;
    private long read;
    private String fileName;
    private final CountFilter filter;
    /** So many of the first places let through are written. */
    private final int wanted;
    private final List<Place> places = new ArrayList<Place>();
    /** What the filter says of each state, asked by its name once. */
    private final Map<Object, Boolean> fitting = new IdentityHashMap<Object, Boolean>();
    private int lightUnfinished;

    /** One block let through, as it was when it was counted. */
    private static final class Place {
        private final Object state;
        private final int x;
        private final int y;
        private final int z;
        private final int blockLight;
        private final int skyLight;

        private Place(BlockSource source, Object state, int x, int y, int z) {
            this.state = state;
            this.x = x;
            this.y = y;
            this.z = z;
            blockLight = source.blockLight(x, y, z);
            skyLight = source.skyLight(x, y, z);
        }
    }

    CountJob(BlockBox box, BlockSource source, boolean byState, File directory) {
        this(box, source, byState, directory, CountFilter.ALL, 0);
    }

    /** @param places how many of the first places let through are written too */
    public CountJob(BlockBox box, BlockSource source, boolean byState, File directory, CountFilter filter, int places) {
        super(box, source);
        this.filter = filter;
        this.wanted = places;
        this.byState = byState;
        this.directory = directory;
    }

    /** One part, or one chunk that is not loaded. */
    @Override
    boolean work() {
        BlockBox part = box.part(chunk * box.sectionsHigh() + section);
        if (!source.isLoaded(part.chunkX(), part.chunkZ())) {
            // Unloaded in the middle of its parts: what was read of it stays counted, and it is not complete.
            chunksSkipped++;
            return nextChunk();
        }
        if (firstTick < 0) {
            firstTick = source.worldTick();
        }
        lastTick = source.worldTick();
        if (section == 0 && isLightTold() && !source.isLightFinished(part.chunkX(), part.chunkZ())) {
            lightUnfinished++;
        }
        read += part.volume();
        if (source.isAllAir(part.chunkX(), part.chunkZ(), part.y1 >> 4) && isAirKnown()) {
            if (fits(source.air())) {
                count(source.air(), part.volume());
            }
        } else {
            for (int y = part.y1; y <= part.y2; y++) {
                for (int z = part.z1; z <= part.z2; z++) {
                    for (int x = part.x1; x <= part.x2; x++) {
                        block(source.stateAt(x, y, z), x, y, z);
                    }
                }
            }
        }
        if (++section < box.sectionsHigh()) {
            return true;
        }
        chunksRead++;
        return nextChunk();
    }

    /** Whether some record says a light, and so also how sure it is. */
    private boolean isLightTold() {
        return filter.readsLight() || wanted > 0;
    }

    /** Whether a part of nothing but air needs no look at its single blocks. */
    private boolean isAirKnown() {
        return !fits(source.air()) || !filter.readsLight() && places.size() >= wanted;
    }

    private void block(Object state, int x, int y, int z) {
        if (!fits(state) || filter.readsLight() && !filter.fitsLight(source, x, y, z)) {
            return;
        }
        count(state, 1);
        if (places.size() < wanted) {
            places.add(new Place(source, state, x, y, z));
        }
    }

    private boolean fits(Object state) {
        if (filter.getBlock() == null) {
            return true;
        }
        Boolean known = fitting.get(state);
        if (known == null) {
            known = filter.fitsState(source.nameOf(state));
            fitting.put(state, known);
        }
        return known;
    }

    private void count(Object state, long number) {
        states.add(state, number);
        blocks += number;
    }

    private boolean nextChunk() {
        section = 0;
        return ++chunk < box.chunks();
    }

    @Override
    void addResult(LogRecord record) {
        addFilter(record.add("blocks", blocks)).add("chunksRead", chunksRead).add("chunksSkipped", chunksSkipped)
                .add("complete", chunksSkipped == 0).add("file", fileName);
    }

    /** What was asked, and how sure the light is; nothing for a count of every block. */
    private LogRecord addFilter(LogRecord record) {
        if (filter.getBlock() != null) {
            record.add("block", filter.getBlock().toString());
        }
        addLight(record);
        return filter.isAll() ? record : record.add("blocksRead", read);
    }

    private LogRecord addLight(LogRecord record) {
        filter.addLight(record);
        return isLightTold() ? record.add("lightUnfinished", lightUnfinished) : record;
    }

    @Override
    void finish() throws IOException {
        Totals<String> kinds = new Totals<String>();
        for (Totals.Total<Object> total : states.mostFirst()) {
            String name = source.nameOf(total.key);
            int open = name.indexOf('[');
            kinds.add(byState || open < 0 ? name : name.substring(0, open), total.count);
        }
        List<Totals.Total<String>> most = kinds.mostFirst();
        fileName = writeAll(most).getName();
        write(addTimes(addFilter(record(EventType.BLOCK_COUNT).add("dimension", source.dimension())
                .add("box", box.toString()).add("by", byState ? "state" : "block").add("blocks", blocks)
                .add("kinds", kinds.size()))
                .add("chunksRead", chunksRead).add("chunksSkipped", chunksSkipped).add("complete", chunksSkipped == 0)
                .add("firstTick", firstTick).add("lastTick", lastTick))
                .add("file", fileName));
        long left = 0;
        for (int i = 0; i < most.size(); i++) {
            if (i < MAX_KINDS) {
                write(addLight(record(EventType.BLOCK_TOTAL).add("block", most.get(i).key).add("count", most.get(i).count)));
            } else {
                left += most.get(i).count;
            }
        }
        if (left > 0) {
            write(addLight(record(EventType.BLOCK_TOTAL).add("restKinds", most.size() - MAX_KINDS).add("count", left)));
        }
        for (Place place : places) {
            write(record(EventType.BLOCK_COUNT_PLACE).add("block", source.nameOf(place.state))
                    .addBlockPos("pos", place.x, place.y, place.z)
                    .add("blockLight", place.blockLight).add("skyLight", place.skyLight));
        }
    }

    /** A line for each kind: the count, then the name in quotes, since a state's name has commas. */
    private File writeAll(List<Totals.Total<String>> most) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("could not create " + directory.getPath());
        }
        StringBuilder text = new StringBuilder("count,block\n");
        for (Totals.Total<String> total : most) {
            text.append(total.count).append(",\"").append(total.key).append("\"\n");
        }
        String name = "blocks-" + source.dimension() + "-" + box.x1 + "_" + box.y1 + "_" + box.z1 + "-" + source.worldTick();
        File file = new File(directory, name + ".csv");
        // Two counts from the same corner can end in one tick.
        for (int next = 2; file.exists() || FileKeeper.isWaiting(file); next++) {
            file = new File(directory, name + "-" + next + ".csv");
        }
        FileKeeper.keep(file, text.toString().getBytes(StandardCharsets.UTF_8), "The count's file could not be written");
        return file;
    }
}
