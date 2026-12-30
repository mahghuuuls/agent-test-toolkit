package com.mahghuuuls.agenttesttoolkit.client.look;

import java.util.Locale;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

/**
 * Which key marks what the player looks at. The entry in the Controls menu decides when it has a key;
 * only while it is empty does the setting name one, and never one that another key binding has: the
 * toolkit is a guest in a pack and takes no key from it. Pure.
 */
final class LookKey {

    static final String AUTO = "auto";
    static final String NONE = "none";
    /** What {@code auto} means in a game that an agent prepared for its requests. */
    static final String AUTO_KEY = "F9";
    static final String REASON_IN_USE = "keyInUse";
    static final String REASON_UNKNOWN = "unknownKey";
    /** The key library's number for no key. */
    static final int NO_KEY = 0;

    /** The key beside the Controls entry; {@link #NO_KEY} for none. */
    final int code;
    /** The name asked for; null when none was. */
    final String name;
    /** Why that key is not taken; null when it is, or when none was asked. */
    final String reason;
    /** The key binding that has it; null unless it is in use. */
    final String usedBy;

    private LookKey(int code, String name, String reason, String usedBy) {
        this.code = code;
        this.name = name;
        this.reason = reason;
        this.usedBy = usedBy;
    }

    /**
     * @param controls the key of the entry in the Controls menu
     * @param setting  the configuration's {@code lookKey}
     * @param prepared whether the client takes requests, as agents set it in their test games
     * @param codes    a key's number by its name; {@link #NO_KEY} for an unknown one
     * @param users    the name of another key binding on a key; null for none
     */
    static LookKey choose(int controls, String setting, boolean prepared, ToIntFunction<String> codes,
                          IntFunction<String> users) {
        String asked = setting.trim();
        if (AUTO.equalsIgnoreCase(asked)) {
            asked = prepared ? AUTO_KEY : NONE;
        }
        if (controls != NO_KEY || asked.isEmpty() || NONE.equalsIgnoreCase(asked)) {
            return new LookKey(NO_KEY, null, null, null);
        }
        String name = asked.toUpperCase(Locale.ROOT);
        int code = codes.applyAsInt(name);
        if (code == NO_KEY) {
            return new LookKey(NO_KEY, name, REASON_UNKNOWN, null);
        }
        String user = users.apply(code);
        return user == null ? new LookKey(code, name, null, null) : new LookKey(NO_KEY, name, REASON_IN_USE, user);
    }

    /** Two choices that the log need not tell apart have the same text. */
    @Override
    public String toString() {
        return code + " " + name + " " + reason + " " + usedBy;
    }
}
