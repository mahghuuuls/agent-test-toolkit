package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.RequestForms;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One request line of the client request channel, parsed.
 *
 * <p>Pure: no Minecraft or Forge class, so the rule deciding what a file dropped into the folder
 * may make the client do is unit-tested without a game. Only the channel's own steps exist;
 * anything else is refused before the client acts. The arguments of {@code create} are checked
 * by {@link WorldOptions}, what a picture leaves out by {@link HideSet}, and the words of
 * {@code hover}, {@code pointer}, {@code click}, {@code type} and {@code config} by
 * {@link ScreenOptions}, as the same steps in a world are.
 */
public final class MenuRequest {

    public static final String CREATE = "create";
    public static final String OPEN = "open";
    public static final String CONNECT = "connect";
    public static final String QUIT = "quit";
    /** Leave the open world as {@link #QUIT} does, and stop at the title screen. */
    public static final String LEAVE = "leave";
    /** Describe the open screen: its buttons and slots. */
    public static final String SCREEN = "screen";
    /** Close a screen that pauses single player, as Esc does; the one step taken in a world. */
    public static final String CLOSE = "close";
    /** Save a picture of the menu on screen. */
    public static final String SCREENSHOT = "screenshot";
    /** Show one mod's entry in the Mods list, and picture it when asked. */
    public static final String MODS = "mods";
    /** Hold the game's pointer over a point of the menu on screen, as {@code client hover} does in a world. */
    public static final String HOVER = ScreenOptions.HOVER;
    /** Park the game's pointer or let it go, as {@code client pointer} does in a world. */
    public static final String POINTER = ScreenOptions.POINTER;
    /** Click a button, a slot or a point of the menu on screen, as {@code client click} does in a world. */
    public static final String CLICK = ScreenOptions.CLICK;
    /** Type text or an editing key into the menu on screen, as {@code client type} does in a world. */
    public static final String TYPE = ScreenOptions.TYPE;
    /** Open a mod's config screen over the menu, as {@code client config} does in a world. */
    public static final String CONFIG = ScreenOptions.CONFIG;

    /** {@code open}'s option: what to do when the world asks a question as it opens. */
    public static final String OPTION_ON_QUESTION = "onQuestion";
    /** End the step and leave the question for a person; the default. */
    public static final String REPORT = "report";
    /** Answer yes, as the question's own button does. */
    public static final String CONFIRM = "confirm";
    /** Answer no, as the question's own button does. */
    public static final String CANCEL = "cancel";
    static final List<String> ANSWERS = Collections.unmodifiableList(Arrays.asList(REPORT, CONFIRM, CANCEL));
    /** {@code screenshot}'s and {@code mods}' option: what the picture leaves out. */
    public static final String OPTION_HIDE = "hide";
    /** {@code connect}'s option: how many times more to try a login that got no answer. */
    public static final String OPTION_RETRIES = "retries";
    /** {@code mods}' option: the label of a picture of the entry. */
    public static final String OPTION_SCREENSHOT = "screenshot";

    public static final String REASON_MALFORMED = "malformed";
    public static final String REASON_VERB_NOT_ALLOWED = "verbNotAllowed";
    public static final String REASON_BAD_ARGUMENTS = "badArguments";

    public static final int MAX_LINE_LENGTH = 512;

    /** A new world's name, which is also its folder: letters, digits, `_` and `-`, at most 32, as the screen allows. */
    static final Pattern WORLD_NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    /** An existing save folder: also single spaces between words, as the default `New World` has. */
    static final Pattern SAVE_FOLDER = Pattern.compile("[A-Za-z0-9_-]+(?: [A-Za-z0-9_-]+)*");
    /** A host, an IPv4 address or a bracketed IPv6 address, with an optional port. */
    static final Pattern ADDRESS = Pattern.compile(
            "(?:[A-Za-z0-9.-]{1,253}|\\[[0-9A-Fa-f:.%A-Za-z]{2,64}\\])(?::[0-9]{1,5})?");

    /** A screen's class name, as Java writes it, nested classes with {@code $}. */
    static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*");
    static final int MAX_CLASS_NAME = 200;
    /** A screenshot label: a file name on this computer, so no path characters. */
    static final Pattern LABEL = Pattern.compile("[A-Za-z0-9_-]{1,48}");
    /** A mod id as a mod declares it. */
    static final Pattern MOD_ID = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private final String id;
    private final String line;
    private final String step;
    private final List<String> args;
    private final String refusal;
    private final String detail;
    /** {@code open}: what to do at a question; {@code report} by default. */
    private String onQuestion = REPORT;
    /** {@code screenshot}, {@code mods}: what the picture leaves out, written one way; empty for nothing. */
    private String hide = "";
    /** {@code mods}: the picture's label; empty for none. */
    private String screenshot = "";
    /** {@code connect}: how many times more a login that got no answer is tried; 0 for not at all. */
    private int retries;
    /** {@code hover}, {@code pointer}, {@code click}, {@code type}, {@code config}: the step's words as a world's step reads them; null for the others. */
    private ScreenOptions screenOptions;

    private MenuRequest(String id, String line, String step, List<String> args, String refusal, String detail) {
        this.id = id;
        this.line = line;
        this.step = step;
        this.args = args;
        this.refusal = refusal;
        this.detail = detail;
    }

    public static MenuRequest parse(String id, String content) {
        if (content == null) {
            return refused(id, null, null, REASON_MALFORMED);
        }
        String text = content.startsWith("﻿") ? content.substring(1) : content;
        if (text.endsWith("\r\n")) {
            text = text.substring(0, text.length() - 2);
        } else if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        String line = text.trim();
        if (line.isEmpty() || line.length() > MAX_LINE_LENGTH || !isPrintableAscii(text)) {
            return refused(id, line.length() > 80 ? line.substring(0, 80) : line, null, REASON_MALFORMED);
        }
        String[] words = line.split(" +");
        String verb = words[0].toLowerCase(Locale.ROOT);
        List<String> args = Collections.unmodifiableList(Arrays.asList(Arrays.copyOfRange(words, 1, words.length)));
        if (!RequestForms.takesChannel(verb)) {
            // The one list of the steps, so a step cannot be taken without a form to answer with.
            return refused(id, line, null, REASON_VERB_NOT_ALLOWED);
        }
        if (QUIT.equals(verb) || LEAVE.equals(verb)) {
            return args.isEmpty() ? accepted(id, line, verb, args) : refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        if (OPEN.equals(verb)) {
            // The folder is the rest of the line, so a name with spaces can be opened; the
            // answer to a question, when given, is the last word.
            String answer = REPORT;
            List<String> folderWords = args;
            if (!folderWords.isEmpty() && folderWords.get(folderWords.size() - 1).startsWith(OPTION_ON_QUESTION + "=")) {
                answer = folderWords.get(folderWords.size() - 1).substring(OPTION_ON_QUESTION.length() + 1);
                folderWords = folderWords.subList(0, folderWords.size() - 1);
                if (!ANSWERS.contains(answer)) {
                    return refused(id, line, verb, REASON_BAD_ARGUMENTS);
                }
            }
            String folder = String.join(" ", folderWords);
            if (folderWords.isEmpty() || folder.length() > 64 || !SAVE_FOLDER.matcher(folder).matches()) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            MenuRequest request = accepted(id, line, verb, Collections.singletonList(folder));
            request.onQuestion = answer;
            return request;
        }
        if (SCREEN.equals(verb)) {
            return args.isEmpty() ? accepted(id, line, verb, args) : refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        if (CLOSE.equals(verb)) {
            return args.size() == 1 && args.get(0).length() <= MAX_CLASS_NAME
                    && CLASS_NAME.matcher(args.get(0)).matches()
                    ? accepted(id, line, verb, args) : refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        if (SCREENSHOT.equals(verb)) {
            if (args.isEmpty() || !LABEL.matcher(args.get(0)).matches()) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            return withOptions(id, line, verb, args, false);
        }
        if (MODS.equals(verb)) {
            if (args.isEmpty() || !MOD_ID.matcher(args.get(0)).matches()) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            return withOptions(id, line, verb, args, true);
        }
        if (HOVER.equals(verb) || POINTER.equals(verb) || CLICK.equals(verb) || TYPE.equals(verb)
                || CONFIG.equals(verb)) {
            // Typed text keeps the spaces between its words as written.
            String[] stepWords = TYPE.equals(verb) ? line.split(" ") : Arrays.copyOf(words, words.length);
            stepWords[0] = verb;
            if (TYPE.equals(verb) && hasWait(stepWords)) {
                // A bundle's wait has no meaning here, and typed as text it would surprise.
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            ScreenOptions.Reading reading = ScreenOptions.read(stepWords);
            if (reading.detail != null) {
                // Said in the answer, so the writer learns what the words lack, not only that they are wrong.
                return new MenuRequest(id, line, verb, Collections.<String>emptyList(), REASON_BAD_ARGUMENTS,
                        reading.detail);
            }
            ScreenOptions options = reading.options;
            if (options == null || options.getDelay() > 0) {
                // A wait before the step belongs to a server's tick; the channel takes a step when it reads it.
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            if (!HOVER.equals(verb) && !options.getScreenshot().isEmpty()) {
                // A picture after a step is a world step's, taken by the server's tick and numbered by it.
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            MenuRequest request = accepted(id, line, verb, args);
            request.screenOptions = options;
            return request;
        }
        if (CONNECT.equals(verb)) {
            int retries = args.size() == 2 ? retries(args.get(1)) : 0;
            if (args.isEmpty() || args.size() > 2 || retries < 0 || !ADDRESS.matcher(args.get(0)).matches()) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            MenuRequest request = accepted(id, line, verb, Collections.singletonList(args.get(0)));
            request.retries = retries;
            return request;
        }
        if (CREATE.equals(verb)) {
            if (args.isEmpty() || !WORLD_NAME.matcher(args.get(0)).matches()) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            WorldOptions options = WorldOptions.parse(args.subList(1, args.size()));
            return options.isValid()
                    ? accepted(id, line, verb, args)
                    : new MenuRequest(id, line, verb, Collections.<String>emptyList(), REASON_BAD_ARGUMENTS,
                            options.getRefusal());
        }
        return refused(id, line, null, REASON_VERB_NOT_ALLOWED);
    }

    /**
     * The options after the first argument of {@code screenshot} ({@code hide=}) and {@code mods}
     * ({@code screenshot=}, {@code hide=}), each at most once; for {@code mods} what to leave out
     * of a picture only together with a picture.
     */
    private static MenuRequest withOptions(String id, String line, String verb, List<String> args, boolean mods) {
        String hide = "";
        String label = "";
        Set<String> seen = new HashSet<String>();
        for (String word : args.subList(1, args.size())) {
            int eq = word.indexOf('=');
            String key = eq <= 0 ? "" : word.substring(0, eq);
            String value = eq <= 0 ? "" : word.substring(eq + 1);
            if (!seen.add(key)) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            if (OPTION_HIDE.equals(key)) {
                hide = HideSet.canonical(value);
                if (hide == null || hide.isEmpty()) {
                    return refused(id, line, verb, REASON_BAD_ARGUMENTS);
                }
            } else if (mods && OPTION_SCREENSHOT.equals(key) && LABEL.matcher(value).matches()) {
                label = value;
            } else {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
        }
        if (mods && !hide.isEmpty() && label.isEmpty()) {
            return refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        MenuRequest request = accepted(id, line, verb, Collections.singletonList(args.get(0)));
        request.hide = hide;
        request.screenshot = label;
        return request;
    }

    /** The number of a {@code retries=<1-5>} word; -1 for any other word. */
    private static int retries(String word) {
        String prefix = OPTION_RETRIES + "=";
        String value = word.startsWith(prefix) ? word.substring(prefix.length()) : "";
        return value.length() == 1 && value.charAt(0) >= '1' && value.charAt(0) <= '0' + ConnectAttempts.MAX_RETRIES
                ? value.charAt(0) - '0' : -1;
    }

    /** A {@code wait=} or {@code waitTicks=} word, a world step's wait on its bundle. */
    private static boolean hasWait(String[] words) {
        for (int i = 1; i < words.length; i++) {
            if (words[i].startsWith("wait=") || words[i].startsWith("waitTicks=")) {
                return true;
            }
        }
        return false;
    }

    private static MenuRequest accepted(String id, String line, String step, List<String> args) {
        return new MenuRequest(id, line, step, args, null, null);
    }

    /** A refusal; words an existing step does not take are answered with the form it does take. */
    private static MenuRequest refused(String id, String line, String step, String reason) {
        return new MenuRequest(id, line, step, Collections.<String>emptyList(), reason,
                REASON_BAD_ARGUMENTS.equals(reason) ? RequestForms.forChannel(step) : null);
    }

    private static boolean isPrintableAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    public boolean isAccepted() {
        return refusal == null;
    }

    public String getId() {
        return id;
    }

    /** The request line, or null when it could not be read. */
    public String getLine() {
        return line;
    }

    /** The step, or null when the line named none of the channel's steps. */
    public String getStep() {
        return step;
    }

    public List<String> getArgs() {
        return args;
    }

    public String getRefusal() {
        return refusal;
    }

    /**
     * What exactly was wrong with a refused {@code create}, such as {@code unknownMode:survivor},
     * or {@code probeNeedsItem} for a {@code hover} with {@code probe=true} and no {@code item=}.
     */
    public String getDetail() {
        return detail;
    }

    /** {@code open}: {@code report}, {@code confirm} or {@code cancel}. */
    public String getOnQuestion() {
        return onQuestion;
    }

    /** {@code screenshot}, {@code mods}: what the picture leaves out, a comma list in a fixed order; empty for nothing. */
    public String getHide() {
        return hide;
    }

    /** {@code connect}: how many times more a login that got no answer is tried; 0 when not asked. */
    public int getRetries() {
        return retries;
    }

    /** {@code mods}: the picture's label; empty for no picture. */
    public String getScreenshot() {
        return screenshot;
    }

    /** {@code hover}, {@code pointer}, {@code click}, {@code type}, {@code config}: the parsed step; null for the channel's other steps. */
    public ScreenOptions getScreenOptions() {
        return screenOptions;
    }
}
