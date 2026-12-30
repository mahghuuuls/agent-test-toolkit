package com.mahghuuuls.agenttesttoolkit.clip;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * An MP4 file with one silent video track of {@link SmallH264} pictures, each shown for its own time.
 *
 * <p>The index comes before the pictures, so a player or a page can start before it has read the
 * whole file. It names every picture's size, so the compressed pictures wait in memory until the last
 * one is made; the pictures themselves are read one at a time.
 */
public final class Mp4File {

    /** A thousandth of a second. */
    private static final int TIMESCALE = 1000;
    private static final int[] UNTURNED = {0x00010000, 0, 0, 0, 0x00010000, 0, 0, 0, 0x40000000};

    /** The pictures, asked for once each and in order. */
    public interface Pictures {
        /** {@code 0xRRGGBB} pixels, row by row from the top. */
        int[] read(int number) throws IOException;
    }

    private Mp4File() {
    }

    /**
     * Writes the whole file; the stream stays open.
     *
     * @param width         with {@code height}, a size that {@link SmallH264#fits}
     * @param shownMillis   how long each picture is shown, one entry a picture, each above zero
     */
    public static void write(OutputStream out, int width, int height, int[] shownMillis, Pictures pictures)
            throws IOException {
        if (shownMillis.length == 0) {
            throw new IllegalArgumentException("a clip needs a picture");
        }
        SmallH264 video = new SmallH264(width, height);
        checkTimes(shownMillis);
        long content = 8;
        byte[][] made = new byte[shownMillis.length][];
        for (int i = 0; i < made.length; i++) {
            made[i] = video.picture(i, pictures.read(i));
            content += 4 + made[i].length;
        }
        byte[] type = box("ftyp", text("isom"), number(0x200), text("isomiso2avc1mp41"));
        // The index names where the first picture starts, after itself: its length does not depend on it.
        int indexLength = index(video, width, height, shownMillis, made, 0).length;
        long first = (long) type.length + indexLength + 8;
        if (first + content > Integer.MAX_VALUE) {
            throw new IOException("clip larger than 2 GB");
        }
        out.write(type);
        out.write(index(video, width, height, shownMillis, made, (int) first));
        out.write(number((int) content));
        out.write(text("mdat"));
        for (byte[] picture : made) {
            out.write(number(picture.length));
            out.write(picture);
        }
    }

    private static void checkTimes(int[] shownMillis) {
        for (int millis : shownMillis) {
            if (millis <= 0) {
                throw new IllegalArgumentException("a picture shown for " + millis + " ms");
            }
        }
    }

    private static byte[] index(SmallH264 video, int width, int height, int[] shownMillis, byte[][] made,
                                int firstPicture) throws IOException {
        int total = 0;
        for (int millis : shownMillis) {
            total += millis;
        }
        byte[] header = box("mvhd", number(0), number(0), number(0), number(TIMESCALE), number(total),
                number(0x00010000), number(0x01000000), new byte[8], numbers(UNTURNED), new byte[24], number(2));
        byte[] trackHeader = box("tkhd", number(3), number(0), number(0), number(1), number(0), number(total),
                new byte[16], numbers(UNTURNED), number(width << 16), number(height << 16));
        byte[] mediaHeader = box("mdhd", number(0), number(0), number(0), number(TIMESCALE), number(total),
                number(0x55C40000)); // no language named
        byte[] handler = box("hdlr", number(0), number(0), text("vide"), new byte[12], text("video"), new byte[1]);
        byte[] data = box("dinf", box("dref", number(0), number(1), box("url ", number(1))));
        byte[] table = box("stbl", box("stsd", number(0), number(1), pictureFormat(video, width, height)),
                times(shownMillis),
                box("stsc", number(0), number(1), number(1), number(shownMillis.length), number(1)),
                sizes(made),
                box("stco", number(0), number(1), number(firstPicture)));
        byte[] media = box("mdia", mediaHeader, handler,
                box("minf", box("vmhd", number(1), new byte[8]), data, table));
        return box("moov", header, box("trak", trackHeader, media));
    }

    private static byte[] pictureFormat(SmallH264 video, int width, int height) throws IOException {
        byte[] sequence = video.sequence();
        byte[] settings = video.pictureSettings();
        byte[] decoder = box("avcC", new byte[] {1, sequence[1], sequence[2], sequence[3], (byte) 0xFF, (byte) 0xE1},
                shorts(sequence.length), sequence, new byte[] {1}, shorts(settings.length), settings);
        return box("avc1", new byte[6], shorts(1), new byte[16], shorts(width), shorts(height),
                number(0x00480000), number(0x00480000), number(0), shorts(1), new byte[32], shorts(24),
                new byte[] {-1, -1}, decoder);
    }

    /** How long each picture is shown; pictures after each other with the same time share an entry. */
    private static byte[] times(int[] shownMillis) throws IOException {
        ByteArrayOutputStream entries = new ByteArrayOutputStream();
        int count = 0;
        for (int i = 0; i < shownMillis.length; ) {
            int same = i;
            while (same < shownMillis.length && shownMillis[same] == shownMillis[i]) {
                same++;
            }
            entries.write(number(same - i));
            entries.write(number(shownMillis[i]));
            count++;
            i = same;
        }
        return box("stts", number(0), number(count), entries.toByteArray());
    }

    private static byte[] sizes(byte[][] made) throws IOException {
        ByteArrayOutputStream entries = new ByteArrayOutputStream();
        for (byte[] picture : made) {
            entries.write(number(4 + picture.length));
        }
        return box("stsz", number(0), number(0), number(made.length), entries.toByteArray());
    }

    /** A box: its length, its four-letter name, its content. */
    private static byte[] box(String name, byte[]... parts) throws IOException {
        int length = 8;
        for (byte[] part : parts) {
            length += part.length;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(length);
        out.write(number(length));
        out.write(text(name));
        for (byte[] part : parts) {
            out.write(part);
        }
        return out.toByteArray();
    }

    private static byte[] text(String ascii) {
        return ascii.getBytes(Charset.forName("US-ASCII"));
    }

    private static byte[] number(int value) {
        return new byte[] {(byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    private static byte[] shorts(int value) {
        return new byte[] {(byte) (value >>> 8), (byte) value};
    }

    private static byte[] numbers(int[] values) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(out);
        for (int value : values) {
            data.writeInt(value);
        }
        return out.toByteArray();
    }
}
