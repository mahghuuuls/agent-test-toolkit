package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What a picture request asks beyond its label, delay and {@code hide}: the colours to count in
 * it and the region to read. The one owner of these words, their limits and which go together;
 * the server's command and the client both parse them here, so neither takes what the other
 * refuses. Pure.
 */
public final class PictureOptions {

    public static final String FIND = "find";
    public static final String TOLERANCE = "tolerance";
    public static final String REGION = "region";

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
        return options.toleranceGiven && options.colors.isEmpty() ? null : options;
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
        return REGION.equals(key) && region == null && readRegion(value);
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
        return colors.isEmpty() && region == null;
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
        return out.toString();
    }
}
