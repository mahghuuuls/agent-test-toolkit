package com.mahghuuuls.agenttesttoolkit.clip;

import java.util.Arrays;

/** Bits written from the left, with the variable-length numbers of the H.264 standard. */
final class Bits {

    private byte[] bytes = new byte[1024];
    private int length;
    private int current;
    private int used;

    /** The lowest {@code count} bits of the value, at most 24. */
    void add(int value, int count) {
        for (int i = count - 1; i >= 0; i--) {
            current = current << 1 | value >> i & 1;
            if (++used == 8) {
                if (length == bytes.length) {
                    bytes = Arrays.copyOf(bytes, length * 2);
                }
                bytes[length++] = (byte) current;
                current = 0;
                used = 0;
            }
        }
    }

    void unsigned(int value) {
        int size = 32 - Integer.numberOfLeadingZeros(value + 1);
        add(0, size - 1);
        add(value + 1, size);
    }

    void signed(int value) {
        unsigned(value > 0 ? 2 * value - 1 : -2 * value);
    }

    /** One unit of the stream: its type, the bits with their end mark, and a 3 wherever two zeros could read as a marker. */
    byte[] unit(int type) {
        add(1, 1);
        while (used != 0) {
            add(0, 1);
        }
        byte[] out = new byte[1 + length + length / 2];
        int at = 0;
        out[at++] = (byte) type;
        int zeros = 0;
        for (int i = 0; i < length; i++) {
            if (zeros == 2 && (bytes[i] & 0xFF) <= 3) {
                out[at++] = 3;
                zeros = 0;
            }
            out[at++] = bytes[i];
            zeros = bytes[i] == 0 ? zeros + 1 : 0;
        }
        return Arrays.copyOf(out, at);
    }
}
