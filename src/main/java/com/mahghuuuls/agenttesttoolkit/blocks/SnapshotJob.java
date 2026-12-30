package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

import java.io.File;
import java.io.IOException;

/** Remembers a box in its file. */
public final class SnapshotJob extends BlockJob {

    private final String name;
    private final String world;
    private final File file;
    private final StateNames names = new StateNames();
    private final short[] numbers;
    private SnapshotFile.Writer writer;

    public SnapshotJob(String name, BlockBox box, BlockSource source, String world, File directory) {
        super(box, source);
        this.name = name;
        this.world = world;
        this.file = SnapshotFile.of(directory, name);
        this.numbers = new short[(int) box.volume()];
    }

    @Override
    boolean work() throws IOException {
        if (writer != null) {
            return writer.write();
        }
        if (!readPart((x, y, z, state) -> numbers[box.index(x, y, z)] = (short) names.numberOf(state, source))
                && !isOver()) {
            writer = new SnapshotFile.Writer(file, new SnapshotFile.Head(world, source.dimension(), box), names.all(), numbers);
        }
        return true;
    }

    @Override
    boolean waits() {
        return writer != null && writer.isComplete();
    }

    @Override
    void finish() {
        write(addTimes(record(EventType.BLOCK_SNAPSHOT).add("action", "saved").add("name", name)
                .add("dimension", source.dimension()).add("box", box.toString()).add("blocks", box.volume())
                .add("states", names.all().size()).add("firstTick", firstTick).add("lastTick", lastTick)
                .add("file", file.getName()).add("bytes", file.length())));
    }

    @Override
    void addResult(LogRecord record) {
        record.add("name", name).add("states", names.all().size()).add("file", file.getName());
    }

    @Override
    String snapshotName() {
        return name;
    }

    @Override
    void abandon() {
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException ignored) {
                // The half file stays under its other name, which nothing reads.
            }
        }
    }
}
