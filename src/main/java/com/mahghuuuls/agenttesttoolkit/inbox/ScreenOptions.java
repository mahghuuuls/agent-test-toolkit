package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of one step on the open screen, parsed and bounded: what the screen shows, a click
 * on a slot, a button or a position, a scroll, the tooltip of a slot in an open container, a
 * hover of the game's pointer over a point, the pointer parked or let go, text or an editing key
 * typed into the open screen, and a mod's config screen opened.
 *
 * <p>Pure, beside {@link PlayerActionOptions} and {@link InputOptions} for the same reason: the
 * command, the inbox's {@code client} verb and the network message's own check read the same
 * words.
 */
public final class ScreenOptions {

    /** Describe the open screen, its buttons and its slots. */
    public static final String SCREEN = "screen";
    /** Click a slot, a button or a position on the open screen. */
    public static final String CLICK = "click";
    /** Turn the mouse wheel over the open screen. */
    public static final String SCROLL = "scroll";
    /** With {@link #CONTAINER}: the tooltip of a slot in the open container. */
    public static final String TOOLTIP = PlayerActionOptions.TOOLTIP;
    /** Hold the game's pointer over a point of the open screen for some ticks. */
    public static final String HOVER = "hover";
    /** Park the game's pointer at a free corner of the open screen, or let it go. */
    public static final String POINTER = "pointer";
    /** Type text, or press an editing key, on the open screen. */
    public static final String TYPE = "type";
    /** Open the config screen a mod offers in the Mods list. */
    public static final String CONFIG = "config";

    /** The steps, in the order the usage text lists them. */
    public static final List<String> STEPS = Collections.unmodifiableList(
            Arrays.asList(SCREEN, CLICK, SCROLL, TOOLTIP, HOVER, POINTER, TYPE, CONFIG));

    /**
     * Wait until a screen is open that is a class, or any screen: the word the server sends for
     * {@code client await screen}, which owns its bounds and its wait. Not among {@link #STEPS}
     * and never read from typed words ({@link #read}): only the network message carries it
     * ({@link #parse}).
     */
    public static final String SCREEN_WAIT = "screenWait";
    /** A screen wait's ticks when not told: ten seconds. */
    public static final int DEFAULT_SCREEN_WAIT_TICKS = 200;
    /** The longest screen wait, in client ticks: ten minutes. */
    public static final int MAX_SCREEN_WAIT_TICKS = 12000;

    /**
     * The editing keys {@code type key=} names, in the order the usage text lists them. The one
     * list of their names: the client's table of their key codes covers exactly these.
     */
    public static final List<String> TYPE_KEYS = Collections.unmodifiableList(Arrays.asList(
            "backspace", "delete", "enter", "escape", "tab", "left", "right", "up", "down", "home", "end"));

    /** The word after {@code tooltip} that makes it this step rather than the inventory view. */
    public static final String CONTAINER = "container";
    /** What a click names. */
    public static final String SLOT = "slot";
    public static final String BUTTON = "button";
    public static final String AT = "at";

    /** The ways a slot is clicked; {@code key=<1-9>} is the fourth, kept as {@link #KEY}. */
    public static final String LEFT = "left";
    public static final String RIGHT = "right";
    public static final String SHIFT = "shift";
    public static final String KEY = "key";

    /** {@code pointer}'s two words. */
    public static final String PARK = "park";
    public static final String RELEASE = "release";

    public static final String OPTION_EXPECT = "expect";
    /** A click's route: {@link #ROUTE_QUEUE} or {@link #ROUTE_DIRECT}; the client's default when not given. */
    public static final String OPTION_ROUTE = "route";
    /** Through the mouse queue, with the game's pointer held at the point. */
    public static final String ROUTE_QUEUE = "queue";
    /** Through the screen's own click handling only, as before the queue existed. */
    public static final String ROUTE_DIRECT = "direct";
    /** A hover's length in client ticks. */
    public static final String OPTION_TICKS = "ticks";
    /** A hover's expected tooltip item, or {@link #ITEM_NONE} for a tooltip without one. */
    public static final String OPTION_ITEM = "item";
    /** Where a slot named by its item is looked for: {@link #CONTAINER} or {@link #IN_PLAYER}. */
    public static final String OPTION_IN = "in";
    public static final String IN_PLAYER = "player";
    /** Which of several slots with the item, counted from 1. */
    public static final String OPTION_NTH = "nth";
    /** A hover that leaves the pointer parked when it ends. */
    public static final String OPTION_PARK = "park";
    /**
     * A hover that compares what it saw with {@code item=} and records the match, but never fails
     * on it, so a bundle can look at several points and go on.
     */
    public static final String OPTION_PROBE = "probe";
    /**
     * The {@code detail} of the {@code badArguments} refusal of {@code probe=true} without
     * {@code item=}: a probe compares with the expected item, so without one it has nothing to say.
     */
    public static final String DETAIL_PROBE_NEEDS_ITEM = "probeNeedsItem";
    /** {@code item=none}: the tooltip expected is one without an item, such as a button's hint. */
    public static final String ITEM_NONE = "none";
    /** {@code type key=<name>}: an editing key rather than text. */
    public static final String OPTION_KEY = "key";
    /** How many times {@code type key=} presses its key. */
    public static final String OPTION_TIMES = "times";
    /** A button named by its label rather than its id. */
    public static final String OPTION_LABEL = "label";

    /** The highest slot number taken; a large modded container stays well below it. */
    public static final int MAX_SLOT = 999;
    /** The farthest position taken, in the screen's GUI units. */
    public static final int MAX_POSITION = 8192;
    /** The most notches one scroll turns, either way. */
    public static final int MAX_SCROLL = 50;
    /** The longest button label. */
    public static final int MAX_LABEL = 128;
    /** The longest screen class name for {@code expect}. */
    public static final int MAX_CLASS_NAME = 200;
    /** A hover's ticks when not told: about a second. */
    public static final int DEFAULT_HOVER_TICKS = 20;
    /** The longest hover, in client ticks: ten seconds. */
    public static final int MAX_HOVER_TICKS = 200;
    /** The longest item id for {@code item=}. */
    public static final int MAX_ITEM_ID = 128;
    /** The longest text one {@code type} sends. */
    public static final int MAX_TYPE_TEXT = 256;
    /** The most presses one {@code type key=} makes. */
    public static final int MAX_TIMES = 100;

    private static final Pattern NUMBER = Pattern.compile("(?:0|[1-9][0-9]{0,3})");
    private static final Pattern SIGNED_NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]{0,9})");
    private static final Pattern HOTBAR_KEY = Pattern.compile("key=[1-9]");
    private static final Pattern CLASS_NAME = Pattern.compile(
            "[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*");
    /** 1 to 999 without leading zeros; the bound is checked after. */
    private static final Pattern HOVER_TICKS = Pattern.compile("[1-9][0-9]{0,2}");
    /** 1 to 99999 without leading zeros; {@link #isScreenWaitTicks} checks the bound after. */
    private static final Pattern SCREEN_WAIT_TICKS = Pattern.compile("[1-9][0-9]{0,4}");
    /** A registry id as the game writes it: a namespace, a colon, a path. */
    private static final Pattern ITEM_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    /** An item id that a damage value may follow. */
    private static final Pattern SLOT_ITEM = Pattern.compile("([a-z0-9_.-]+:[a-z0-9_./-]+)(?::([0-9]{1,9}))?");
    /** 1 to 999 without leading zeros; the bound is checked after. */
    private static final Pattern TIMES = Pattern.compile("[1-9][0-9]{0,2}");
    /** A mod id as a mod declares it. */
    private static final Pattern MOD_ID = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private final String step;
    /** For a click: {@code slot}, {@code button} or {@code at}; empty otherwise. */
    private String target = "";
    /** The slot for a slot click or a container tooltip. */
    private int slot = -1;
    /** For a slot named by its item: the item; empty for a slot named by its number. */
    private String slotItem = "";
    private int slotDamage = -1;
    private String slotIn = "";
    private int slotNth;
    /** For a slot click: left, right, shift or key; for a click at a position: left or right. */
    private String mouse = LEFT;
    /** For a slot click with a number key: 1 to 9. */
    private int hotbarKey;
    /** For a button: its id, when it is not named by its label. */
    private int buttonId;
    /** For a button: its exact label; empty when named by id. */
    private String label = "";
    private int x;
    private int y;
    private int amount;
    /**
     * For a container tooltip: {@code advanced}, then the modifier keys; for a hover: the modifier
     * keys it holds throughout; for a click on a button or a point: the ones held while the screen
     * handles it; comma separated, in a fixed order.
     */
    private String keyWords = "";
    /** The screen class the step expects to find open; empty for any. */
    private String expect = "";
    /** For a click: {@code queue} or {@code direct}; empty for the client's default. */
    private String route = "";
    /** For a hover or a screen wait: its ticks. */
    private int ticks = DEFAULT_HOVER_TICKS;
    /** For a hover: the expected tooltip item, {@code none}, or empty for no expectation. */
    private String item = "";
    /** For a hover: park the pointer when it ends. */
    private boolean park;
    /** For a hover: compare and record, never fail on what was seen. */
    private boolean probe;
    /** For {@code pointer}: {@code park} or {@code release}. */
    private String pointerAction = "";
    /** For {@code type}: the text; empty for an editing key. */
    private String text = "";
    /** For {@code type key=}: the key's name; empty for text. */
    private String typeKey = "";
    /** For {@code type key=}: how many times it is pressed. */
    private int times = 1;
    /** For {@code config}: the mod's id. */
    private String modId = "";
    private final StepExtras extras = new StepExtras();

    private ScreenOptions(String step) {
        this.step = step;
    }

    /**
     * True for a word that may start a screen step as the network message carries it, the screen
     * wait included; {@code tooltip} is one only with {@code container}.
     */
    public static boolean isStep(String word) {
        return word != null && (STEPS.contains(word) || SCREEN_WAIT.equals(word));
    }

    /**
     * Parses the words of a screen message, as the server sends them: null when they do not form
     * one screen step, including a {@code tooltip} without {@code container}, which is the
     * inventory view's, and a probe without an expected item ({@link #read} names that one). The
     * screen wait is read here too, since only the server sends it.
     */
    public static ScreenOptions parse(String[] words) {
        if (words != null && words.length > 0 && SCREEN_WAIT.equals(words[0])) {
            return readWords(words);
        }
        return read(words).options;
    }

    /**
     * The screen wait {@code client await screen} sends: until a screen is open that is this class
     * or a subclass, or any screen for an empty class, for at most these client ticks. Null when
     * the class is not a class name or the ticks are out of bounds.
     *
     * @param screenClass the full class name; empty for any screen
     */
    public static ScreenOptions screenWait(String screenClass, int ticks) {
        if (screenClass == null || ticks < 1 || ticks > MAX_SCREEN_WAIT_TICKS
                || (!screenClass.isEmpty() && !isClassName(screenClass))) {
            return null;
        }
        ScreenOptions options = new ScreenOptions(SCREEN_WAIT);
        options.expect = screenClass;
        options.ticks = ticks;
        return options;
    }

    /**
     * A screen wait's ticks as written: 1 to {@link #MAX_SCREEN_WAIT_TICKS}, without leading zeros.
     * The one owner of the word and its bound, for the message and for {@code client await screen}.
     */
    public static boolean isScreenWaitTicks(String word) {
        return word != null && SCREEN_WAIT_TICKS.matcher(word).matches()
                && Integer.parseInt(word) <= MAX_SCREEN_WAIT_TICKS;
    }

    /** A full class name as {@code expect=} takes it: dotted Java names, at most {@link #MAX_CLASS_NAME} characters. */
    public static boolean isClassName(String value) {
        return value != null && value.length() <= MAX_CLASS_NAME && CLASS_NAME.matcher(value).matches();
    }

    /**
     * What words read as a screen step give: the step, or the refusal with what it lacks when
     * that can be said. The one reading of a step's words, so the command, the command inbox and
     * the client request channel refuse the same words the same way and name the same detail.
     */
    public static final class Reading {
        /** The step; null when the words are refused. */
        public final ScreenOptions options;
        /**
         * For refused words, what they lack when that can be said, such as
         * {@link #DETAIL_PROBE_NEEDS_ITEM}; null for a plain {@code badArguments} and for a step.
         */
        public final String detail;

        private Reading(ScreenOptions options, String detail) {
            this.options = options;
            this.detail = detail;
        }
    }

    /** Reads the words after {@code client} once: the step, or why it is refused. */
    public static Reading read(String[] words) {
        if (words != null && words.length > 0 && SCREEN_WAIT.equals(words[0])) {
            // Typed words never name the server's own screen wait; client await screen does.
            return new Reading(null, null);
        }
        // Before the parse, which would only say that the word is not an option.
        String bareWord = PlayerActionOptions.bareWordDetail(words);
        if (bareWord != null) {
            return new Reading(null, bareWord);
        }
        ScreenOptions options = readWords(words);
        if (options != null && options.probeWithoutItem()) {
            return new Reading(null, DETAIL_PROBE_NEEDS_ITEM);
        }
        return new Reading(options, null);
    }

    /**
     * What a refusal's detail means, for a person reading the refusal; null for a detail this
     * class does not give.
     */
    public static String detailText(String detail) {
        if (DETAIL_PROBE_NEEDS_ITEM.equals(detail)) {
            return "probe=true needs item=<id> or item=none";
        }
        String prefix = PlayerActionOptions.DETAIL_BARE_WORD + ":";
        if (detail != null && detail.startsWith(prefix)) {
            String key = detail.substring(prefix.length());
            return "write " + key + " as a bare word, not " + key + "=<value>";
        }
        return null;
    }

    private boolean probeWithoutItem() {
        return probe && item.isEmpty();
    }

    /** Every rule of {@link #read} but the probe's need of an item, which {@link #read} adds. */
    private static ScreenOptions readWords(String[] words) {
        if (words == null || words.length == 0 || !isStep(words[0])) {
            return null;
        }
        ScreenOptions options = new ScreenOptions(words[0]);
        int next = options.readPositional(words);
        if (next < 0) {
            return null;
        }
        Set<String> seen = new HashSet<String>();
        for (int i = next; i < words.length; i++) {
            int eq = words[i].indexOf('=');
            if (eq <= 0) {
                return null;
            }
            String key = words[i].substring(0, eq);
            if (!seen.add(key) || !options.readOption(key, words[i].substring(eq + 1))) {
                return null;
            }
        }
        return options.extras.isValid() ? options : null;
    }

    private int readPositional(String[] words) {
        if (SCREEN.equals(step)) {
            return 1;
        }
        if (SCREEN_WAIT.equals(step)) {
            ticks = DEFAULT_SCREEN_WAIT_TICKS;
            if (words.length > 1 && words[1].indexOf('=') < 0) {
                if (!isClassName(words[1])) {
                    return -1;
                }
                expect = words[1];
                return 2;
            }
            return 1;
        }
        if (TYPE.equals(step)) {
            return readType(words);
        }
        if (CONFIG.equals(step)) {
            if (words.length < 2 || !MOD_ID.matcher(words[1]).matches()) {
                return -1;
            }
            modId = words[1];
            return 2;
        }
        if (POINTER.equals(step)) {
            if (words.length < 2 || !(PARK.equals(words[1]) || RELEASE.equals(words[1]))) {
                return -1;
            }
            pointerAction = words[1];
            return 2;
        }
        if (HOVER.equals(step)) {
            if (words.length < 3 || !NUMBER.matcher(words[1]).matches() || !NUMBER.matcher(words[2]).matches()) {
                return -1;
            }
            x = Integer.parseInt(words[1]);
            y = Integer.parseInt(words[2]);
            if (x > MAX_POSITION || y > MAX_POSITION) {
                return -1;
            }
            // The modifier keys held through the hover, as bare words, as a tooltip takes them.
            return readKeyWords(words, 3, PlayerActionOptions.MODIFIER_WORDS);
        }
        if (SCROLL.equals(step)) {
            if (words.length < 2 || !SIGNED_NUMBER.matcher(words[1]).matches()) {
                return -1;
            }
            long value = Long.parseLong(words[1]);
            if (value == 0 || Math.abs(value) > MAX_SCROLL) {
                return -1;
            }
            amount = (int) value;
            return 2;
        }
        if (TOOLTIP.equals(step)) {
            int next = words.length < 3 || !CONTAINER.equals(words[1]) ? -1 : readSlot(words, 2);
            return next < 0 ? -1 : readKeyWords(words, next, PlayerActionOptions.TOOLTIP_WORDS);
        }
        // click
        if (words.length < 2) {
            return -1;
        }
        target = words[1];
        if (SLOT.equals(target)) {
            return readSlotClick(words);
        }
        if (BUTTON.equals(target)) {
            return readButton(words);
        }
        if (AT.equals(target)) {
            if (words.length < 4 || !NUMBER.matcher(words[2]).matches() || !NUMBER.matcher(words[3]).matches()) {
                return -1;
            }
            x = Integer.parseInt(words[2]);
            y = Integer.parseInt(words[3]);
            if (x > MAX_POSITION || y > MAX_POSITION) {
                return -1;
            }
            return readPointWords(words, 4);
        }
        return -1;
    }

    /**
     * The bare words from {@code from} on that are among {@code allowed}, each at most once, kept
     * in the order of {@code allowed}; the index of the first word after them, or -1 for a word
     * given twice.
     */
    private int readKeyWords(String[] words, int from, List<String> allowed) {
        Set<String> given = new HashSet<String>();
        int next = readRun(words, from, allowed, given);
        keyWords = inOrder(given, allowed);
        return next;
    }

    /**
     * Adds the bare words from {@code from} on that are among {@code allowed} to {@code given};
     * the index of the first word after them, or -1 for a word already given.
     */
    private static int readRun(String[] words, int from, List<String> allowed, Set<String> given) {
        int next = from;
        while (next < words.length && allowed.contains(words[next])) {
            if (!given.add(words[next])) {
                return -1;
            }
            next++;
        }
        return next;
    }

    /**
     * A click at a point's bare words after its position, in any order: the mouse button,
     * {@code left} or {@code right}, at most once, and the modifier keys held while the screen
     * handles the click, each at most once. The index of the first word after them, or -1 for a
     * word given twice.
     */
    private int readPointWords(String[] words, int from) {
        Set<String> given = new HashSet<String>();
        boolean mouseGiven = false;
        int next = from;
        for (; next < words.length; next++) {
            String word = words[next];
            if (LEFT.equals(word) || RIGHT.equals(word)) {
                if (mouseGiven) {
                    return -1;
                }
                mouseGiven = true;
                mouse = word;
            } else if (PlayerActionOptions.MODIFIER_WORDS.contains(word)) {
                if (!given.add(word)) {
                    return -1;
                }
            } else {
                break;
            }
        }
        keyWords = inOrder(given, PlayerActionOptions.MODIFIER_WORDS);
        return next;
    }

    /** The given words in the order of {@code allowed}, comma separated, as every argument keeps them. */
    private static String inOrder(Set<String> given, List<String> allowed) {
        StringBuilder out = new StringBuilder();
        for (String word : allowed) {
            if (given.contains(word)) {
                out.append(out.length() == 0 ? "" : ",").append(word);
            }
        }
        return out.toString();
    }

    /**
     * {@code type key=<name>}, or {@code type <text>}: the text is every word up to the option
     * words at the end, joined by single spaces, so a text of several words is the rest of the
     * command. Only a word with no space can be an option word: the words of a message carry the
     * text as one word, spaces and all, and it reads back as the same text.
     */
    private int readType(String[] words) {
        if (words.length < 2) {
            return -1;
        }
        if (words[1].startsWith(OPTION_KEY + "=")) {
            String name = words[1].substring(OPTION_KEY.length() + 1);
            if (!TYPE_KEYS.contains(name)) {
                return -1;
            }
            typeKey = name;
            return 2;
        }
        int end = words.length;
        while (end > 1 && isTypeOptionWord(words[end - 1])) {
            end--;
        }
        if (end == 1) {
            return -1;
        }
        StringBuilder joined = new StringBuilder();
        for (int i = 1; i < end; i++) {
            joined.append(i == 1 ? "" : " ").append(words[i]);
        }
        text = joined.toString();
        return isTypeText(text) ? end : -1;
    }

    /** An option word at the end of a text: {@code route=} or one of the shared options, without a space. */
    private static boolean isTypeOptionWord(String word) {
        int eq = word.indexOf('=');
        if (eq <= 0 || word.indexOf(' ') >= 0) {
            return false;
        }
        String key = word.substring(0, eq);
        return OPTION_ROUTE.equals(key) || StepExtras.isKey(key);
    }

    /** One to {@link #MAX_TYPE_TEXT} characters, none a control character. */
    static boolean isTypeText(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_TYPE_TEXT) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private int readSlotClick(String[] words) {
        int next = words.length < 3 ? -1 : readSlot(words, 2);
        if (next < 0 || next == words.length) {
            return next;
        }
        String how = words[next];
        if (LEFT.equals(how) || RIGHT.equals(how) || SHIFT.equals(how)) {
            mouse = how;
            return next + 1;
        }
        if (HOTBAR_KEY.matcher(how).matches()) {
            mouse = KEY;
            hotbarKey = how.charAt(4) - '0';
            return next + 1;
        }
        // An option word, or something wrong; the option reader tells which.
        return next;
    }

    /**
     * A slot by its number, or by its item with where to look and which one right behind it; both may
     * also stand among the options. The index of the next word, or -1.
     */
    private int readSlot(String[] words, int at) {
        if (isSlot(words[at])) {
            slot = Integer.parseInt(words[at]);
            return at + 1;
        }
        String prefix = OPTION_ITEM + "=";
        Matcher named = SLOT_ITEM.matcher(words[at].startsWith(prefix) ? words[at].substring(prefix.length()) : "");
        if (!named.matches() || named.group(1).length() > MAX_ITEM_ID) {
            return -1;
        }
        slotItem = named.group(1);
        slotDamage = named.group(2) == null ? -1 : Integer.parseInt(named.group(2));
        int next = at + 1;
        while (next < words.length && (words[next].startsWith(OPTION_IN + "=") || words[next].startsWith(OPTION_NTH + "="))) {
            int eq = words[next].indexOf('=');
            if (!readSlotOption(words[next].substring(0, eq), words[next].substring(eq + 1))) {
                return -1;
            }
            next++;
        }
        return next;
    }

    /** Where to look and which one, each once, and only for a slot named by its item. */
    private boolean readSlotOption(String key, String value) {
        if (slotItem.isEmpty()) {
            return false;
        }
        if (OPTION_IN.equals(key)) {
            if (!slotIn.isEmpty() || !(CONTAINER.equals(value) || IN_PLAYER.equals(value))) {
                return false;
            }
            slotIn = value;
            return true;
        }
        if (slotNth != 0 || !TIMES.matcher(value).matches()) {
            return false;
        }
        slotNth = Integer.parseInt(value);
        return true;
    }

    private void addSlot(List<String> words) {
        if (slotItem.isEmpty()) {
            words.add(String.valueOf(slot));
            return;
        }
        words.add(OPTION_ITEM + "=" + slotItem + (slotDamage < 0 ? "" : ":" + slotDamage));
        if (!slotIn.isEmpty()) {
            words.add(OPTION_IN + "=" + slotIn);
        }
        if (slotNth != 0) {
            words.add(OPTION_NTH + "=" + slotNth);
        }
    }

    /**
     * {@code button <id>} or {@code button label=<text>}, the label running over several words up
     * to the first option word, as it always has, so every word of it, {@code shift} and
     * {@code shift=x} included, stays label text. The modifier keys held while the screen handles
     * the click are bare words between {@code button} and its target
     * ({@code button shift ctrl label=Hold shift}); after an id they may also follow it
     * ({@code button 15 shift}). Each key at most once.
     */
    private int readButton(String[] words) {
        Set<String> keys = new HashSet<String>();
        int target = readRun(words, 2, PlayerActionOptions.MODIFIER_WORDS, keys);
        if (target < 0 || target >= words.length) {
            return -1;
        }
        int next;
        if (SIGNED_NUMBER.matcher(words[target]).matches()) {
            long id = Long.parseLong(words[target]);
            if (id < Integer.MIN_VALUE || id > Integer.MAX_VALUE) {
                return -1;
            }
            buttonId = (int) id;
            next = readRun(words, target + 1, PlayerActionOptions.MODIFIER_WORDS, keys);
            if (next < 0) {
                return -1;
            }
        } else if (words[target].startsWith(OPTION_LABEL + "=")) {
            StringBuilder text = new StringBuilder(words[target].substring(OPTION_LABEL.length() + 1));
            next = target + 1;
            while (next < words.length && !isOptionWord(words[next])) {
                text.append(' ').append(words[next]);
                next++;
            }
            label = text.toString();
            if (!isLabel(label)) {
                return -1;
            }
        } else {
            return -1;
        }
        keyWords = inOrder(keys, PlayerActionOptions.MODIFIER_WORDS);
        return next;
    }

    /** A word that ends a label written over several words: one of this step's options. */
    private static boolean isOptionWord(String word) {
        int eq = word.indexOf('=');
        if (eq <= 0) {
            return false;
        }
        String key = word.substring(0, eq);
        return OPTION_EXPECT.equals(key) || OPTION_ROUTE.equals(key) || StepExtras.isKey(key);
    }

    private static boolean isSlot(String word) {
        return NUMBER.matcher(word).matches() && Integer.parseInt(word) <= MAX_SLOT;
    }

    /** One to {@link #MAX_LABEL} characters, none a control character, not only spaces. */
    static boolean isLabel(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_LABEL || text.trim().isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isISOControl(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private boolean readOption(String key, String value) {
        if (SCREEN_WAIT.equals(step)) {
            // Only its ticks: a wait acts on nothing, so it takes no delay and no picture.
            if (!OPTION_TICKS.equals(key) || !isScreenWaitTicks(value)) {
                return false;
            }
            ticks = Integer.parseInt(value);
            return true;
        }
        if (SCREEN.equals(step)) {
            // Describing the screen acts on nothing, so it takes no wait and no picture.
            return false;
        }
        if (OPTION_IN.equals(key) || OPTION_NTH.equals(key)) {
            return readSlotOption(key, value);
        }
        if (OPTION_EXPECT.equals(key)) {
            if (!(CLICK.equals(step) || SCROLL.equals(step) || HOVER.equals(step)) || value.length() > MAX_CLASS_NAME
                    || !CLASS_NAME.matcher(value).matches()) {
                return false;
            }
            expect = value;
            return true;
        }
        if (OPTION_ROUTE.equals(key)) {
            if (!(CLICK.equals(step) || TYPE.equals(step)) || !(ROUTE_QUEUE.equals(value) || ROUTE_DIRECT.equals(value))) {
                return false;
            }
            route = value;
            return true;
        }
        if (OPTION_TIMES.equals(key)) {
            if (typeKey.isEmpty() || !TIMES.matcher(value).matches() || Integer.parseInt(value) > MAX_TIMES) {
                return false;
            }
            times = Integer.parseInt(value);
            return true;
        }
        if (HOVER.equals(step)) {
            return readHoverOption(key, value);
        }
        if (POINTER.equals(step)) {
            // Only a wait before it: parking takes no picture, and a release names nothing.
            return StepExtras.DELAY.equals(key) && extras.take(key, value) == StepExtras.Take.TAKEN;
        }
        return extras.take(key, value) == StepExtras.Take.TAKEN;
    }

    /**
     * A hover's own options, then a wait before it, a picture and what the picture leaves out. A
     * hover takes its picture at its last tick, so a picture's delay has no meaning there.
     */
    private boolean readHoverOption(String key, String value) {
        if (OPTION_TICKS.equals(key)) {
            if (!HOVER_TICKS.matcher(value).matches() || Integer.parseInt(value) > MAX_HOVER_TICKS) {
                return false;
            }
            ticks = Integer.parseInt(value);
            return true;
        }
        if (OPTION_ITEM.equals(key)) {
            if (!ITEM_NONE.equals(value) && (value.length() > MAX_ITEM_ID || !ITEM_ID.matcher(value).matches())) {
                return false;
            }
            item = value;
            return true;
        }
        if (OPTION_PARK.equals(key)) {
            if (!"true".equals(value)) {
                return false;
            }
            park = true;
            return true;
        }
        if (OPTION_PROBE.equals(key)) {
            if (!"true".equals(value)) {
                return false;
            }
            probe = true;
            return true;
        }
        return !StepExtras.SCREENSHOT_DELAY.equals(key) && extras.take(key, value) == StepExtras.Take.TAKEN;
    }

    /** The words that {@link #parse} reads back into the same step, options in a fixed order. */
    public List<String> toWords() {
        List<String> words = new ArrayList<String>();
        words.add(step);
        if (SCREEN_WAIT.equals(step)) {
            // The class as a bare word and the ticks always written, so the client never reads
            // another default for them.
            if (!expect.isEmpty()) {
                words.add(expect);
            }
            words.add(OPTION_TICKS + "=" + ticks);
            return words;
        }
        if (POINTER.equals(step)) {
            words.add(pointerAction);
        } else if (HOVER.equals(step)) {
            words.add(String.valueOf(x));
            words.add(String.valueOf(y));
            if (!keyWords.isEmpty()) {
                words.addAll(Arrays.asList(keyWords.split(",")));
            }
            if (ticks != DEFAULT_HOVER_TICKS) {
                words.add(OPTION_TICKS + "=" + ticks);
            }
            if (!item.isEmpty()) {
                words.add(OPTION_ITEM + "=" + item);
            }
            if (park) {
                words.add(OPTION_PARK + "=true");
            }
            if (probe) {
                words.add(OPTION_PROBE + "=true");
            }
        } else if (TYPE.equals(step)) {
            if (typeKey.isEmpty()) {
                // One word, spaces and all, so a long text stays within a message's word count.
                words.add(text);
            } else {
                words.add(OPTION_KEY + "=" + typeKey);
                if (times != 1) {
                    words.add(OPTION_TIMES + "=" + times);
                }
            }
        } else if (CONFIG.equals(step)) {
            words.add(modId);
        } else if (SCROLL.equals(step)) {
            words.add(String.valueOf(amount));
        } else if (TOOLTIP.equals(step)) {
            words.add(CONTAINER);
            addSlot(words);
            if (!keyWords.isEmpty()) {
                words.addAll(Arrays.asList(keyWords.split(",")));
            }
        } else if (CLICK.equals(step)) {
            words.add(target);
            if (SLOT.equals(target)) {
                addSlot(words);
                if (KEY.equals(mouse)) {
                    words.add(KEY + "=" + hotbarKey);
                } else if (!LEFT.equals(mouse)) {
                    words.add(mouse);
                }
            } else if (BUTTON.equals(target)) {
                // The keys before the target, the one place a label leaves them; only when asked,
                // so a click without keys travels in the words every older client reads.
                addKeyWords(words);
                words.add(label.isEmpty() ? String.valueOf(buttonId) : OPTION_LABEL + "=" + label);
            } else {
                words.add(String.valueOf(x));
                words.add(String.valueOf(y));
                if (!LEFT.equals(mouse)) {
                    words.add(mouse);
                }
                addKeyWords(words);
            }
        }
        if (!expect.isEmpty()) {
            words.add(OPTION_EXPECT + "=" + expect);
        }
        if (!route.isEmpty()) {
            words.add(OPTION_ROUTE + "=" + route);
        }
        extras.addWords(words);
        return words;
    }

    /** A click's modifier keys as bare words, in their fixed order; nothing for none. */
    private void addKeyWords(List<String> words) {
        if (!keyWords.isEmpty()) {
            words.addAll(Arrays.asList(keyWords.split(",")));
        }
    }

    /**
     * Whether a dead player cannot take this step. Describing the screen, a hover and the pointer
     * change nothing in the world, and the death screen is a screen like any other for them.
     */
    public static boolean needsLivingPlayer(String step) {
        return !SCREEN.equals(step) && !HOVER.equals(step) && !POINTER.equals(step) && !SCREEN_WAIT.equals(step);
    }

    public String getStep() {
        return step;
    }

    /** For a click: {@code slot}, {@code button} or {@code at}; empty otherwise. */
    public String getTarget() {
        return target;
    }

    /** The slot of a slot click or a container tooltip; -1 otherwise, and when it is named by its item. */
    public int getSlot() {
        return slot;
    }

    /** The id of the item that names the slot; empty when its number does. */
    public String getSlotItem() {
        return slotItem;
    }

    /** The damage the item must have; -1 for any. */
    public int getSlotDamage() {
        return slotDamage;
    }

    /** {@code container} or {@code player} to look only there; empty for the whole open container. */
    public String getSlotIn() {
        return slotIn;
    }

    /** Which of several slots, from 1; 0 when only one may have the item. */
    public int getSlotNth() {
        return slotNth;
    }

    /** {@code left}, {@code right}, {@code shift} or {@code key}. */
    public String getMouse() {
        return mouse;
    }

    /** The hotbar key, 1 to 9, for a slot click with {@code key=}; 0 otherwise. */
    public int getHotbarKey() {
        return hotbarKey;
    }

    public int getButtonId() {
        return buttonId;
    }

    /** The button's exact label; empty when it is named by id. */
    public String getLabel() {
        return label;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    /** Notches to scroll; positive is away from the player, as the wheel's own sign. */
    public int getAmount() {
        return amount;
    }

    /** For a container tooltip: the advanced (F3+H) form. */
    public boolean isAdvanced() {
        return PlayerActionOptions.advancedOf(keyWords);
    }

    /**
     * For a container tooltip, the modifier keys read as held while it is built and drawn; for a
     * hover, the ones held throughout it; for a click on a button or a point, the ones held while
     * the screen handles it: {@code shift,ctrl,alt} in that order; empty for none, and always empty
     * for a slot click, whose {@code shift} is its {@link #getMouse}.
     */
    public String modifierKeys() {
        return PlayerActionOptions.modifierKeysOf(keyWords);
    }

    /** The screen class the step expects to find open; empty for any. */
    public String getExpect() {
        return expect;
    }

    /** For a click: {@code queue} or {@code direct}; empty for the client's default, the queue. */
    public String getRoute() {
        return route;
    }

    /** For a hover or a screen wait: its length in client ticks. */
    public int getTicks() {
        return ticks;
    }

    /** For a hover: the expected tooltip item, {@code none} for a tooltip without one, or empty for no expectation. */
    public String getItem() {
        return item;
    }

    /** For a hover: whether the pointer is parked when it ends rather than given back. */
    public boolean isPark() {
        return park;
    }

    /**
     * For a hover: whether it only compares what it saw with the expected item and records the
     * match, ending {@code done} either way. Always with an expected item.
     */
    public boolean isProbe() {
        return probe;
    }

    /** For {@code pointer}: {@code park} or {@code release}; empty for the other steps. */
    public String getPointerAction() {
        return pointerAction;
    }

    /** For {@code type}: the text to type; empty for an editing key. */
    public String getText() {
        return text;
    }

    /** For {@code type key=}: the editing key's name, one of {@link #TYPE_KEYS}; empty for text. */
    public String getTypeKey() {
        return typeKey;
    }

    /** For {@code type key=}: how many times the key is pressed; 1 otherwise. */
    public int getTimes() {
        return times;
    }

    /** For {@code type}: how many characters or presses it sends, one a client tick; 0 for the other steps. */
    public int getTypeUnits() {
        if (!TYPE.equals(step)) {
            return 0;
        }
        return typeKey.isEmpty() ? text.length() : times;
    }

    /** For {@code config}: the mod's id; empty for the other steps. */
    public String getModId() {
        return modId;
    }

    public int getDelay() {
        return extras.delay;
    }

    public String getScreenshot() {
        return extras.screenshot;
    }

    public int getScreenshotDelay() {
        return extras.screenshotDelay;
    }

    public String getScreenshotHide() {
        return extras.screenshotHide;
    }
}
