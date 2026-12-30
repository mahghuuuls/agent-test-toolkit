package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A key binding's registered name as a step's words write it: plain, or in double quotes when it
 * has a character a plain word cannot carry, such as a space.
 *
 * <p>Commands arrive split at their spaces, so the words of a quoted name are put together again
 * once, in {@link #join}, and the quotes stay on that one word: joined into a line again, as an
 * inbox request is, it still reads the same. A quote or a backslash inside the name is written
 * with a backslash before it.
 */
public final class QuotedName {

    private static final int MAX_LENGTH = 128;
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_.:\\-]{1," + MAX_LENGTH + "}");
    /** The steps whose next word is a key's name. */
    private static final List<String> STEPS = Arrays.asList(InputOptions.KEY, InputOptions.KEYS, ClientWaitOptions.AWAIT);

    private QuotedName() {
    }

    /** The name a word stands for; null when the word is none. */
    public static String read(String word) {
        if (word == null) {
            return null;
        }
        if (PLAIN.matcher(word).matches()) {
            return word;
        }
        if (word.length() < 3 || word.charAt(0) != '"' || !isClosed(word)) {
            return null;
        }
        StringBuilder name = new StringBuilder();
        for (int i = 1; i < word.length() - 1; i++) {
            char c = word.charAt(i);
            if (c == '\\' && i + 1 < word.length() - 1) {
                c = word.charAt(++i);
            } else if (c == '"') {
                return null;
            }
            if (Character.isISOControl(c)) {
                return null;
            }
            name.append(c);
        }
        return name.length() > MAX_LENGTH ? null : name.toString();
    }

    /** The word that {@link #read} gives this name for. */
    public static String write(String name) {
        return isPlain(name) ? name : '"' + name.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    public static boolean isPlain(String name) {
        return PLAIN.matcher(name).matches();
    }

    /** The words of a client step, {@code for <player>} before it or not, with a quoted key name as one word. */
    public static String[] join(String[] words) {
        int at = nextWord(words, 0);
        if (at >= 0 && "for".equalsIgnoreCase(words[at])) {
            at = nextWord(words, nextWord(words, at + 1) + 1);
        }
        if (at < 0 || !STEPS.contains(words[at].toLowerCase(Locale.ROOT))) {
            return words;
        }
        int from = nextWord(words, at + 1);
        if (from < 0 || !words[from].startsWith("\"")) {
            return words;
        }
        StringBuilder name = new StringBuilder(words[from]);
        int to = from;
        while (!isClosed(name)) {
            if (++to == words.length) {
                return words;
            }
            name.append(' ').append(words[to]);
        }
        List<String> out = new ArrayList<String>(Arrays.asList(words).subList(0, from));
        out.add(name.toString());
        out.addAll(Arrays.asList(words).subList(to + 1, words.length));
        return out.toArray(new String[0]);
    }

    /** The words after a request line's first one, a quoted key name kept as it is written, its spaces included. */
    static String[] argumentsOf(String line) {
        List<String> out = new ArrayList<String>();
        String[] words = line.split(" ");
        for (String word : join(Arrays.copyOfRange(words, 1, words.length))) {
            if (!word.isEmpty()) {
                out.add(word);
            }
        }
        return out.toArray(new String[0]);
    }

    private static int nextWord(String[] words, int from) {
        for (int i = Math.max(from, 0); i < words.length; i++) {
            if (!words[i].isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /** Whether a text that begins with a quote ends with its closing one. */
    private static boolean isClosed(CharSequence text) {
        boolean escaped = false;
        for (int i = 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!escaped && c == '"') {
                return i == text.length() - 1;
            }
            escaped = !escaped && c == '\\';
        }
        return false;
    }
}
