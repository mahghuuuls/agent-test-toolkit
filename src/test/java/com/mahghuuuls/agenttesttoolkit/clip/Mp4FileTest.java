package com.mahghuuuls.agenttesttoolkit.clip;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An MP4 written and read back by a reader that shares no code with the writer: the boxes, the
 * times and the stream's settings. That a player shows it right is checked by hand.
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
    @DisplayName("the stream: 34x18 stored as 3x2 blocks with the rest cut off, and pictures with ids in turn")
    void stream() throws IOException {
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
        }
    }

    /** Eight kinds of blocks: noise, slopes both ways, a colour slope, one colour, stripes, a checkerboard, faint noise. */
    private static int[] mixed(int width, int height, int seed) {
        int[] pixels = new int[width * height];
        Random random = new Random(seed);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int slope = Math.min(255, (x + y) * 2);
                int value;
                switch ((x / 16 + y / 16 * 3 + seed) % 8) {
                    case 0: value = random.nextInt(1 << 24); break;
                    case 1: value = (x * 7 & 255) * 0x010101; break;
                    case 2: value = (y * 9 & 255) * 0x010101; break;
                    case 3: value = slope << 16 | 255 - slope << 8 | slope / 2; break;
                    case 4: value = 0x3060C0; break;
                    case 5: value = (x & 1) == 0 ? 0xFFFFFF : 0; break;
                    case 6: value = ((x ^ y) & 1) == 0 ? 0xFF0000 : 0x00FF00; break;
                    default: value = random.nextInt(6) * 0x030303 + 0x808080;
                }
                pixels[y * width + x] = value;
            }
        }
        return pixels;
    }

    @Test
    @DisplayName("four mixed pictures give, byte for byte, the file that a browser was seen to decode")
    void sameAsSeen() throws Exception {
        // A Chromium browser showed this very file: every picture, 38 dB and more from its original. A
        // change of one byte needs that look again, since no decoder runs here.
        int[][] pictures = {mixed(50, 38, 0), mixed(50, 38, 1), mixed(50, 38, 2), mixed(50, 38, 5)};
        byte[] made = file(50, 38, new int[] {250, 250, 250, 250}, pictures);
        StringBuilder sum = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(made)) {
            sum.append(String.format("%02x", b));
        }
        assertEquals("496bae226b878b342fdb843d11fa0af79dc435744d978556a4677867710ef158", sum.toString());
    }

    @Test
    @DisplayName("what a player will show stays within 40 dB of the picture, and is far smaller than its pixels")
    void quality() {
        SmallH264 video = new SmallH264(160, 96);
        byte[] made = video.picture(0, mixed(160, 96, 3));
        double sum = 0;
        for (int i = 0; i < 160 * 96; i++) {
            double off = video.shownBrightness()[i] - video.wantedBrightness()[i];
            sum += off * off;
        }
        double decibels = 10 * Math.log10(255.0 * 255.0 * 160 * 96 / sum);
        assertTrue(decibels > 40, "dB: " + decibels);
        assertTrue(made.length < 160 * 96 * 3 / 2, "bytes: " + made.length);
        assertTrue(video.picture(1, new int[160 * 96]).length < 200, "one colour needs next to nothing");
    }

    @Test
    @DisplayName("a full 1920x1080 picture is taken as it is; one row more is not")
    void pictureLimit() {
        assertTrue(SmallH264.fits(1920, 1080));
        assertFalse(SmallH264.fits(1920, 1082));
        assertTrue(SmallH264.fits(854, 480));
        assertThrows(IllegalArgumentException.class, () -> new SmallH264(1922, 1080));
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
