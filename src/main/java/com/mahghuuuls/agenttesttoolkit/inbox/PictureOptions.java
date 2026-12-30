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
 * it and the region to read, a burst of pictures, the side it is taken from, the clips made of
 * a burst and the land it waits for. The one owner of these words, their limits and which go together;
 * the server's command and the client both parse them here, so neither takes what the other
 * refuses. Pure.
 */
public final class PictureOptions {

    public static final String FIND = "find";
    public static final String TOLERANCE = "tolerance";
    public static final String REGION = "region";
    public static final String ANCHOR = "anchor";
    public static final String BURST = "burst";
    public static final String EVERY = "every";
    public static final String CAMERA = "camera";
    public static final String CLIP = "clip";
    public static final String SLOW = "slow";
    /** The land that must be there before the picture, and how long it is waited for. */
    public static final String LAND = "land";
    public static final String LAND_TICKS = "landTicks";
    /** {@code refuseInBlock=true}: no picture is saved when a block hides its view. */
    public static final String REFUSE_IN_BLOCK = "refuseInBlock";
    /** The client's reason for such a picture, alone or at the end of what a burst says. */
    public static final String REASON_IN_BLOCK = "inBlock";
    public static final int DEFAULT_LAND_TICKS = 200;
    /** Chunks across the widest land a client can have: 32 on each side of the player's own. */
    static final int MAX_LAND_CHUNKS = 65;
    private static final int MAX_LAND_BLOCK = 30000000;
    private static final Pattern LAND_BLOCK = Pattern.compile("0|-?[1-9][0-9]{0,7}");
    private static final Pattern LAND_WAIT = Pattern.compile("[1-9][0-9]{0,2}|1[01][0-9]{2}|1200");

    public static final String CLIP_MP4 = "mp4";
    public static final String CLIP_GIF = "gif";
    public static final String CLIP_SHEET = "sheet";

    /** Where a region may be counted from: three columns in each of three rows, left to right, top to bottom. */
    private static final List<String> ANCHORS = Collections.unmodifiableList(Arrays.asList(
            "top_left", "top_center", "top_right", "center_left", "center", "center_right",
            "bottom_left", "bottom_center", "bottom_right"));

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
    private static final Pattern POINT = Pattern.compile("0|-?[1-9][0-9]{0,4}");

    private List<Integer> colors = Collections.emptyList();
    private int tolerance;
    /** Whether {@code tolerance} was written, also as 0: without a colour to find it is refused. */
    private boolean toleranceGiven;
    private int[] region;
    /** One of {@link #ANCHORS}; null when the region is counted from the top left corner, as without one. */
    private String anchor;
    /** The number of pictures and their distance in ticks; 0 for a single picture. */
    private int burst;
    private int every;
    private double[] camera;
    private List<String> clips = Collections.emptyList();
    /** How many times longer a clip shows each picture; 0 when not given. */
    private int slow;
    /** The two corners of the land, in blocks, as they were asked; null when none was. */
    private int[] land;
    /** 0 when not given. */
    private int landTicks;
    private boolean refuseInBlock;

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

    /**
     * An anchor needs a region, and only with one may the region start left of or above its point.
     * A tolerance needs a colour, a burst its distance and the other way round, a clip a burst, and slow a clip.
     */
    private boolean fitTogether() {
        return (anchor == null ? region == null || region[0] >= 0 && region[1] >= 0 : region != null)
                && !(toleranceGiven && colors.isEmpty()) && (burst > 0) == (every > 0)
                && (clips.isEmpty() || burst > 0) && (slow == 0 || !clips.isEmpty())
                && (landTicks == 0 || land != null);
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
        if (ANCHOR.equals(key)) {
            if (anchor != null || !ANCHORS.contains(value)) {
                return false;
            }
            anchor = value;
            return true;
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
        if (LAND.equals(key)) {
            return land == null && readLand(value);
        }
        if (LAND_TICKS.equals(key)) {
            if (landTicks != 0 || !LAND_WAIT.matcher(value).matches()) {
                return false;
            }
            landTicks = Integer.parseInt(value);
            return true;
        }
        if (REFUSE_IN_BLOCK.equals(key)) {
            return !refuseInBlock && (refuseInBlock = "true".equals(value));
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

    /** One point, or two opposite corners. */
    private boolean readLand(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length != 2 && parts.length != 4) {
            return false;
        }
        int[] read = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            if (!LAND_BLOCK.matcher(parts[i]).matches()) {
                return false;
            }
            read[i] = Integer.parseInt(parts[i]);
            if (Math.abs(read[i]) > MAX_LAND_BLOCK) {
                return false;
            }
        }
        land = read;
        int[] chunks = getLandChunks();
        return chunks[2] - chunks[0] < MAX_LAND_CHUNKS && chunks[3] - chunks[1] < MAX_LAND_CHUNKS;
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
            if (Math.abs(read[i]) > MAX_POINT || (i >= 2 && read[i] <= 0)) {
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
        return !measures() && burst == 0 && camera == null && land == null && !refuseInBlock;
    }

    /** Whether a picture whose view a block hides is refused rather than saved. */
    public boolean isRefuseInBlock() {
        return refuseInBlock;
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

    /**
     * The chunks that must be there before the picture: the lowest x and z, then the highest, both
     * included; null when none were asked.
     */
    public int[] getLandChunks() {
        if (land == null) {
            return null;
        }
        int x2 = land.length == 4 ? land[2] : land[0];
        int z2 = land.length == 4 ? land[3] : land[1];
        return new int[] {Math.min(land[0], x2) >> 4, Math.min(land[1], z2) >> 4,
                Math.max(land[0], x2) >> 4, Math.max(land[1], z2) >> 4};
    }

    /** How many client ticks after its delay a picture waits for its land. */
    public int getLandTicks() {
        return landTicks == 0 ? DEFAULT_LAND_TICKS : landTicks;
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

    /**
     * Left, top, width and height in GUI points, as they were asked: left and top are counted from
     * the anchor when there is one. Null when the whole picture is meant.
     */
    public int[] getRegion() {
        return region == null ? null : region.clone();
    }

    /** The point the region is counted from; null when none was given, which is the top left corner. */
    public String getAnchor() {
        return anchor;
    }

    /**
     * The region as a place in a picture of this size in GUI points; null when none was asked. The
     * middle is the size halved and rounded down, as the game itself places its hotbar and
     * crosshair, so a HUD measured from the middle is found at the same numbers at every size.
     */
    public int[] regionIn(int guiWidth, int guiHeight) {
        if (region == null || anchor == null) {
            return getRegion();
        }
        int at = ANCHORS.indexOf(anchor);
        return new int[] {along(at % 3, guiWidth) + region[0], along(at / 3, guiHeight) + region[1],
                region[2], region[3]};
    }

    /** The start, the middle or the end of a side of this length. */
    private static int along(int third, int size) {
        return third == 0 ? 0 : third == 1 ? size / 2 : size;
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
        if (anchor != null) {
            word(out, ANCHOR, anchor);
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
        if (land != null) {
            StringBuilder corners = new StringBuilder();
            for (int block : land) {
                corners.append(corners.length() == 0 ? "" : ",").append(block);
            }
            word(out, LAND, corners.toString());
        }
        if (landTicks > 0) {
            word(out, LAND_TICKS, Integer.toString(landTicks));
        }
        if (refuseInBlock) {
            word(out, REFUSE_IN_BLOCK, "true");
        }
        return out.toString();
    }

    private static void word(StringBuilder out, String key, String value) {
        out.append(out.length() == 0 ? "" : " ").append(key).append('=').append(value);
    }
}
