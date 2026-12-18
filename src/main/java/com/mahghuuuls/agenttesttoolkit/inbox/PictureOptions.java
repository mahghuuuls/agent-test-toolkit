package com.mahghuuuls.agenttesttoolkit.inbox;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What a picture request asks beyond its label, delay and {@code hide}: the colours to count in
 * it and the region to read, a burst of pictures, the side it is taken from and the clips made of
 * a burst. The one owner of these words, their limits and which go together;
 * the server's command and the client both parse them here, so neither takes what the other
 * refuses. Pure.
 */
public final class PictureOptions {

    public static final String FIND = "find";
    public static final String TOLERANCE = "tolerance";
    public static final String REGION = "region";
    public static final String BURST = "burst";
    public static final String EVERY = "every";
    public static final String CAMERA = "camera";
    public static final String CLIP = "clip";
    public static final String SLOW = "slow";

    public static final String CLIP_MP4 = "mp4";
    public static final String CLIP_GIF = "gif";
    public static final String CLIP_SHEET = "sheet";

    private static final int TICK_MILLIS = 50;
    private static final List<String> CLIP_FORMATS =
            Collections.unmodifiableList(Arrays.asList(CLIP_MP4, CLIP_GIF, CLIP_SHEET));
    /** Yaw, pitch and distance: the smallest and largest of each. */
    private static final int[][] CAMERA_LIMITS = {{-180, 180}, {-90, 90}, {1, 16}};
    private static final Pattern COUNT = Pattern.compile("[1-9][0-9]{0,2}");
    private static final Pattern CAMERA_NUMBER = Pattern.compile("-?[0-9]{1,3}(?:\\.[0-9]{1,2})?");

    public static final int MAX_COLORS = 8;
    /** More than any screen has GUI points. */
    static final int MAX_POINT = 16384;

    private static final Pattern COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");
    /** 0 to 64, without leading zeros. */
    private static final Pattern TOLERANCES = Pattern.compile("[0-9]|[1-5][0-9]|6[0-4]");
    private static final Pattern POINT = Pattern.compile("0|[1-9][0-9]{0,4}");

    private List<Integer> colors = Collections.emptyList();
    private int tolerance;
    /** Whether {@code tolerance} was written, also as 0: without a colour to find it is refused. */
    private boolean toleranceGiven;
    private int[] region;
    /** The number of pictures and their distance in ticks; 0 for a single picture. */
    private int burst;
    private int every;
    private double[] camera;
    private List<String> clips = Collections.emptyList();
    /** How many times longer a clip shows each picture; 0 when not given. */
    private int slow;

    private PictureOptions() {
    }

    /** Parses words written {@code key=value}, each key at most once; null when they are wrong. Empty for none. */
    public static PictureOptions parse(List<String> words) {
        PictureOptions options = new PictureOptions();
        for (String word : words) {
            int eq = word.indexOf('=');
            if (eq <= 0 || !options.take(word.substring(0, eq), word.substring(eq + 1))) {
                return null;
            }
        }
        return options.fitTogether() ? options : null;
    }

    /** A tolerance needs a colour, a burst its distance and the other way round, a clip a burst, and slow a clip. */
    private boolean fitTogether() {
        return !(toleranceGiven && colors.isEmpty()) && (burst > 0) == (every > 0)
                && (clips.isEmpty() || burst > 0) && (slow == 0 || !clips.isEmpty());
    }

    /** The same from one text, the words separated by one space, as the message to the client has them. */
    public static PictureOptions parseText(String text) {
        List<String> words = new ArrayList<String>();
        if (!text.isEmpty()) {
            Collections.addAll(words, text.split(" ", -1));
        }
        return parse(words);
    }

    private boolean take(String key, String value) {
        if (FIND.equals(key)) {
            return colors.isEmpty() && readColors(value);
        }
        if (TOLERANCE.equals(key)) {
            if (toleranceGiven || !TOLERANCES.matcher(value).matches()) {
                return false;
            }
            toleranceGiven = true;
            tolerance = Integer.parseInt(value);
            return true;
        }
        if (REGION.equals(key)) {
            return region == null && readRegion(value);
        }
        if (BURST.equals(key)) {
            return burst == 0 && (burst = count(value, 2, 100)) > 0;
        }
        if (EVERY.equals(key)) {
            return every == 0 && (every = count(value, 1, 20)) > 0;
        }
        if (SLOW.equals(key)) {
            return slow == 0 && (slow = count(value, 1, 20)) > 0;
        }
        if (CAMERA.equals(key)) {
            return camera == null && readCamera(value);
        }
        return CLIP.equals(key) && clips.isEmpty() && readClips(value);
    }

    /** A whole number between these, or 0 for anything else. */
    private static int count(String value, int min, int max) {
        int read = COUNT.matcher(value).matches() ? Integer.parseInt(value) : 0;
        return read >= min && read <= max ? read : 0;
    }

    private boolean readCamera(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length != CAMERA_LIMITS.length) {
            return false;
        }
        double[] read = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            if (!CAMERA_NUMBER.matcher(parts[i]).matches()) {
                return false;
            }
            read[i] = Double.parseDouble(parts[i]);
            if (read[i] < CAMERA_LIMITS[i][0] || read[i] > CAMERA_LIMITS[i][1]) {
                return false;
            }
        }
        camera = read;
        return true;
    }

    private boolean readClips(String value) {
        List<String> read = new ArrayList<String>();
        for (String one : value.split(",", -1)) {
            if (!CLIP_FORMATS.contains(one) || read.contains(one)) {
                return false;
            }
            read.add(one);
        }
        clips = Collections.unmodifiableList(read);
        return true;
    }

    private boolean readColors(String value) {
        List<Integer> read = new ArrayList<Integer>();
        for (String one : value.split(",", -1)) {
            Integer color = parseColor(one);
            if (color == null || read.contains(color) || read.size() == MAX_COLORS) {
                return false;
            }
            read.add(color);
        }
        colors = Collections.unmodifiableList(read);
        return true;
    }

    private boolean readRegion(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length != 4) {
            return false;
        }
        int[] read = new int[4];
        for (int i = 0; i < 4; i++) {
            if (!POINT.matcher(parts[i]).matches()) {
                return false;
            }
            read[i] = Integer.parseInt(parts[i]);
            if (read[i] > MAX_POINT || (i >= 2 && read[i] == 0)) {
                return false;
            }
        }
        region = read;
        return true;
    }

    /** {@code #RRGGBB} as a number; null for anything else. */
    public static Integer parseColor(String text) {
        return text != null && COLOR.matcher(text).matches() ? Integer.valueOf(text.substring(1), 16) : null;
    }

    /** A colour as it is written everywhere: {@code #RRGGBB} in capitals. */
    public static String colorText(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /** Whether nothing is asked beyond the picture. */
    public boolean isEmpty() {
        return !measures() && burst == 0 && camera == null;
    }

    /** Whether the picture is to be measured. */
    public boolean measures() {
        return !colors.isEmpty() || region != null;
    }

    /** How many pictures; 0 for a single one, which is not a burst. */
    public int getBurst() {
        return burst;
    }

    /** The client ticks from one picture of a burst to the next. */
    public int getEvery() {
        return every;
    }

    /** Yaw from where the player looks, pitch and distance in blocks; null for the player's own view. */
    public double[] getCamera() {
        return camera == null ? null : camera.clone();
    }

    /** The camera as it was asked; empty for none. */
    public String cameraText() {
        return camera == null ? "" : number(camera[0]) + "," + number(camera[1]) + "," + number(camera[2]);
    }

    /** The files to make of a burst, each format once; empty for none. */
    public List<String> getClips() {
        return clips;
    }

    /** How long a clip shows each picture: as long as it took in the game, times {@code slow}. */
    public int shownMillis() {
        return every * TICK_MILLIS * Math.max(1, slow);
    }

    private static String number(double value) {
        // Without a sign of its own for zero, and without digits that say nothing.
        return value == 0 ? "0" : new BigDecimal(Double.toString(value)).stripTrailingZeros().toPlainString();
    }

    public List<Integer> getColors() {
        return colors;
    }

    public int getTolerance() {
        return tolerance;
    }

    /** Left, top, width and height in GUI points; null when the whole picture is meant. */
    public int[] getRegion() {
        return region == null ? null : region.clone();
    }

    /** The words {@link #parseText} reads back into the same options; empty for none. */
    public String toText() {
        StringBuilder out = new StringBuilder();
        for (Integer color : colors) {
            out.append(out.length() == 0 ? FIND + "=" : ",").append(colorText(color));
        }
        if (tolerance != 0) {
            out.append(' ').append(TOLERANCE).append('=').append(tolerance);
        }
        if (region != null) {
            out.append(out.length() == 0 ? "" : " ").append(REGION).append('=').append(region[0]).append(',')
                    .append(region[1]).append(',').append(region[2]).append(',').append(region[3]);
        }
        if (burst > 0) {
            word(out, BURST, Integer.toString(burst));
            word(out, EVERY, Integer.toString(every));
        }
        if (camera != null) {
            word(out, CAMERA, cameraText());
        }
        if (!clips.isEmpty()) {
            word(out, CLIP, String.join(",", clips));
        }
        if (slow > 0) {
            word(out, SLOW, Integer.toString(slow));
        }
        return out.toString();
    }

    private static void word(StringBuilder out, String key, String value) {
        out.append(out.length() == 0 ? "" : " ").append(key).append('=').append(value);
    }
}
