package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The options that make a client step wait in its bundle: {@code wait=started|done|server},
 * {@code waitTicks=<1-1200>} and {@code expect=<selector|uuid>}, and the words of
 * {@code client await <input> [waitTicks]}.
 *
 * <p>Pure, and the one owner of these words, their bounds and the steps that take them. They are
 * the server's alone: they are taken out of the step's words before the step is parsed, so the
 * words sent to the client are exactly the ones a 1.9.0 client reads, and a step without them is
 * the same step it was before. {@code expect} is taken only by {@code use}, {@code attack},
 * {@code hold} and {@code face <selector|uuid>}; on a screen step the same word names a screen
 * class and stays the step's own.
 */
public final class ClientWaitOptions {

    public static final String OPTION_WAIT = "wait";
    public static final String OPTION_WAIT_TICKS = "waitTicks";
    public static final String OPTION_EXPECT = "expect";
    /** Pass once the client says the action began. */
    public static final String STARTED = "started";
    /** Pass once the client says the action finished. */
    public static final String DONE = "done";
    /**
     * Pass once the client says the action finished and the server then sees its result: the
     * player's rotation after a turn, or the held slot after a selection. Only those steps take it.
     */
    public static final String SERVER = "server";
    /** The step that waits for a hold started earlier in the bundle. */
    public static final String AWAIT = "await";

    /** How long a step waits for its answer when not told, in ticks: ten seconds. */
    public static final int DEFAULT_WAIT_TICKS = 200;
    /** The longest wait for an answer, in ticks: one minute. */
    public static final int MAX_WAIT_TICKS = 1200;
    /**
     * A {@code type} step's wait when not told: one tick for each character or press it sends, one
     * a client tick, plus its delay and this margin, and never less than {@link #DEFAULT_WAIT_TICKS}.
     */
    public static final int TYPE_WAIT_MARGIN = 40;

    /** 1 to 1200, without leading zeros. */
    private static final Pattern WAIT_TICKS = Pattern.compile("(?:[1-9][0-9]{0,2}|1[01][0-9]{2}|1200)");
    /**
     * The steps that take {@code wait}, besides {@code key ... press|hold}. The lifecycle steps
     * {@code respawn} and {@code close} are named as words, since their message is not this
     * package's: they answer {@code done} on this connection. A reconnect and a quit do not take
     * it: the client leaves, and a bundle that asked does not outlive the leave to read the answer.
     */
    private static final List<String> WAITING_STEPS = Collections.unmodifiableList(Arrays.asList(
            "respawn", "close",
            PlayerActionOptions.SELECT, PlayerActionOptions.USE, PlayerActionOptions.ATTACK, PlayerActionOptions.HOLD,
            PlayerActionOptions.DROP, PlayerActionOptions.INVENTORY, PlayerActionOptions.TOOLTIP,
            InputOptions.LOOK, InputOptions.FACE, InputOptions.VIEW, InputOptions.CAMERA, InputOptions.HUD,
            InputOptions.RECORD, InputOptions.POSE, InputOptions.BODY, InputOptions.DISTANCE,
            ScreenOptions.SCREEN, ScreenOptions.CLICK, ScreenOptions.SCROLL, ScreenOptions.HOVER, ScreenOptions.POINTER,
            ScreenOptions.TYPE, ScreenOptions.CONFIG));

    private final String[] words;
    private final String wait;
    private final int waitTicks;
    private final String expect;
    /** {@code waitTicks=} was given, so no step's own default replaces it. */
    private boolean ticksGiven;
    /** {@code wait=} was written, not only implied by {@code expect=}. */
    private boolean waitGiven;

    private ClientWaitOptions(String[] words, String wait, int waitTicks, String expect) {
        this.words = words;
        this.wait = wait;
        this.waitTicks = waitTicks;
        this.expect = expect;
    }

    /**
     * Takes these options out of the words after {@code client}, the step first and in lower case.
     * Null when they are given wrong: a bad value, a key twice, {@code waitTicks} without anything
     * to wait for, or {@code expect} with {@code wait=started}. A step that does not take them
     * keeps them among its words, where its own parser refuses them.
     */
    public static ClientWaitOptions split(String[] words) {
        if (words == null || words.length == 0) {
            return null;
        }
        boolean takesWait = takesWait(words);
        boolean takesExpect = takesExpect(words);
        List<String> kept = new ArrayList<String>();
        kept.add(words[0]);
        Set<String> seen = new HashSet<String>();
        String wait = "";
        String ticks = null;
        String expect = "";
        for (int i = 1; i < words.length; i++) {
            String word = words[i];
            int eq = word.indexOf('=');
            String key = eq <= 0 ? "" : word.substring(0, eq);
            String value = eq <= 0 ? "" : word.substring(eq + 1);
            boolean mine = (takesWait && (OPTION_WAIT.equals(key) || OPTION_WAIT_TICKS.equals(key)))
                    || (takesExpect && OPTION_EXPECT.equals(key));
            if (!mine) {
                kept.add(word);
                continue;
            }
            if (!seen.add(key)) {
                return null;
            }
            if (OPTION_WAIT.equals(key)) {
                boolean server = SERVER.equals(value) && takesServerWait(words[0]);
                if (!STARTED.equals(value) && !DONE.equals(value) && !server) {
                    return null;
                }
                wait = value;
            } else if (OPTION_WAIT_TICKS.equals(key)) {
                if (!WAIT_TICKS.matcher(value).matches()) {
                    return null;
                }
                ticks = value;
            } else {
                if (!InputOptions.isEntityReference(value)) {
                    return null;
                }
                expect = value;
            }
        }
        if (!expect.isEmpty()) {
            // An expected target is checked on the finished action, so it waits as done does, or
            // as server does when that was asked, which waits for the finished action first.
            if (STARTED.equals(wait)) {
                return null;
            }
            if (!SERVER.equals(wait)) {
                wait = DONE;
            }
        }
        if (ticks != null && wait.isEmpty()) {
            return null;
        }
        ClientWaitOptions options = new ClientWaitOptions(kept.toArray(new String[0]), wait,
                ticks == null ? DEFAULT_WAIT_TICKS : Integer.parseInt(ticks), expect);
        options.ticksGiven = ticks != null;
        options.waitGiven = seen.contains(OPTION_WAIT);
        return options;
    }

    /**
     * These options with a {@code type} step's own default wait when {@code waitTicks=} was not
     * given, so a long text does not run out of time: its characters or presses, one a client tick,
     * plus its delay and {@link #TYPE_WAIT_MARGIN}, at least {@link #DEFAULT_WAIT_TICKS} and at most
     * {@link #MAX_WAIT_TICKS}.
     */
    public ClientWaitOptions forTyping(int units, int delay) {
        if (ticksGiven || wait.isEmpty()) {
            return this;
        }
        return atLeast(units + delay + TYPE_WAIT_MARGIN);
    }

    /**
     * These options for a recording that waits for players itself: longer than the client's own wait
     * when {@code waitTicks=} was not given, so its answer with the reason comes before the timeout.
     */
    public ClientWaitOptions forPlayers(int playersTicks) {
        return ticksGiven || wait.isEmpty() ? this : atLeast(playersTicks + TYPE_WAIT_MARGIN);
    }

    private ClientWaitOptions atLeast(int needed) {
        ClientWaitOptions longer = new ClientWaitOptions(words, wait,
                Math.min(MAX_WAIT_TICKS, Math.max(DEFAULT_WAIT_TICKS, needed)), expect);
        longer.waitGiven = waitGiven;
        return longer;
    }

    /**
     * Whether these options make a single inbox request wait for the client's answer: an explicit
     * {@code wait=started} or {@code wait=done} on a step that takes it in a bundle. Such a request
     * is answered when its wait ends; any other is answered at dispatch, as before, so a request
     * with only {@code expect=} or {@code wait=server} is still refused outside a bundle.
     */
    public boolean waitsForInboxAnswer() {
        return waitGiven && (STARTED.equals(wait) || DONE.equals(wait));
    }

    /** The word after {@code await} that makes it the screen wait, read before the hold form. */
    public static final String SCREEN = "screen";
    /**
     * Ticks a run gives a screen wait beyond the client's own, so the client's answer, its
     * timeout included, reaches the server before the run gives up: the same room a run gives a
     * hold beyond its ticks.
     */
    public static final int SCREEN_WAIT_ALLOWANCE_TICKS = 20;

    /** The words of {@code client await screen [class] [timeoutTicks]}. */
    public static final class ScreenAwait {
        private final String screenClass;
        private final int ticks;

        ScreenAwait(String screenClass, int ticks) {
            this.screenClass = screenClass;
            this.ticks = ticks;
        }

        /** The full class name the open screen must be or extend; empty for any screen. */
        public String getScreenClass() {
            return screenClass;
        }

        /** The client ticks the wait lasts. */
        public int getTicks() {
            return ticks;
        }
    }

    /**
     * Whether these words, the step first in lower case, are {@code await screen ...}: read
     * before {@link #parseAwait}, so {@code screen} is never taken as a key binding's name.
     */
    public static boolean isScreenAwait(String[] words) {
        return words != null && words.length >= 2 && AWAIT.equals(words[0]) && SCREEN.equals(words[1]);
    }

    /**
     * Parses {@code await screen [class] [timeoutTicks]}: a full class name (the screen or a
     * superclass of it), then ticks from 1 to {@link ScreenOptions#MAX_SCREEN_WAIT_TICKS}, both
     * optional, {@link ScreenOptions#DEFAULT_SCREEN_WAIT_TICKS} by default. Null when wrong.
     */
    public static ScreenAwait parseScreenAwait(String[] words) {
        if (!isScreenAwait(words) || words.length > 4) {
            return null;
        }
        String screenClass = "";
        int ticks = ScreenOptions.DEFAULT_SCREEN_WAIT_TICKS;
        int next = 2;
        // A class name never starts with a digit, so a word is the class or else the ticks.
        if (next < words.length && ScreenOptions.isClassName(words[next])) {
            screenClass = words[next];
            next++;
        }
        if (next < words.length) {
            if (!ScreenOptions.isScreenWaitTicks(words[next])) {
                return null;
            }
            ticks = Integer.parseInt(words[next]);
            next++;
        }
        return next == words.length ? new ScreenAwait(screenClass, ticks) : null;
    }

    /** The run's time limit for a screen wait of this many client ticks: those and the allowance. */
    public static int screenAwaitTimeout(int ticks) {
        return ticks + SCREEN_WAIT_ALLOWANCE_TICKS;
    }

    /**
     * The options of the screen wait's own step: it waits for the client's final answer, for the
     * given ticks, which may be longer than {@link #MAX_WAIT_TICKS} since the screen wait's
     * bounds are its own.
     *
     * @param words the screen wait's words as the client reads them
     */
    public static ClientWaitOptions forScreenWait(String[] words, int waitTicks) {
        ClientWaitOptions options = new ClientWaitOptions(words.clone(), DONE, waitTicks, "");
        options.ticksGiven = true;
        return options;
    }

    /** Whether the step these words start takes {@code wait}: every acting step but a key's release and focus. */
    static boolean takesWait(String[] words) {
        String step = words[0];
        if (InputOptions.KEY.equals(step)) {
            return words.length >= 3 && (InputOptions.PRESS.equals(words[2]) || InputOptions.HOLD.equals(words[2]));
        }
        return WAITING_STEPS.contains(step);
    }

    /**
     * Whether a step waits for the server to see its result with {@code wait=server}: a turn
     * ({@code look}, {@code face}) or a selection, whose result the server holds as the player's own.
     */
    static boolean takesServerWait(String step) {
        return InputOptions.LOOK.equals(step) || InputOptions.FACE.equals(step) || PlayerActionOptions.SELECT.equals(step);
    }

    /** Whether the step waits for the server to see its result, as well as for the client's answer. */
    public boolean waitsForServer() {
        return SERVER.equals(wait);
    }

    /** Whether the step these words start takes {@code expect}: a click, a hold, or a turn to an entity. */
    static boolean takesExpect(String[] words) {
        String step = words[0];
        if (InputOptions.FACE.equals(step)) {
            return words.length >= 2 && !InputOptions.BLOCK.equals(words[1]);
        }
        return PlayerActionOptions.USE.equals(step) || PlayerActionOptions.ATTACK.equals(step)
                || PlayerActionOptions.HOLD.equals(step);
    }

    /** The step's own words, without these options. */
    public String[] getWords() {
        return words.clone();
    }

    /** Whether the step waits in its bundle. */
    public boolean waits() {
        return !wait.isEmpty();
    }

    /**
     * {@link #STARTED}, {@link #DONE} or {@link #SERVER}; {@link #DONE} with an expected target unless
     * {@link #SERVER} was asked; empty when the step does not wait.
     */
    public String getWait() {
        return wait;
    }

    /** Ticks the step waits for its answer. */
    public int getWaitTicks() {
        return waitTicks;
    }

    /** The selector or UUID the step expects under the crosshair; empty for none. */
    public String getExpect() {
        return expect;
    }

    /** The words of {@code client await}: the input whose hold it waits for, and for how long. */
    public static final class Await {
        private final String input;
        private final int waitTicks;

        Await(String input, int waitTicks) {
            this.input = input;
            this.waitTicks = waitTicks;
        }

        /** {@code use}, {@code attack}, or a key binding's name. */
        public String getInput() {
            return input;
        }

        public int getWaitTicks() {
            return waitTicks;
        }
    }

    /** Parses {@code await <use|attack|binding> [waitTicks]}, the step first in lower case; null when wrong. */
    public static Await parseAwait(String[] words) {
        if (words == null || words.length < 2 || words.length > 3 || !AWAIT.equals(words[0])
                || !InputOptions.isBindingName(words[1])) {
            return null;
        }
        if (words.length == 3 && !WAIT_TICKS.matcher(words[2]).matches()) {
            return null;
        }
        return new Await(QuotedName.read(words[1]), words.length == 3 ? Integer.parseInt(words[2]) : DEFAULT_WAIT_TICKS);
    }
}
