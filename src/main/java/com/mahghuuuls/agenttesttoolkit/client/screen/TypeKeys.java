package com.mahghuuuls.agenttesttoolkit.client.screen;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The key codes {@code client type} sends: those of the editing keys it presses by name, and the
 * key a person presses for each character of a text on a US keyboard layout. Pure, so the tables
 * are tested without a game. The codes are the keyboard library's own, the ones a screen and a
 * text field compare a key with; they are the same on LWJGL 2 and on Cleanroom's bridge. The
 * editing keys' names are those of {@code ScreenOptions.TYPE_KEYS}, which parses them.
 *
 * <p>A capital letter or a shifted symbol has the code of its key; Shift is not held, since the
 * character itself travels with the key, and a screen types the character it is given.
 */
public final class TypeKeys {

    private static final Map<String, Integer> CODES = codes();
    /** The US layout's keys, by character; index is the character, 0 for none. */
    private static final int[] CHARACTER_KEYS = characterKeys();

    private TypeKeys() {
    }

    private static Map<String, Integer> codes() {
        Map<String, Integer> codes = new LinkedHashMap<String, Integer>();
        codes.put("backspace", 14);
        codes.put("delete", 211);
        codes.put("enter", 28);
        codes.put("escape", 1);
        codes.put("tab", 15);
        codes.put("left", 203);
        codes.put("right", 205);
        codes.put("up", 200);
        codes.put("down", 208);
        codes.put("home", 199);
        codes.put("end", 207);
        return Collections.unmodifiableMap(codes);
    }

    private static int[] characterKeys() {
        int[] keys = new int[128];
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        int[] firstCodes = {16, 30, 44};
        for (int row = 0; row < rows.length; row++) {
            for (int i = 0; i < rows[row].length(); i++) {
                char letter = rows[row].charAt(i);
                keys[letter] = firstCodes[row] + i;
                keys[Character.toUpperCase(letter)] = firstCodes[row] + i;
            }
        }
        // The digit row: 1 to 9 are codes 2 to 10, 0 is 11; the shifted symbols share the keys.
        String digits = "1234567890";
        String shifted = "!@#$%^&*()";
        for (int i = 0; i < digits.length(); i++) {
            keys[digits.charAt(i)] = 2 + i;
            keys[shifted.charAt(i)] = 2 + i;
        }
        put(keys, "-_", 12);
        put(keys, "=+", 13);
        put(keys, "[{", 26);
        put(keys, "]}", 27);
        put(keys, ";:", 39);
        put(keys, "'\"", 40);
        put(keys, "`~", 41);
        put(keys, "\\|", 43);
        put(keys, ",<", 51);
        put(keys, ".>", 52);
        put(keys, "/?", 53);
        keys[' '] = 57;
        return keys;
    }

    private static void put(int[] keys, String characters, int code) {
        for (int i = 0; i < characters.length(); i++) {
            keys[characters.charAt(i)] = code;
        }
    }

    /** The key code of the named editing key; 0 for a name that is not one. */
    public static int code(String name) {
        Integer code = name == null ? null : CODES.get(name);
        return code == null ? 0 : code.intValue();
    }

    /** Every editing key name the table knows, in its order. */
    public static java.util.Set<String> names() {
        return CODES.keySet();
    }

    /**
     * The key a person presses for this character on a US layout; 0 for a character no key of that
     * layout gives, such as a letter with an accent, which then travels on its own.
     */
    public static int keyOf(char character) {
        return character < CHARACTER_KEYS.length ? CHARACTER_KEYS[character] : 0;
    }
}
