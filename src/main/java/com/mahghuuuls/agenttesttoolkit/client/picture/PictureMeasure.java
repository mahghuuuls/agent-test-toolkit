package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * Counts colours in a saved picture and reads one region of it. Works on the pixels alone, so it
 * needs no game and runs on the picture thread. It gives numbers; whether they are right is the
 * reader's to say.
 */
final class PictureMeasure {

    /** One colour: how many pixels have it, and the smallest box around them, its last pixels included. */
    static final class Found {
        final int color;
        int count;
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        int right = -1;
        int bottom = -1;

        Found(int color) {
            this.color = color;
        }

        /** Whether every pixel in the box has the colour. */
        boolean isSolid() {
            return count > 0 && count == (long) (right - left + 1) * (bottom - top + 1);
        }

        private void add(int x, int y) {
            count++;
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x);
            bottom = Math.max(bottom, y);
        }
    }

    final int guiScale;
    /** The picture's size in GUI points; the last one may be cut by the picture's edge. */
    final int guiWidth;
    final int guiHeight;
    /** The picture's size in pixels. */
    final int width;
    final int height;
    /** The region asked, as a place in this picture in GUI points; null when none was asked. */
    final int[] region;
    /** The region asked does not lie inside the picture; nothing was measured then. */
    final boolean outside;
    /** Left, top, width and height in pixels of what was searched. */
    final int[] area;
    final List<Found> found = new ArrayList<Found>();
    /** The region's mean colour and hash; a null hash when no region was asked. */
    final int average;
    final String hash;

    /** @param pixels row by row, each {@code 0xRRGGBB}; the highest byte is ignored */
    PictureMeasure(int[] pixels, int width, int height, int guiScale, PictureOptions options) {
        this.guiScale = guiScale;
        this.width = width;
        this.height = height;
        this.guiWidth = (width + guiScale - 1) / guiScale;
        this.guiHeight = (height + guiScale - 1) / guiScale;
        region = options.regionIn(guiWidth, guiHeight);
        outside = region != null && (region[0] < 0 || region[1] < 0
                || region[0] + region[2] > guiWidth || region[1] + region[3] > guiHeight);
        if (outside) {
            area = null;
            average = 0;
            hash = null;
            return;
        }
        area = region == null ? new int[] {0, 0, width, height} : inPixels(region, width, height);
        for (Integer color : options.getColors()) {
            found.add(new Found(color));
        }
        int tolerance = options.getTolerance();
        MessageDigest digest = region == null ? null : sha256();
        if (digest != null) {
            digest.update(ByteBuffer.allocate(8).putInt(area[2]).putInt(area[3]).array());
        }
        byte[] row = new byte[area[2] * 3];
        long[] sums = new long[3];
        for (int y = area[1]; y < area[1] + area[3]; y++) {
            int at = 0;
            for (int x = area[0]; x < area[0] + area[2]; x++) {
                int pixel = pixels[y * width + x] & 0xFFFFFF;
                for (Found one : found) {
                    if (isNear(pixel, one.color, tolerance)) {
                        one.add(x, y);
                    }
                }
                if (digest != null) {
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        int value = pixel >> shift & 0xFF;
                        sums[at % 3] += value;
                        row[at++] = (byte) value;
                    }
                }
            }
            if (digest != null) {
                digest.update(row);
            }
        }
        average = digest == null ? 0 : mean(sums, (long) area[2] * area[3]);
        hash = digest == null ? null : hex(digest.digest());
    }

    /** The region's pixels; the last GUI point of a picture is cut where the picture ends. */
    private int[] inPixels(int[] region, int width, int height) {
        int left = region[0] * guiScale;
        int top = region[1] * guiScale;
        return new int[] {left, top, Math.min(width - left, region[2] * guiScale),
                Math.min(height - top, region[3] * guiScale)};
    }

    private static boolean isNear(int pixel, int color, int tolerance) {
        return Math.abs((pixel >> 16) - (color >> 16)) <= tolerance
                && Math.abs((pixel >> 8 & 0xFF) - (color >> 8 & 0xFF)) <= tolerance
                && Math.abs((pixel & 0xFF) - (color & 0xFF)) <= tolerance;
    }

    private static int mean(long[] sums, long count) {
        int rgb = 0;
        for (long sum : sums) {
            rgb = rgb << 8 | (int) ((sum + count / 2) / count);
        }
        return rgb;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            // Every Java has it.
            throw new IllegalStateException(impossible);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte one : bytes) {
            out.append(Character.forDigit(one >> 4 & 0xF, 16)).append(Character.forDigit(one & 0xF, 16));
        }
        return out.toString();
    }
}
