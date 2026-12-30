package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Counts every block of a box by name; chunks that are not loaded are left out and counted as such. */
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
    private long blocks;
    private String fileName;

    public CountJob(BlockBox box, BlockSource source, boolean byState, File directory) {
        super(box, source);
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
        blocks += part.volume();
        if (source.isAllAir(part.chunkX(), part.chunkZ(), part.y1 >> 4)) {
            states.add(source.air(), part.volume());
        } else {
            for (int y = part.y1; y <= part.y2; y++) {
                for (int z = part.z1; z <= part.z2; z++) {
                    for (int x = part.x1; x <= part.x2; x++) {
                        states.add(source.stateAt(x, y, z), 1);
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

    private boolean nextChunk() {
        section = 0;
        return ++chunk < box.chunks();
    }

    @Override
    void addResult(LogRecord record) {
        record.add("blocks", blocks).add("chunksRead", chunksRead).add("chunksSkipped", chunksSkipped)
                .add("complete", chunksSkipped == 0).add("file", fileName);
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
        write(addTimes(record(EventType.BLOCK_COUNT).add("dimension", source.dimension()).add("box", box.toString())
                .add("by", byState ? "state" : "block").add("blocks", blocks).add("kinds", kinds.size())
                .add("chunksRead", chunksRead).add("chunksSkipped", chunksSkipped).add("complete", chunksSkipped == 0)
                .add("firstTick", firstTick).add("lastTick", lastTick))
                .add("file", fileName));
        long left = 0;
        for (int i = 0; i < most.size(); i++) {
            if (i < MAX_KINDS) {
                write(record(EventType.BLOCK_TOTAL).add("block", most.get(i).key).add("count", most.get(i).count));
            } else {
                left += most.get(i).count;
            }
        }
        if (left > 0) {
            write(record(EventType.BLOCK_TOTAL).add("restKinds", most.size() - MAX_KINDS).add("count", left));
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
