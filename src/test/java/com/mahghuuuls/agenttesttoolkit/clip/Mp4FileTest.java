package com.mahghuuuls.agenttesttoolkit.clip;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An MP4 written and read back by a reader that shares no code with the writer: the boxes, the
 * times, the stream's settings and the pixels. That a player opens it is checked by hand.
 */
class Mp4FileTest {

    /** Reads the stream's bits as the standard describes them, after taking the marker guards out. */
    private static final class Bits {
        private final byte[] bytes;
        private int at;

        Bits(byte[] unit, int from, int limit) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int zeros = 0;
            for (int i = from; i < limit; i++) {
                if (zeros >= 2 && unit[i] == 3) {
                    zeros = 0;
                    continue;
                }
                out.write(unit[i]);
                zeros = unit[i] == 0 ? zeros + 1 : 0;
            }
            bytes = out.toByteArray();
        }

        int take(int count) {
            int value = 0;
            for (int i = 0; i < count; i++, at++) {
                value = value << 1 | bytes[at / 8] >> 7 - at % 8 & 1;
            }
            return value;
        }

        int unsigned() {
            int zeros = 0;
            while (take(1) == 0) {
                zeros++;
            }
            return (1 << zeros) - 1 + take(zeros);
        }
    }

    private static byte[] file(int width, int height, int[] millis, int[][] pictures) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Mp4File.write(out, width, height, millis, number -> pictures[number]);
        return out.toByteArray();
    }

    /** Where the content of the box at this path starts; every box's length must fit in its parent. */
    private static int box(byte[] file, String... path) {
        ByteBuffer buffer = ByteBuffer.wrap(file);
        int at = 0;
        int end = file.length;
        for (String name : path) {
            // These two hold other boxes after a few fields of their own.
            int skip = "stsd".equals(name) ? 8 : "avc1".equals(name) ? 78 : 0;
            while (true) {
                assertTrue(at + 8 <= end, "no " + name + " in " + Arrays.toString(path));
                int length = buffer.getInt(at);
                assertTrue(length >= 8 && at + length <= end, name + " has a length of " + length);
                if (name.equals(new String(file, at + 4, 4, Charset.forName("US-ASCII")))) {
                    end = at + length;
                    at += 8 + (name.equals(path[path.length - 1]) ? 0 : skip);
                    break;
                }
                at += length;
            }
        }
        return at;
    }

    private static final String[] TABLE = {"moov", "trak", "mdia", "minf", "stbl"};

    private static int table(byte[] file, String... last) {
        String[] path = Arrays.copyOf(TABLE, TABLE.length + last.length);
        System.arraycopy(last, 0, path, TABLE.length, last.length);
        return box(file, path);
    }

    private static int[][] colourful(int width, int height, int count) {
        int[][] pictures = new int[count][width * height];
        for (int n = 0; n < count; n++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    // One colour per two by two pixels, the detail the colour samples keep.
                    int cell = x / 2 * 7 + y / 2 * 13 + n * 50;
                    pictures[n][y * width + x] = (cell * 11 & 0xFF) << 16 | (cell * 5 & 0xFF) << 8 | cell * 3 & 0xFF;
                }
            }
        }
        return pictures;
    }

    @Test
    @DisplayName("the index: three pictures with their own times, their sizes, and the first one's place in the file")
    void index() throws IOException {
        byte[] file = file(34, 18, new int[] {50, 50, 200}, colourful(34, 18, 3));
        ByteBuffer buffer = ByteBuffer.wrap(file);
        assertEquals("ftyp", new String(file, 4, 4, Charset.forName("US-ASCII")));
        assertTrue(box(file, "moov") < box(file, "mdat"), "the index comes first");

        int header = box(file, "moov", "mvhd");
        assertEquals(1000, buffer.getInt(header + 12));
        assertEquals(300, buffer.getInt(header + 16), "0.3 seconds");

        int times = table(file, "stts");
        assertEquals(2, buffer.getInt(times + 4), "two runs of equal times");
        assertEquals(2, buffer.getInt(times + 8));
        assertEquals(50, buffer.getInt(times + 12));
        assertEquals(1, buffer.getInt(times + 16));
        assertEquals(200, buffer.getInt(times + 20));

        int sizes = table(file, "stsz");
        assertEquals(3, buffer.getInt(sizes + 8));
        int first = buffer.getInt(table(file, "stco") + 8);
        assertEquals(box(file, "mdat"), first);
        int at = first;
        for (int i = 0; i < 3; i++) {
            int size = buffer.getInt(sizes + 12 + 4 * i);
            assertEquals(size - 4, buffer.getInt(at), "each picture starts with its length");
            assertEquals(0x65, file[at + 4]);
            at += size;
        }
        assertEquals(file.length, at, "the pictures fill the file to its end");

        int format = table(file, "stsd", "avc1");
        assertEquals(34, buffer.getShort(format + 24));
        assertEquals(18, buffer.getShort(format + 26));
    }

    @Test
    @DisplayName("the stream: 34x18 stored as 3x2 blocks with the rest cut off, and every pixel within rounding")
    void pixels() throws IOException {
        int width = 34;
        int height = 18;
        int[][] pictures = colourful(width, height, 2);
        byte[] file = file(width, height, new int[] {50, 50}, pictures);
        ByteBuffer buffer = ByteBuffer.wrap(file);

        int decoder = table(file, "stsd", "avc1", "avcC");
        int length = buffer.getShort(decoder + 6);
        assertEquals(0x67, file[decoder + 8]);
        Bits sequence = new Bits(file, decoder + 9, decoder + 8 + length);
        assertEquals(66, sequence.take(8));
        assertEquals(0xC0, sequence.take(8));
        assertEquals(51, sequence.take(8));
        assertEquals(0, sequence.unsigned());
        assertEquals(0, sequence.unsigned());
        assertEquals(2, sequence.unsigned());
        assertEquals(0, sequence.unsigned());
        assertEquals(0, sequence.take(1));
        assertEquals(3, sequence.unsigned() + 1);
        assertEquals(2, sequence.unsigned() + 1);
        assertEquals(3, sequence.take(2));
        assertEquals(1, sequence.take(1));
        assertEquals(0, sequence.unsigned());
        assertEquals(7, sequence.unsigned(), "48 - 34 pixels, in pairs");
        assertEquals(0, sequence.unsigned());
        assertEquals(7, sequence.unsigned(), "32 - 18 pixels, in pairs");
        assertEquals(1, sequence.take(1));
        assertEquals(0, sequence.take(2));
        assertEquals(1, sequence.take(1));
        assertEquals(5, sequence.take(3));
        assertEquals(0, sequence.take(1));
        assertEquals(1, sequence.take(1));
        assertEquals(0x010101, sequence.take(24));
        assertEquals(0, sequence.take(6));
        assertEquals(1, sequence.take(1), "the end mark");

        int at = buffer.getInt(table(file, "stco") + 8);
        for (int number = 0; number < 2; number++) {
            int size = buffer.getInt(at);
            Bits picture = new Bits(file, at + 5, at + 4 + size);
            at += 4 + size;
            assertEquals(0, picture.unsigned());
            assertEquals(7, picture.unsigned());
            assertEquals(0, picture.unsigned());
            assertEquals(0, picture.take(4));
            assertEquals(number, picture.unsigned(), "pictures after each other have different ids");
            assertEquals(0, picture.take(2));
            assertEquals(0, picture.unsigned());
            assertEquals(1, picture.unsigned());
            int[][] luma = new int[32][48];
            int[][][] chroma = new int[2][16][24];
            for (int block = 0; block < 6; block++) {
                assertEquals(25, picture.unsigned(), "a block stored uncompressed");
                while (picture.at % 8 != 0) {
                    assertEquals(0, picture.take(1));
                }
                for (int i = 0; i < 256; i++) {
                    luma[block / 3 * 16 + i / 16][block % 3 * 16 + i % 16] = picture.take(8);
                }
                for (int i = 0; i < 128; i++) {
                    chroma[i / 64][block / 3 * 8 + i % 64 / 8][block % 3 * 8 + i % 8] = picture.take(8);
                }
            }
            assertEquals(0x80, picture.take(8), "the end mark");
            assertEquals(picture.bytes.length * 8, picture.at);
            int worst = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    double l = 1.16438 * (luma[y][x] - 16);
                    double u = chroma[0][y / 2][x / 2] - 128;
                    double v = chroma[1][y / 2][x / 2] - 128;
                    int rgb = pictures[number][y * width + x];
                    worst = Math.max(worst, off(l + 1.79274 * v, rgb >> 16 & 0xFF));
                    worst = Math.max(worst, off(l - 0.21325 * u - 0.53291 * v, rgb >> 8 & 0xFF));
                    worst = Math.max(worst, off(l + 2.11240 * u, rgb & 0xFF));
                }
            }
            assertTrue(worst <= 3, "the worst pixel is off by " + worst);
        }
    }

    private static int off(double shown, int wanted) {
        return (int) Math.abs(Math.round(Math.max(0, Math.min(255, shown))) - wanted);
    }

    @Test
    @DisplayName("a full 1920x1080 picture is above the 3 MiB that players show; 1904x1070 is the same shape and fits")
    void pictureLimit() {
        assertFalse(PlainH264.fits(1920, 1080));
        assertTrue(PlainH264.fits(1904, 1070));
        assertTrue(PlainH264.fits(854, 480));
        assertTrue(new PlainH264(1904, 1070).pictureSize(1) < 3 * 1024 * 1024);
        assertThrows(IllegalArgumentException.class, () -> new PlainH264(1920, 1080));
    }

    @Test
    @DisplayName("odd, empty and too large sizes, an empty clip and a picture shown for no time are refused")
    void refusals() {
        int[][] one = {new int[16 * 16]};
        assertThrows(IllegalArgumentException.class, () -> file(15, 16, new int[] {50}, one));
        assertThrows(IllegalArgumentException.class, () -> file(0, 16, new int[] {50}, one));
        assertThrows(IllegalArgumentException.class, () -> file(1922, 1080, new int[] {50}, one));
        assertThrows(IllegalArgumentException.class, () -> file(16, 16, new int[0], one));
        assertThrows(IllegalArgumentException.class, () -> file(16, 16, new int[] {0}, one));
        assertThrows(IllegalArgumentException.class, () -> file(32, 16, new int[] {50}, one), "too few pixels");
    }
}
