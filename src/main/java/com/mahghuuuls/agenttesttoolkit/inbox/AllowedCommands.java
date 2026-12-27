package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The commands of other mods that a person lets the inboxes run, and the one rule that decides
 * about a word: it is on the list, some mod's command has it, and it is no command of the game, of
 * Forge or of the toolkit.
 *
 * <p>Pure: the server's commands come in as names with the class behind each. Upper and lower case
 * never decide. One leading slash of an entry is the chat's, as one of a request is; any further one
 * belongs to the name, since some mods register names such as {@code /wand}, typed {@code //wand}.
 */
public final class AllowedCommands {

    /** Refused: the word is a command of the game or of Forge, or has the name of one. */
    public static final String REASON_GAME_COMMAND = "gameCommand";
    /** Refused: the word is on the list, and no command has that name. */
    public static final String REASON_UNKNOWN_COMMAND = "unknownCommand";
    /** On the list for nothing: the inbox has the word itself, and its own words win. */
    static final String INBOX_WORD = "inboxWord";
    /** On the list for nothing: the toolkit's own command never runs this way. */
    static final String TOOLKIT_COMMAND = "toolkitCommand";

    private static final String TOOLKIT = "com.mahghuuuls.agenttesttoolkit.";
    private static final List<String> GAME = Arrays.asList("net.minecraft.", "net.minecraftforge.");

    /**
     * The names and short names of the commands of the game and of Forge. Kept here as well as
     * read from the server, since a mod may put its own command in the place of one: a person who
     * lists {@code give} would then not know which of the two they allowed.
     */
    private static final Set<String> GAME_NAMES = new HashSet<String>(Arrays.asList("?", "advancement", "ban",
            "ban-ip", "banlist", "blockdata", "clear", "clone", "debug", "defaultgamemode", "deop", "difficulty",
            "effect", "enchant", "entitydata", "execute", "fill", "forge", "function", "gamemode", "gamerule", "give",
            "help", "kick", "kill", "list", "locate", "me", "msg", "op", "pardon", "pardon-ip", "particle",
            "playsound", "publish", "recipe", "reload", "replaceitem", "save-all", "save-off", "save-on", "say",
            "scoreboard", "seed", "setblock", "setidletimeout", "setworldspawn", "spawnpoint", "spreadplayers",
            "stats", "stop", "stopsound", "summon", "teleport", "tell", "tellraw", "testfor", "testforblock",
            "testforblocks", "time", "title", "toggledownfall", "tp", "trigger", "w", "weather", "whitelist",
            "worldborder", "xp"));

    private final Set<String> names;

    private AllowedCommands(Set<String> names) {
        this.names = names;
    }

    /** The list as a person wrote it; empty entries are none. */
    public static AllowedCommands of(List<String> entries) {
        Set<String> names = new LinkedHashSet<String>();
        for (String entry : entries) {
            String name = plain(entry);
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return new AllowedCommands(names);
    }

    private static String plain(String word) {
        String name = word.trim().toLowerCase(Locale.ROOT);
        return name.startsWith("/") ? name.substring(1).trim() : name;
    }

    /** What the rule says about one word: the command to run by the name it is registered with, or the refusal. */
    public static final class Verdict {
        private final String command;
        private final String refusal;

        private Verdict(String command, String refusal) {
            this.command = command;
            this.refusal = refusal;
        }

        /** The registered name of the command to run; null when refused. */
        public String getCommand() {
            return command;
        }

        /** One of the refusal reasons; null when the command may run. */
        public String getRefusal() {
            return refusal;
        }
    }

    /**
     * Decides about the first word of a request that is none of the inbox's own.
     *
     * @param word       the word without the chat's slash, which the request's parser has taken off:
     *                   a second one taken off here would judge another command than the one asked
     * @param registered every name and short name of the server's commands, with the class of its command
     */
    public Verdict judge(String word, Map<String, String> registered) {
        String name = word.toLowerCase(Locale.ROOT);
        if (!names.contains(name)) {
            return new Verdict(null, InboxRequest.REASON_VERB_NOT_ALLOWED);
        }
        String command = find(name, registered);
        String owner = command == null ? "" : registered.get(command);
        if (owner.startsWith(TOOLKIT)) {
            // The inbox's own words are the way to the toolkit; its root would open all the others.
            return new Verdict(null, InboxRequest.REASON_VERB_NOT_ALLOWED);
        }
        if (isGame(owner) || isGameName(name, registered)) {
            return new Verdict(null, REASON_GAME_COMMAND);
        }
        return command == null ? new Verdict(null, REASON_UNKNOWN_COMMAND) : new Verdict(command, null);
    }

    /** The commands on the list that a request can run now, each as a request writes it. */
    public List<String> usable(Map<String, String> registered) {
        List<String> usable = new ArrayList<String>();
        for (String name : names) {
            Verdict verdict = judge(name, registered);
            if (verdict.getCommand() != null && !InboxRequest.isOwnWord(name)) {
                usable.add(written(verdict.getCommand()));
            }
        }
        return usable;
    }

    /** The entries that never run anything, each with its reason, such as {@code op (gameCommand)}. */
    public List<String> useless(Map<String, String> registered) {
        List<String> useless = new ArrayList<String>();
        for (String name : names) {
            Verdict verdict = judge(name, registered);
            // Not named by its command's class alone, since devtool is one of the inbox's words too.
            String why = InboxRequest.REASON_VERB_NOT_ALLOWED.equals(verdict.getRefusal()) ? TOOLKIT_COMMAND
                    : InboxRequest.isOwnWord(name) ? INBOX_WORD : verdict.getRefusal();
            if (why != null) {
                useless.add(written(name) + " (" + why + ")");
            }
        }
        return useless;
    }

    /** A name with a slash of its own needs the chat's slash before it, or that one is taken for the chat's. */
    private static String written(String name) {
        return name.startsWith("/") ? "/" + name : name;
    }

    public boolean isEmpty() {
        return names.isEmpty();
    }

    private static String find(String name, Map<String, String> registered) {
        if (registered.containsKey(name)) {
            return name;
        }
        for (String other : registered.keySet()) {
            if (other.equalsIgnoreCase(name)) {
                return other;
            }
        }
        return null;
    }

    private static boolean isGame(String owner) {
        for (String start : GAME) {
            if (owner.startsWith(start)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isGameName(String name, Map<String, String> registered) {
        // The form of newer versions of the game, for the same command.
        String bare = name.startsWith("minecraft:") ? name.substring("minecraft:".length()) : name;
        String command = find(bare, registered);
        return GAME_NAMES.contains(bare) || command != null && isGame(registered.get(command));
    }
}
