package com.mahghuuuls.agenttesttoolkit.clip;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * An H.264 stream whose blocks are all stored uncompressed (the standard's {@code I_PCM} blocks),
 * so no encoder and no library is needed. The blocks are a normal part of the standard's baseline
 * profile; what players do with them still has limits, see {@link #MAX_PICTURE_BYTES}.
 *
 * <p>Each picture is complete by itself (an IDR picture), so a player can start anywhere and a
 * viewer that samples a few frames gets whole pictures. The price is size: about 1.5 bytes a pixel.
 *
 * <p>Colours are BT.709 in the video range, written into the stream's own description. In that range
 * no sample is below 16, so the two zero bytes that would need escaping never occur in the samples.
 */
final class PlainH264 {

    /** The largest width and height, for a picture that also {@link #fits}. */
    static final int MAX_WIDTH = 1920;
    static final int MAX_HEIGHT = 1080;

    private static final int BLOCK = 16;
    /** One block: its type in two bytes, then 256 brightness and two times 64 colour samples. */
    private static final int BLOCK_BYTES = 2 + 256 + 64 + 64;
    /**
     * The most bytes one picture may take. Seen in one Chromium browser on Windows: just
     * below 3 MiB a picture is shown, just above it the video opens, reports no error and stays
     * black, also when the picture is cut into slices. Some room is left for the settings a player
     * puts in front of a picture.
     */
    private static final int MAX_PICTURE_BYTES = 3 * 1024 * 1024 - 1024;
    private static final int PROFILE_BASELINE = 66;
    /** The stream keeps to the parts of the standard the baseline and main profiles share. */
    private static final int CONSTRAINTS = 0xC0;
    private static final int LEVEL_5_1 = 51;
    private static final int NAL_PICTURE = 0x65;
    private static final int NAL_SEQUENCE = 0x67;
    private static final int NAL_PICTURE_SETTINGS = 0x68;
    /** The block type 25, stored uncompressed, in the stream's variable-length code and filled to a byte. */
    private static final int BLOCK_TYPE_FIRST = 0x0D;

    private final int width;
    private final int height;
    private final int blocksWide;
    private final int blocksHigh;

    /** @param width even, since two pixels share one colour sample; so is {@code height} */
    PlainH264(int width, int height) {
        if (!fits(width, height)) {
            throw new IllegalArgumentException("clip size " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
        this.blocksWide = blocks(width);
        this.blocksHigh = blocks(height);
    }

    /** Whether pictures of this size can be stored: even sides, and small enough for players to show. */
    static boolean fits(int width, int height) {
        return width >= 2 && height >= 2 && width % 2 == 0 && height % 2 == 0
                && width <= MAX_WIDTH && height <= MAX_HEIGHT
                && blocks(width) * blocks(height) * BLOCK_BYTES <= MAX_PICTURE_BYTES;
    }

    private static int blocks(int pixels) {
        return (pixels + BLOCK - 1) / BLOCK;
    }

    /** The sequence settings: profile, size in blocks, what is cut off at the right and bottom, and the colours. */
    byte[] sequence() {
        Bits bits = new Bits();
        bits.add(PROFILE_BASELINE, 8);
        bits.add(CONSTRAINTS, 8);
        bits.add(LEVEL_5_1, 8);
        bits.unsigned(0); // settings id
        bits.unsigned(0); // a picture number has 4 bits
        bits.unsigned(2); // pictures are shown in the order they are stored
        bits.unsigned(0); // no picture refers to another
        bits.add(0, 1);
        bits.unsigned(blocksWide - 1);
        bits.unsigned(blocksHigh - 1);
        bits.add(1, 1); // whole frames, no interlacing
        bits.add(1, 1);
        boolean cut = blocksWide * BLOCK != width || blocksHigh * BLOCK != height;
        bits.add(cut ? 1 : 0, 1);
        if (cut) {
            bits.unsigned(0);
            bits.unsigned((blocksWide * BLOCK - width) / 2);
            bits.unsigned(0);
            bits.unsigned((blocksHigh * BLOCK - height) / 2);
        }
        bits.add(1, 1); // a description follows
        bits.add(0, 1); // no pixel shape: square
        bits.add(0, 1);
        bits.add(1, 1); // the colours are described
        bits.add(5, 3);
        bits.add(0, 1); // the video range, 16 to 235
        bits.add(1, 1);
        bits.add(1, 8); // BT.709 primaries, transfer and matrix
        bits.add(1, 8);
        bits.add(1, 8);
        bits.add(0, 1);
        bits.add(0, 1);
        bits.add(0, 1);
        bits.add(0, 1);
        bits.add(0, 1);
        bits.add(0, 1);
        return unit(NAL_SEQUENCE, bits.end());
    }

    /** The picture settings: the plain variable-length code, and a slice may switch its edge smoothing off. */
    byte[] pictureSettings() {
        Bits bits = new Bits();
        bits.unsigned(0);
        bits.unsigned(0);
        bits.add(0, 1);
        bits.add(0, 1);
        bits.unsigned(0);
        bits.unsigned(0);
        bits.unsigned(0);
        bits.add(0, 1);
        bits.add(0, 2);
        bits.signedZero();
        bits.signedZero();
        bits.signedZero();
        bits.add(1, 1);
        bits.add(0, 1);
        bits.add(0, 1);
        return unit(NAL_PICTURE_SETTINGS, bits.end());
    }

    /** The bytes one picture takes, known before it is made, so a file's index can be written first. */
    int pictureSize(int number) {
        return pictureStart(number).length + blocksWide * blocksHigh * BLOCK_BYTES - 2 + 1;
    }

    /**
     * The picture's header up to the first block's samples. Two pictures after each other must have
     * different ids, or a player may take them for parts of one.
     */
    private static byte[] pictureStart(int number) {
        Bits bits = new Bits();
        bits.unsigned(0);
        bits.unsigned(7); // only blocks that refer to nothing
        bits.unsigned(0);
        bits.add(0, 4);
        bits.unsigned(number % 2);
        bits.add(0, 1);
        bits.add(0, 1);
        bits.signedZero();
        bits.unsigned(1); // no edge smoothing: the samples are shown as stored
        bits.unsigned(25);
        bits.fill();
        return unit(NAL_PICTURE, bits.bytes());
    }

    /**
     * Writes one picture.
     *
     * @param rgb {@code 0xRRGGBB} pixels, row by row from the top, at least width times height
     */
    void writePicture(int number, int[] rgb, OutputStream out) throws IOException {
        if (rgb.length < width * height) {
            throw new IllegalArgumentException("picture has " + rgb.length + " pixels");
        }
        out.write(pictureStart(number));
        byte[] block = new byte[BLOCK_BYTES];
        block[0] = BLOCK_TYPE_FIRST;
        boolean first = true;
        for (int by = 0; by < blocksHigh; by++) {
            for (int bx = 0; bx < blocksWide; bx++) {
                fill(block, rgb, bx * BLOCK, by * BLOCK);
                // The first block's type shares its byte with the header and is already written.
                out.write(block, first ? 2 : 0, first ? BLOCK_BYTES - 2 : BLOCK_BYTES);
                first = false;
            }
        }
        out.write(0x80);
    }

    private void fill(byte[] block, int[] rgb, int left, int top) {
        int at = 2;
        for (int y = 0; y < BLOCK; y++) {
            for (int x = 0; x < BLOCK; x++) {
                block[at++] = (byte) luma(pixel(rgb, left + x, top + y));
            }
        }
        int second = at + 64;
        for (int y = 0; y < BLOCK; y += 2) {
            for (int x = 0; x < BLOCK; x += 2) {
                int r = 0;
                int g = 0;
                int b = 0;
                for (int i = 0; i < 4; i++) {
                    int p = pixel(rgb, left + x + i % 2, top + y + i / 2);
                    r += p >> 16 & 0xFF;
                    g += p >> 8 & 0xFF;
                    b += p & 0xFF;
                }
                block[at++] = (byte) chroma(-0.1006 * r - 0.3386 * g + 0.4392 * b);
                block[second++] = (byte) chroma(0.4392 * r - 0.3989 * g - 0.0403 * b);
            }
        }
    }

    /** A pixel; past the right or bottom edge the last one again, so what is cut off blends in. */
    private int pixel(int[] rgb, int x, int y) {
        return rgb[Math.min(y, height - 1) * width + Math.min(x, width - 1)];
    }

    static int luma(int rgb) {
        double value = 16 + 0.1826 * (rgb >> 16 & 0xFF) + 0.6142 * (rgb >> 8 & 0xFF) + 0.0620 * (rgb & 0xFF);
        return Math.max(16, Math.min(235, (int) Math.round(value)));
    }

    /** @param sumOfFour the weighted colour summed over four pixels */
    private static int chroma(double sumOfFour) {
        return Math.max(16, Math.min(240, (int) Math.round(128 + sumOfFour / 4)));
    }

    /** One unit of the stream: its type, then its bytes with a 3 put in wherever two zeros could read as a marker. */
    private static byte[] unit(int type, byte[] body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(type);
        int zeros = 0;
        for (byte b : body) {
            if (zeros == 2 && (b & 0xFF) <= 3) {
                out.write(3);
                zeros = 0;
            }
            out.write(b);
            zeros = b == 0 ? zeros + 1 : 0;
        }
        return out.toByteArray();
    }

    /** Bits written from the left, with the standard's variable-length numbers. */
    private static final class Bits {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int current;
        private int used;

        void add(int value, int count) {
            for (int i = count - 1; i >= 0; i--) {
                current = current << 1 | value >> i & 1;
                if (++used == 8) {
                    out.write(current);
                    current = 0;
                    used = 0;
                }
            }
        }

        void unsigned(int value) {
            int length = 32 - Integer.numberOfLeadingZeros(value + 1);
            add(0, length - 1);
            add(value + 1, length);
        }

        /** A signed zero, the only signed number this stream needs. */
        void signedZero() {
            unsigned(0);
        }

        /** Zeros up to the next whole byte. */
        void fill() {
            while (used != 0) {
                add(0, 1);
            }
        }

        byte[] end() {
            add(1, 1);
            fill();
            return bytes();
        }

        byte[] bytes() {
            return out.toByteArray();
        }
    }
}
