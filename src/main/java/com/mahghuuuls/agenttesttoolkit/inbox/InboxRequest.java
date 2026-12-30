package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One request from the agent, parsed and checked against the allow-list.
 *
 * <p>This class is the inbox's security boundary. A request names one toolkit verb; anything else
 * is refused before it can meet a command manager. One other place may lift that refusal:
 * {@link AllowedCommands}, for a word that is none of the inbox's own and that a person has put on
 * the list of allowed commands. The handler receives the command line this class built, never the
 * raw text, so what runs is what was judged.
 *
 * <p>What a request cannot do, by construction: run a command of the game, run a command of another
 * mod that nobody listed, or carry more than one command. With an empty list it changes the world
 * only through a bundle the agent already wrote and the owner can read; a listed command can do all
 * that its mod lets it do.
 */
public final class InboxRequest {

    /** Refused because the file was not one well-formed line. */
    public static final String REASON_MALFORMED = "malformed";
    /** Refused because the first word is not an allowed verb. */
    public static final String REASON_VERB_NOT_ALLOWED = "verbNotAllowed";
    /** Refused because the verb is allowed but its arguments are not. */
    public static final String REASON_BAD_ARGUMENTS = "badArguments";

    /** Longest accepted request line. A real request is a few dozen characters. */
    public static final int MAX_LINE_LENGTH = 2048;

    /** Verbs that take no argument. */
    private static final Set<String> NO_ARGUMENT = Collections.unmodifiableSet(
            new HashSet<String>(Arrays.asList("reload", "save")));
    /** Verbs whose arguments are passed through to the toolkit subcommand of the same name. */
    private static final Set<String> WITH_ARGUMENTS = Collections.unmodifiableSet(
            new HashSet<String>(Arrays.asList("mark", "inspect", "entities", "nbt", "find")));

    /** What {@code blocks} may do from here: nothing that changes the world. */
    private static final Set<String> BLOCKS_WORDS = Collections.unmodifiableSet(
            new HashSet<String>(Arrays.asList("snapshot", "compare", "count", "forget")));

    private static final Pattern BUNDLE_NAME = Pattern.compile("[A-Za-z0-9_.\\-]{1,128}");
    /** A screenshot label: the file name on the operator's computer, so no path characters. */
    private static final Pattern SCREENSHOT_LABEL = Pattern.compile("[A-Za-z0-9_-]{1,48}");
    /** 0 to 600, the command's own bounds. */
    /** A reconnect's away time, 0 to 60 seconds. */
    private static final Pattern AWAY = Pattern.compile("(?:[0-9]|[1-5][0-9]|60)");
    private static final Pattern DELAY = Pattern.compile("[0-9]|[1-9][0-9]|[1-5][0-9][0-9]|600");
    /** A player's name after {@code client for}: a plain name, never a selector, from the file. */
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    /** A screenshot's {@code hide}: what the captured frame leaves out. */
    private static final String SCREENSHOT_HIDE = "hide=";
    private static final String WAIT_DONE = "wait=done";
    private static final String WAIT_TICKS = "waitTicks=";
    private static final int MAX_WAIT_TICKS = 1200;
    /** How long a picture is waited for after its delay when the request does not say. */
    private static final int DEFAULT_WAIT_TICKS = 200;
    private static final Pattern REQUEST_ID = Pattern.compile("[A-Za-z0-9_.\\-]{1,64}");

    private final String id;
    private final String line;
    private final String verb;
    private final String commandLine;
    private final String refusal;
    /** What a refusal adds for the writer, such as the accepted form; null for none. */
    private final String detail;
    /** The player an accepted {@code client for <player>} line names; null for any other request. */
    private final String namedPlayer;
    /**
     * A single client step with {@code wait=started} or {@code wait=done}, or a picture with
     * {@code wait=done}: answered when its wait ends, by a run of its own, rather than at dispatch.
     */
    private final boolean waited;
    /**
     * The command that waits, run after the request's own; null when the request's own command
     * waits itself, or nothing does.
     */
    private String waitLine;
    /** A command of another mod that a person listed, rather than one of the inbox's own words. */
    private boolean listed;

    private InboxRequest(String id, String line, String verb, String commandLine, String refusal, String detail) {
        this(id, line, verb, commandLine, refusal, detail, null);
    }

    private InboxRequest(String id, String line, String verb, String commandLine, String refusal, String detail,
                         String namedPlayer) {
        this(id, line, verb, commandLine, refusal, detail, namedPlayer, false);
    }

    private InboxRequest(String id, String line, String verb, String commandLine, String refusal, String detail,
                         String namedPlayer, boolean waited) {
        this.id = id;
        this.line = line;
        this.verb = verb;
        this.commandLine = commandLine;
        this.refusal = refusal;
        this.detail = detail;
        this.namedPlayer = namedPlayer;
        this.waited = waited;
    }

    /** True when a file name stem may be a request id. Anything else is ignored, not refused. */
    public static boolean isValidId(String id) {
        return id != null && REQUEST_ID.matcher(id).matches();
    }

    /**
     * Parses a request file's content.
     *
     * @param id      the file's name without its extension, already checked by {@link #isValidId}
     * @param content the whole file, as read
     */
    public static InboxRequest parse(String id, String content) {
        if (content == null) {
            return refused(id, null, null, REASON_MALFORMED);
        }
        // A byte order mark is what Windows tools put in front of UTF-8; not part of the line.
        String text = content.startsWith("﻿") ? content.substring(1) : content;
        // One line, optionally followed by one line break; anything after it is a second line.
        if (text.endsWith("\r\n")) {
            text = text.substring(0, text.length() - 2);
        } else if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        String line = text.trim();
        if (line.isEmpty() || line.length() > MAX_LINE_LENGTH || !isPrintableAscii(text) && !namesAKeyInQuotes(text)) {
            return refused(id, shorten(line), null, REASON_MALFORMED);
        }
        if (line.startsWith("/")) {
            line = line.substring(1).trim();
        }

        String[] words = line.split(" +");
        String verb = words[0].toLowerCase(Locale.ROOT);
        String[] args = "client".equals(verb) ? QuotedName.argumentsOf(line) : Arrays.copyOfRange(words, 1, words.length);

        if ("devtool".equals(verb) && args.length > 0) {
            // The inbox adds the root itself; the same line without it is what was meant.
            return new InboxRequest(id, line, verb, null, REASON_VERB_NOT_ALLOWED, "use:" + join(args));
        }
        if ("land".equals(verb)) {
            return notHere(id, line, verb, "land changes what the server keeps loaded");
        }
        if (!RequestForms.takesInbox(verb)) {
            // The one list of what is allowed, so a word cannot be taken without a form to answer with.
            return refused(id, line, verb, REASON_VERB_NOT_ALLOWED);
        }
        if ("run".equals(verb)) {
            // run <bundle> [quiet=true|false]: a run from here is quiet unless it says otherwise.
            boolean quietWord = args.length == 2
                    && ("quiet=true".equals(args[1]) || "quiet=false".equals(args[1]));
            if ((args.length != 1 && !quietWord) || !BUNDLE_NAME.matcher(args[0]).matches()) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            return accepted(id, line, verb, "devtool run " + join(args));
        }
        if ("screenshot".equals(verb)) {
            // screenshot <label> [delayTicks] [hide=<set>] [refuseInBlock=true], to the operator only: no
            // player argument here.
            // Then the wait's words, always last: wait=done [waitTicks=<1-1200>].
            int waitTicks = 0;
            if (args.length >= 2 && args[args.length - 1].startsWith(WAIT_TICKS)) {
                String ticks = args[args.length - 1].substring(WAIT_TICKS.length());
                waitTicks = ticks.matches("[0-9]{1,4}") ? Integer.parseInt(ticks) : 0;
                args = Arrays.copyOf(args, args.length - 1);
                if (waitTicks < 1 || waitTicks > MAX_WAIT_TICKS || !WAIT_DONE.equals(args[args.length - 1])) {
                    return refused(id, line, verb, REASON_BAD_ARGUMENTS);
                }
            }
            boolean waited = args.length >= 2 && WAIT_DONE.equals(args[args.length - 1]);
            if (waited) {
                args = Arrays.copyOf(args, args.length - 1);
            }
            boolean refuse = args.length >= 2 && REFUSE_IN_BLOCK.equals(args[args.length - 1]);
            int positional = refuse ? args.length - 1 : args.length;
            if (positional >= 2 && isHideWord(args[positional - 1])) {
                positional--;
            }
            if (positional < 1 || positional > 2 || !SCREENSHOT_LABEL.matcher(args[0]).matches()
                    || (positional == 2 && !DELAY.matcher(args[1]).matches())) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            String command = "devtool screenshot " + join(args);
            if (!waited) {
                return accepted(id, line, verb, command);
            }
            InboxRequest request = new InboxRequest(id, line, verb, command, null, null, null, true);
            // The picture's own delay comes on top, so a late picture does not run out of time.
            request.waitLine = "devtool await screenshot " + args[0] + " " + (waitTicks > 0 ? waitTicks
                    : DEFAULT_WAIT_TICKS + (positional == 2 ? Integer.parseInt(args[1]) : 0));
            return request;
        }
        if ("check".equals(verb)) {
            // Reads a bundle as run names it, and runs nothing.
            return args.length != 1 || !BUNDLE_NAME.matcher(args[0]).matches()
                    ? refused(id, line, verb, REASON_BAD_ARGUMENTS)
                    : accepted(id, line, verb, "devtool bundle check " + args[0]);
        }
        if ("screenshots".equals(verb)) {
            // Names its players, and is always answered when the last of their pictures is settled.
            return PictureGroupOptions.parse(args) == null ? refused(id, line, verb, REASON_BAD_ARGUMENTS)
                    : new InboxRequest(id, line, verb, "devtool screenshots " + join(args), null, null, null, true);
        }
        if ("tour".equals(verb)) {
            if (args.length >= 1 && args.length <= 2 && "stop".equals(args[0])) {
                return accepted(id, line, verb, "devtool tour " + join(args));
            }
            // Always answered when the tour is over and the player is back.
            return args.length < 2 || "stop".equals(args[0]) ? refused(id, line, verb, REASON_BAD_ARGUMENTS)
                    : new InboxRequest(id, line, verb, "devtool tour " + join(args), null, null, null, true);
        }
        if ("walk".equals(verb)) {
            // Answered at once, or with wait=done when the person has ended the tour.
            boolean start = args.length >= 2 && "start".equals(args[0]);
            boolean ok = start || args.length >= 4 && "add".equals(args[0])
                    || args.length >= 1 && args.length <= 2 && "stop".equals(args[0]);
            boolean waited = start && Arrays.asList(args).contains("wait=done");
            return ok ? new InboxRequest(id, line, verb, "devtool walk " + join(args), null, null, null, waited)
                    : refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        if ("client".equals(verb)) {
            // client reconnect [awaySeconds] | respawn | close | quit, a player action, or an
            // input or screen step, to the operator's own client, or after for <player> to that
            // online player's client.
            String[] step = args;
            boolean named = args.length >= 1 && "for".equals(args[0]);
            if (named) {
                step = args.length >= 3 && PLAYER_NAME.matcher(args[1]).matches()
                        ? Arrays.copyOfRange(args, 2, args.length) : new String[0];
            }
            ClientWaitOptions wait = step.length == 0 ? null : ClientWaitOptions.split(step);
            // Read once, so the refusal names what the screen step's own reading found.
            ScreenOptions.Reading screen = wait == null ? null : ScreenOptions.read(wait.getWords());
            if (screen != null && screen.detail != null) {
                // Refused with what the words lack before any other step's parser reads them.
                return new InboxRequest(id, line, verb, null, REASON_BAD_ARGUMENTS, screen.detail);
            }
            boolean ok = step.length >= 1
                    && (("reconnect".equals(step[0]) && isReconnectArguments(step))
                    || (("respawn".equals(step[0]) || "close".equals(step[0]) || "quit".equals(step[0]))
                            && step.length == 1)
                    || isClientStep(step, wait, screen));
            if (!ok) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            // A step that waits for the client's answer, as it would in a bundle, is answered when
            // that wait ends; any other is answered at dispatch.
            boolean waited = wait != null && wait.waitsForInboxAnswer();
            return new InboxRequest(id, line, verb, "devtool client " + join(args), null, null,
                    named ? args[1] : null, waited);
        }
        if (NO_ARGUMENT.contains(verb)) {
            if (args.length != 0) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            return accepted(id, line, verb, "devtool " + verb);
        }
        if (WITH_ARGUMENTS.contains(verb)) {
            if (args.length == 0) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            return accepted(id, line, verb, "devtool " + verb + " " + join(args));
        }
        if ("phase".equals(verb)) {
            return args.length == 2 && ("start".equals(args[0]) || "stop".equals(args[0]))
                    ? accepted(id, line, verb, "devtool phase " + join(args)) : refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        if ("item".equals(verb)) {
            return args.length >= 2 && args.length <= 4 && ("snapshot".equals(args[0]) || "compare".equals(args[0]))
                    ? accepted(id, line, verb, "devtool item " + join(args)) : refused(id, line, verb, REASON_BAD_ARGUMENTS);
        }
        if ("blocks".equals(verb)) {
            if (args.length > 0 && "update".equals(args[0])) {
                return notHere(id, line, verb, "blocks update changes the world");
            }
            if (args.length < 2 || !BLOCKS_WORDS.contains(args[0])) {
                return refused(id, line, verb, REASON_BAD_ARGUMENTS);
            }
            // Works over several ticks, so it is answered with its result when it is over.
            return new InboxRequest(id, line, verb, "devtool blocks " + join(args), null, null, null, true);
        }
        return refused(id, line, verb, REASON_VERB_NOT_ALLOWED);
    }

    /**
     * A player action, an input or screen step, or {@code await}. A bundle wait's options are
     * well formed here too, so the command itself says that they need a bundle rather than the
     * inbox calling them bad arguments.
     */
    private static boolean isClientStep(String[] args, ClientWaitOptions wait, ScreenOptions.Reading screen) {
        if (wait == null) {
            return false;
        }
        String[] words = wait.getWords();
        // A respawn or close with a wait is well formed too; only its wait needs a bundle.
        boolean lifecycleWait = wait.waits() && words.length == 1
                && ("respawn".equals(words[0]) || "close".equals(words[0]));
        return lifecycleWait
                || PlayerActionOptions.parse(words) != null
                || InputOptions.parse(words) != null
                || screen.options != null
                || ClientWaitOptions.parseAwait(args) != null;
    }

    /** After {@code reconnect}: an optional away time, then an optional {@code logout}, in that order. */
    private static boolean isReconnectArguments(String[] args) {
        int next = 1;
        if (args.length > next && AWAY.matcher(args[next]).matches()) {
            next++;
        }
        if (args.length > next && "logout".equals(args[next])) {
            next++;
        }
        return args.length == next;
    }

    /** {@code hide=} with one value or a comma list of them, such as {@code hide=chat,toasts}. */
    private static final String REFUSE_IN_BLOCK = PictureOptions.REFUSE_IN_BLOCK + "=true";

    private static boolean isHideWord(String word) {
        if (!word.startsWith(SCREENSHOT_HIDE)) {
            return false;
        }
        String set = HideSet.canonical(word.substring(SCREENSHOT_HIDE.length()));
        return set != null && !set.isEmpty();
    }

    /** Printable ASCII only, so no control character, tab, or second line can hide in a request. */
    private static boolean isPrintableAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    /** A key's registered name may have letters of any language: a mod may register a translated text. */
    private static boolean namesAKeyInQuotes(String text) {
        int from = text.indexOf('"');
        int to = text.lastIndexOf('"');
        return text.trim().toLowerCase(Locale.ROOT).startsWith("client ") && from >= 0 && to > from
                && QuotedName.read(text.substring(from, to + 1)) != null
                && isPrintableAscii(text.substring(0, from) + text.substring(to));
    }

    private static String join(String[] args) {
        StringBuilder out = new StringBuilder();
        for (String arg : args) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(arg);
        }
        return out.toString();
    }

    private static String shorten(String line) {
        if (line == null) {
            return null;
        }
        return line.length() <= 80 ? line : line.substring(0, 80);
    }

    private static InboxRequest accepted(String id, String line, String verb, String commandLine) {
        return new InboxRequest(id, line, verb, commandLine, null, null);
    }

    /** A refusal; words an allowed verb does not take are answered with the form it does take. */
    private static InboxRequest refused(String id, String line, String verb, String reason) {
        return new InboxRequest(id, line, verb, null, reason,
                REASON_BAD_ARGUMENTS.equals(reason) ? RequestForms.forInbox(verb, clientStep(verb, line)) : null);
    }

    /** A step of the toolkit that no request may run, with why and where it does run. */
    private static InboxRequest notHere(String id, String line, String verb, String why) {
        return new InboxRequest(id, line, verb, null, REASON_VERB_NOT_ALLOWED,
                why + ", so it runs only from a bundle, the console or a person");
    }

    /**
     * Whether the inbox knows this first word itself, to run it or to say where it runs. Its own
     * words always win over a command of the same name.
     */
    static boolean isOwnWord(String verb) {
        return verb == null || "devtool".equals(verb) || "land".equals(verb) || RequestForms.takesInbox(verb);
    }

    /**
     * This request, refused because its word is none of the inbox's own, as the list of allowed
     * commands decides about it: the same line under the command's registered name, or refused.
     */
    InboxRequest listed(AllowedCommands.Verdict verdict) {
        InboxRequest judged = new InboxRequest(id, line, verb,
                // The rest of the line as it was written: spaces can mean something to the command. The
                // slash is the one the runner takes off, so a name with its own slash keeps it.
                verdict.getCommand() == null ? null : "/" + verdict.getCommand() + line.substring(verb.length()),
                verdict.getRefusal(), null);
        judged.listed = verdict.getCommand() != null;
        return judged;
    }

    /** The step a {@code client} line names, after {@code for <player>} when it is there; null for none. */
    private static String clientStep(String verb, String line) {
        String[] words = line.split(" +");
        int at = words.length > 1 && "for".equals(words[1]) ? 3 : 1;
        return "client".equals(verb) && words.length > at ? words[at] : null;
    }

    public String getId() {
        return id;
    }

    /** For a refusal, what the writer may need, such as {@code use:client respawn}; null for none. */
    public String getDetail() {
        return detail;
    }

    /** The request line as written, trimmed, or a shortened form when it was malformed. */
    public String getLine() {
        return line;
    }

    /** The first word, lower-cased; null when the request was malformed. */
    public String getVerb() {
        return verb;
    }

    public boolean isAccepted() {
        return refusal == null;
    }

    /**
     * The command line to run, beginning with {@code devtool }, or with the name of another mod's
     * command when {@link #isListed}; null when refused.
     */
    public String getCommandLine() {
        return commandLine;
    }

    /**
     * The player an accepted {@code client for <player>} line sends its step to; null for any
     * other request, including a {@code client} step for the sender's own client.
     */
    public String getNamedPlayer() {
        return namedPlayer;
    }

    /**
     * Whether an accepted request is a client step with {@code wait=started} or {@code wait=done},
     * on a step that takes it in a bundle: answered when that wait ends, by a one-step run of the
     * inbox's origin, with the step's own failure. Also a {@code screenshot} with
     * {@code wait=done}, answered when its picture is saved or failed, and {@code screenshots},
     * answered when the last of its pictures is. False for any other
     * request, which is answered at dispatch as before.
     */
    public boolean isWaited() {
        return waited;
    }

    /**
     * The command line that waits for what {@link #getCommandLine} asked, run after it, always
     * beginning with {@code devtool }; null when there is none.
     */
    public String getWaitLine() {
        return waitLine;
    }

    /** Whether this runs a command of another mod that a person put on the list of allowed commands. */
    public boolean isListed() {
        return listed;
    }

    /** Why it was refused, one of the {@code REASON_} constants; null when accepted. */
    public String getRefusal() {
        return refusal;
    }
}
