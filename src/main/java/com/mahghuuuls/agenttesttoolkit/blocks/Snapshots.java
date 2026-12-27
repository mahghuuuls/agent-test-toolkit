package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.work.ServerJob;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.function.Predicate;

/** The remembered boxes by name: one file each, kept until forgotten, also after a restart. */
public final class Snapshots {

    private Snapshots() {
    }

    /** The first chunk of the box that is not loaded, {@code x,z}; null when all are. */
    public static String firstChunkMissing(BlockBox box, BlockSource source) {
        return BlockJob.firstNotLoaded(box, source);
    }

    /** Remembers the box; the file of the same name is replaced when the new one is complete. */
    public static ServerJob save(String name, BlockBox box, BlockSource source, String world, File directory) {
        return new SnapshotJob(name, box, source, world, directory);
    }

    /**
     * Whether a job works on the box of this name, for {@code ServerWork.any}: a second one would read
     * or replace a file the first still has open. Windows takes names that differ only in case for one file.
     */
    public static Predicate<ServerJob> uses(String name) {
        return job -> job instanceof BlockJob && name.equalsIgnoreCase(((BlockJob) job).snapshotName());
    }

    /** Deletes the box of this name; false when there is none. */
    public static boolean forget(String name, File directory) throws IOException {
        return Files.deleteIfExists(SnapshotFile.of(directory, name).toPath());
    }
}
