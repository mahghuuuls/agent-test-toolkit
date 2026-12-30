package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a count lets through: states of one block, and ranges of stored light. Pure. */
public final class CountFilter {

    /** Lets everything through. */
    public static final CountFilter ALL = new CountFilter(null, null, null);

    private static final Pattern RANGE = Pattern.compile("([0-9]|1[0-5])-([0-9]|1[0-5])");

    /** Light from {@code min} to {@code max}, both included. */
    public static final class Range {
        private final int min;
        private final int max;

        private Range(int min, int max) {
            this.min = min;
            this.max = max;
        }

        /** Null when the word is not {@code <min>-<max>} within 0 to 15. */
        public static Range parse(String word) {
            Matcher range = RANGE.matcher(word);
            if (!range.matches()) {
                return null;
            }
            int min = Integer.parseInt(range.group(1));
            int max = Integer.parseInt(range.group(2));
            return min <= max ? new Range(min, max) : null;
        }

        boolean has(int light) {
            return light >= min && light <= max;
        }

        @Override
        public String toString() {
            return min + "-" + max;
        }
    }

    private final BlockFilter block;
    private final Range blockLight;
    private final Range skyLight;

    /** Null for what was not asked. */
    public CountFilter(BlockFilter block, Range blockLight, Range skyLight) {
        this.block = block;
        this.blockLight = blockLight;
        this.skyLight = skyLight;
    }

    /** Null when any block will do. */
    public BlockFilter getBlock() {
        return block;
    }

    boolean isAll() {
        return block == null && !readsLight();
    }

    boolean readsLight() {
        return blockLight != null || skyLight != null;
    }

    boolean fitsState(String stateName) {
        return block == null || block.matches(stateName);
    }

    boolean fitsLight(BlockSource source, int x, int y, int z) {
        return (blockLight == null || blockLight.has(source.blockLight(x, y, z)))
                && (skyLight == null || skyLight.has(source.skyLight(x, y, z)));
    }

    void addLight(LogRecord record) {
        if (blockLight != null) {
            record.add("blockLight", blockLight.toString());
        }
        if (skyLight != null) {
            record.add("skyLight", skyLight.toString());
        }
    }
}
