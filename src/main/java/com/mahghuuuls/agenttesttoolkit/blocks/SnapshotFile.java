package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The file of a remembered box: a format number, the world, the dimension, the box, the names of the
 * states, and one number of two bytes for each position.
 *
 * <p>Written and read in parts, since a large box takes longer than a tick. Written under another
 * name and moved when complete, so a stopped game leaves no half file that a compare would trust.
 */
final class SnapshotFile {

    static final int MAGIC = 0x41545442;
    static final int FORMAT = 1;
    /** Positions of one part: about a millisecond of packing. */
    private static final int PART = 65_536;

    private static final String ENDING = ".blocks.gz";

    private SnapshotFile() {
    }

    static File of(File directory, String name) {
        return new File(directory, name + ENDING);
    }

    /** What the file says before its blocks. */
    static final class Head {
        final String world;
        final int dimension;
        final BlockBox box;

        Head(String world, int dimension, BlockBox box) {
            this.world = world;
            this.dimension = dimension;
            this.box = box;
        }
    }

    /** Writes one file, part by part. */
    static final class Writer implements Closeable {
        private final File target;
        private final File partial;
        private final DataOutputStream out;
        private final short[] numbers;
        private int next;
        private boolean complete;
        private long completeSince;

        Writer(File target, Head head, List<String> names, short[] numbers) throws IOException {
            this.target = target;
            this.partial = new File(target.getPath() + ".tmp");
            this.numbers = numbers;
            File directory = target.getParentFile();
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("could not create " + directory.getPath());
            }
            out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(partial)), PART));
            boolean begun = false;
            try {
                writeHead(head, names);
                begun = true;
            } finally {
                if (!begun) {
                    close();
                }
            }
        }

        private void writeHead(Head head, List<String> names) throws IOException {
            out.writeInt(MAGIC);
            out.writeInt(FORMAT);
            out.writeUTF(head.world);
            out.writeInt(head.dimension);
            for (int corner : new int[] {head.box.x1, head.box.y1, head.box.z1, head.box.x2, head.box.y2, head.box.z2}) {
                out.writeInt(corner);
            }
            out.writeInt(names.size());
            for (String name : names) {
                out.writeUTF(name);
            }
        }

        /** Whether only its move into place is left. */
        boolean isComplete() {
            return complete;
        }

        /** One part; false when the file is complete and in its place. */
        boolean write() throws IOException {
            int end = Math.min(numbers.length, next + PART);
            while (next < end) {
                out.writeShort(numbers[next++]);
            }
            if (next < numbers.length) {
                return true;
            }
            long now = System.nanoTime() / 1_000_000L;
            if (!complete) {
                complete = true;
                completeSince = now;
                out.close();
            }
            try {
                FileKeeper.replace(partial, target);
                return false;
            } catch (IOException refused) {
                // Another program holds one of the two files: the job comes back with the next part.
                if (now - completeSince >= FileKeeper.GIVE_UP_MILLIS) {
                    throw refused;
                }
                return true;
            }
        }

        /** Gives up: closes and removes what was written. After the move there is nothing to remove. */
        @Override
        public void close() throws IOException {
            out.close();
            Files.deleteIfExists(partial.toPath());
        }
    }

    /** Reads one file, part by part. */
    static final class Reader implements Closeable {
        private final DataInputStream in;
        private final Head head;
        private final List<String> names = new ArrayList<String>();
        private final short[] numbers;
        private int next;

        /** @param maxVolume the largest box taken, so a damaged file cannot ask for all the memory */
        Reader(File file, long maxVolume) throws IOException {
            FileInputStream raw = new FileInputStream(file);
            try {
                in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw), PART));
            } catch (IOException notPacked) {
                // Else the open file could not be deleted on Windows until the game closes.
                raw.close();
                throw notPacked;
            }
            boolean read = false;
            try {
                if (in.readInt() != MAGIC) {
                    throw new IOException("not a snapshot of blocks");
                }
                int format = in.readInt();
                if (format != FORMAT) {
                    throw new IOException("format " + format + " of another toolkit version; this one reads " + FORMAT);
                }
                String world = in.readUTF();
                int dimension = in.readInt();
                BlockBox box = new BlockBox(in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt());
                head = new Head(world, dimension, box);
                int count = in.readInt();
                if (box.volume() > maxVolume || count < 0 || count > StateNames.MAX) {
                    throw new IOException("damaged");
                }
                for (int i = 0; i < count; i++) {
                    names.add(in.readUTF());
                }
                numbers = new short[(int) box.volume()];
                read = true;
            } finally {
                if (!read) {
                    in.close();
                }
            }
        }

        /** One part; false when all blocks are read. */
        boolean read() throws IOException {
            int end = Math.min(numbers.length, next + PART);
            while (next < end) {
                numbers[next++] = in.readShort();
            }
            return next < numbers.length;
        }

        Head getHead() {
            return head;
        }

        List<String> getNames() {
            return names;
        }

        short[] getNumbers() {
            return numbers;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
