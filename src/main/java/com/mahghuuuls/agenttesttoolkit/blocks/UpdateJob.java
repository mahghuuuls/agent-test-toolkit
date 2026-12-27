package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Finds every block of one kind in a box, then gives each one update.
 *
 * <p>Found first and updated after, so lava that starts to flow in the middle is not found again and
 * updated twice. A found block that is another one when its turn comes is left out.
 */
public final class UpdateJob extends BlockJob {

    /** Updates of one unit: one can set off a chain, so far fewer than the blocks a unit reads. */
    private static final int UNIT = 64;

    private final BlockFilter filter;
    private int[] found = new int[256];
    private int count;
    private boolean searched;
    private int next;
    private int updated;
    /** The filter's answer for each state object: it reads a name, and a box has millions of blocks. */
    private final Map<Object, Boolean> wanted = new IdentityHashMap<Object, Boolean>();

    public UpdateJob(BlockFilter filter, BlockBox box, BlockSource source) {
        super(box, source);
        this.filter = filter;
    }

    /** The land an update can touch: the box and the blocks beside it. A neighbour in no loaded chunk would be loaded. */
    public static String firstChunkMissing(BlockBox box, BlockSource source) {
        return firstNotLoaded(box.wider(1), source);
    }

    private boolean isWanted(Object state) {
        return wanted.computeIfAbsent(state, one -> filter.matches(source.nameOf(one)));
    }

    @Override
    boolean work() {
        if (!searched) {
            searched = !readPart((x, y, z, state) -> {
                if (isWanted(state)) {
                    if (count == found.length) {
                        found = Arrays.copyOf(found, count * 2);
                    }
                    found[count++] = box.index(x, y, z);
                }
            });
            return !searched || count > 0;
        }
        for (int i = 0; i < UNIT && next < count; i++) {
            int index = found[next++];
            int x = box.x1 + index % box.sizeX();
            int z = box.z1 + index / box.sizeX() % box.sizeZ();
            int y = box.y1 + index / box.sizeX() / box.sizeZ();
            if (isLoadedAround(x, z) && isWanted(source.stateAt(x, y, z))) {
                source.update(x, y, z);
                updated++;
            }
        }
        return next < count;
    }

    /** Asked again for each block, since land can unload meanwhile and an update would load it. */
    private boolean isLoadedAround(int x, int z) {
        return source.isLoaded((x - 1) >> 4, z >> 4) && source.isLoaded((x + 1) >> 4, z >> 4)
                && source.isLoaded(x >> 4, (z - 1) >> 4) && source.isLoaded(x >> 4, (z + 1) >> 4);
    }

    @Override
    void addResult(LogRecord record) {
        record.add("found", count).add("updated", updated);
    }

    @Override
    void finish() {
        write(addTimes(record(EventType.BLOCK_UPDATE).add("block", filter.toString()).add("dimension", source.dimension())
                .add("box", box.toString()).add("found", count).add("updated", updated)));
    }
}
