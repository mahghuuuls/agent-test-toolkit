package com.mahghuuuls.agenttesttoolkit.client.screen;

import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Typing into the open screen, stage by stage, against a fake game: a word's characters through
 * the queue as a person's keys, one per tick start and in order, the editing keys' down and up,
 * the direct route and its fallbacks, a key-up that cannot follow, a screen that changes, and the
 * focused field's text in the record.
 */
class TypeStepTest {

    /** The game as the step sees it: what went into the queue or to the screen, in order. */
    private static final class FakeGame implements TypeStep.Game {
        Object screen = new Object();
        /** Each queued event as key, character (or -) and v for down, ^ for up. */
        final List<String> queued = new ArrayList<String>();
        final List<String> direct = new ArrayList<String>();
        /** The queue takes this many events, then fails. */
        int queueTakes = Integer.MAX_VALUE;
        /** Keys the queue has no code for. */
        final Set<Integer> unreached = new HashSet<Integer>();
        String field;

        @Override
        public Object currentScreen() {
            return screen;
        }

        @Override
        public boolean reaches(int keyCode) {
            return keyCode > 0 && !unreached.contains(keyCode);
        }

        @Override
        public boolean queueKey(int keyCode, char character, boolean down) {
            if (queueTakes-- <= 0) {
                return false;
            }
            queued.add(keyCode + (character == 0 ? "-" : String.valueOf(character)) + (down ? "v" : "^"));
            return true;
        }

        @Override
        public String queueFailure() {
            return "IllegalStateException";
        }

        @Override
        public void typeDirect(char character, int keyCode) {
            direct.add(keyCode + (character == 0 ? "-" : String.valueOf(character)));
        }

        @Override
        public String fieldText() {
            return field;
        }
    }

    private static final class Outcome implements TypeStep.Done {
        String result;
        String reason;
        Map<String, String> fields;
        int calls;

        @Override
        public void finished(String result, String reason, Map<String, String> fields) {
            this.result = result;
            this.reason = reason;
            this.fields = fields;
            calls++;
        }
    }

    private static final ClickRoute.Choice QUEUE = TypeStep.route("", true, false);

    private static void tick(TypeStep step) {
        step.tickStart();
        step.tickEnd();
    }

    @Test
    @DisplayName("a word goes in one character per tick start, in order, each as its key going down with the character and up, and is done at the end of the tick that read the last")
    void wordInOrder() {
        FakeGame game = new FakeGame();
        Outcome outcome = new Outcome();
        TypeStep step = TypeStep.start(game, game.screen, "Sto", null, 1, QUEUE, outcome);
        assertNotNull(step);
        assertTrue(game.queued.isEmpty(), "nothing before the next tick start");
        List<Integer> afterEachTick = new ArrayList<Integer>();
        for (int i = 0; i < 3; i++) {
            step.tickStart();
            afterEachTick.add(game.queued.size());
            if (i < 2) {
                step.tickEnd();
                assertNull(outcome.result, "not done after tick " + i);
            }
        }
        assertEquals(Arrays.asList(2, 4, 6), afterEachTick, "one character, down and up, a tick");
        assertEquals(Arrays.asList(Keyboard.KEY_S + "Sv", Keyboard.KEY_S + "-^", Keyboard.KEY_T + "tv",
                Keyboard.KEY_T + "-^", Keyboard.KEY_O + "ov", Keyboard.KEY_O + "-^"), game.queued,
                "a capital on its letter's key, carried as the capital; no Shift");
        game.field = "Sto";
        step.tickEnd();
        assertTrue(step.isEnded());
        assertEquals("done", outcome.result);
        assertEquals("3", outcome.fields.get("chars"));
        assertEquals("3", outcome.fields.get("typed"));
        assertEquals("queue", outcome.fields.get("route"));
        assertEquals("Sto", outcome.fields.get("fieldText"));
        assertTrue(game.direct.isEmpty());
        tick(step);
        assertEquals(6, game.queued.size(), "nothing after the end");
        assertEquals(1, outcome.calls);
    }

    @Test
    @DisplayName("a character no key gives goes down on key 0 with the character and no key-up; one whose key the queue cannot carry, too")
    void characterWithoutKey() {
        FakeGame game = new FakeGame();
        game.unreached.add(Keyboard.KEY_A);
        Outcome outcome = new Outcome();
        TypeStep step = TypeStep.start(game, game.screen, "éa", null, 1, QUEUE, outcome);
        tick(step);
        tick(step);
        assertEquals(Arrays.asList("0év", "0av"), game.queued);
        assertEquals("done", outcome.result);
    }

    @Test
    @DisplayName("an editing key goes down and up in one tick start, once a tick, as many times as asked")
    void keyTimes() {
        FakeGame game = new FakeGame();
        Outcome outcome = new Outcome();
        TypeStep step = TypeStep.start(game, game.screen, null, "backspace", 3, QUEUE, outcome);
        for (int i = 0; i < 3; i++) {
            tick(step);
        }
        assertEquals(Arrays.asList("14-v", "14-^", "14-v", "14-^", "14-v", "14-^"), game.queued);
        assertEquals("done", outcome.result);
        assertEquals("backspace", outcome.fields.get("key"));
        assertEquals("3", outcome.fields.get("times"));
        assertNull(outcome.fields.get("chars"));
        assertNull(outcome.fields.get("fieldText"), "no focused field, no fieldText");
    }

    @Test
    @DisplayName("the direct route types everything at once through the screen's key handling, key and character, with the fallback's reason when the queue was meant")
    void directRoute() {
        FakeGame game = new FakeGame();
        Outcome outcome = new Outcome();
        assertNull(TypeStep.start(game, game.screen, "e1", null, 1, TypeStep.route("direct", true, false), outcome));
        assertEquals(Arrays.asList(Keyboard.KEY_E + "e", Keyboard.KEY_1 + "1"), game.direct);
        assertEquals("done", outcome.result);
        assertEquals("direct", outcome.fields.get("route"));
        assertNull(outcome.fields.get("fallback"), "asked, so no fallback");

        FakeGame noQueue = new FakeGame();
        Outcome fallback = new Outcome();
        assertNull(TypeStep.start(noQueue, noQueue.screen, null, "enter", 2, TypeStep.route("", false, false), fallback));
        assertEquals(Arrays.asList("28-", "28-"), noQueue.direct);
        assertEquals("noKeyQueue", fallback.fields.get("fallback"));
        assertTrue(noQueue.queued.isEmpty());
    }

    @Test
    @DisplayName("the route: the queue by default, direct when asked, and direct with the reason after a focus loss or without a queue")
    void routeChoice() {
        assertEquals(ClickRoute.QUEUE, TypeStep.route("", true, false).route);
        assertEquals(ClickRoute.QUEUE, TypeStep.route("queue", true, false).route);
        ClickRoute.Choice asked = TypeStep.route("direct", false, true);
        assertEquals(ClickRoute.DIRECT, asked.route);
        assertNull(asked.fallback);
        assertEquals(ClickRoute.FALLBACK_FOCUS_LOST, TypeStep.route("", true, true).fallback);
        assertEquals(ClickRoute.FALLBACK_NO_KEY_QUEUE, TypeStep.route("queue", false, false).fallback);
    }

    @Test
    @DisplayName("a queue that fails before anything went in sends it all the direct way; one that fails later ends failed, nothing sent twice")
    void queueFails() {
        FakeGame first = new FakeGame();
        first.queueTakes = 0;
        Outcome direct = new Outcome();
        TypeStep step = TypeStep.start(first, first.screen, "hi", null, 1, QUEUE, direct);
        step.tickStart();
        assertEquals(Arrays.asList(Keyboard.KEY_H + "h", Keyboard.KEY_I + "i"), first.direct);
        assertEquals("done", direct.result);
        assertEquals("direct", direct.fields.get("route"));
        assertEquals("noKeyQueue", direct.fields.get("fallback"));
        assertEquals("IllegalStateException", direct.fields.get("detail"));

        FakeGame later = new FakeGame();
        later.queueTakes = 2;
        Outcome failed = new Outcome();
        TypeStep partly = TypeStep.start(later, later.screen, "hi", null, 1, QUEUE, failed);
        tick(partly);
        partly.tickStart();
        assertEquals("failed", failed.result);
        assertEquals(TypeStep.REASON_QUEUE_FAILED, failed.reason);
        assertEquals("1", failed.fields.get("typed"));
        assertTrue(later.direct.isEmpty(), "what went in is not typed again");
    }

    @Test
    @DisplayName("a key whose key-down went in and whose key-up could not follow ends failed, and is not typed again the direct way")
    void keyUpFails() {
        FakeGame game = new FakeGame();
        game.queueTakes = 1;
        Outcome outcome = new Outcome();
        TypeStep step = TypeStep.start(game, game.screen, null, "enter", 1, QUEUE, outcome);
        step.tickStart();
        assertEquals(Arrays.asList("28-v"), game.queued);
        assertTrue(game.direct.isEmpty(), "never sent twice");
        assertEquals("failed", outcome.result);
        assertEquals(TypeStep.REASON_QUEUE_FAILED, outcome.reason);
        assertEquals("1", outcome.fields.get("typed"));
        assertEquals("keyUpNotQueued,IllegalStateException", outcome.fields.get("detail"));

        FakeGame text = new FakeGame();
        text.queueTakes = 1;
        Outcome textOutcome = new Outcome();
        TypeStep.start(text, text.screen, "ab", null, 1, QUEUE, textOutcome).tickStart();
        assertTrue(text.direct.isEmpty(), "a character's key-down that went in is not typed again either");
        assertEquals(TypeStep.REASON_QUEUE_FAILED, textOutcome.reason);
    }

    @Test
    @DisplayName("an editing key the queue has no code for goes the direct way with a detail naming it, or fails after keys went in")
    void editingKeyWithoutScanCode() {
        FakeGame game = new FakeGame();
        game.unreached.add(TypeKeys.code("home"));
        Outcome outcome = new Outcome();
        TypeStep.start(game, game.screen, null, "home", 2, QUEUE, outcome).tickStart();
        assertEquals(Arrays.asList("199-", "199-"), game.direct);
        assertEquals("noKeyQueue", outcome.fields.get("fallback"));
        assertEquals("noScanCode:199", outcome.fields.get("detail"));
    }

    @Test
    @DisplayName("a screen that changes before the text is through ends it failed with what was typed; the last key closing it is done")
    void screenChanges() {
        FakeGame game = new FakeGame();
        Outcome outcome = new Outcome();
        TypeStep step = TypeStep.start(game, game.screen, "abc", null, 1, QUEUE, outcome);
        tick(step);
        game.screen = new Object();
        step.tickStart();
        assertEquals("failed", outcome.result);
        assertEquals(ScreenTargets.REASON_SCREEN_CHANGED, outcome.reason);
        assertEquals("1", outcome.fields.get("typed"));

        FakeGame chat = new FakeGame();
        Outcome sent = new Outcome();
        TypeStep enter = TypeStep.start(chat, chat.screen, null, "enter", 1, QUEUE, sent);
        enter.tickStart();
        chat.screen = null;
        enter.tickEnd();
        assertEquals("done", sent.result, "Enter closing the chat is the step's own effect");
    }

    @Test
    @DisplayName("the focused field's text is cut to 100 characters")
    void fieldTextCut() {
        FakeGame game = new FakeGame();
        char[] long150 = new char[150];
        Arrays.fill(long150, 'x');
        game.field = new String(long150);
        Outcome outcome = new Outcome();
        TypeStep.start(game, game.screen, "x", null, 1, TypeStep.route("direct", true, false), outcome);
        assertEquals(TypeStep.MAX_FIELD_TEXT, outcome.fields.get("fieldText").length());
    }

    @Test
    @DisplayName("the editing key table has a code for every name the parser takes, the keyboard library's own")
    void keyTable() {
        assertEquals(new LinkedHashSet<String>(ScreenOptions.TYPE_KEYS), TypeKeys.names());
        assertEquals(Keyboard.KEY_BACK, TypeKeys.code("backspace"));
        assertEquals(Keyboard.KEY_TAB, TypeKeys.code("tab"));
        assertEquals(Keyboard.KEY_RETURN, TypeKeys.code("enter"));
        assertEquals(Keyboard.KEY_ESCAPE, TypeKeys.code("escape"));
        assertEquals(Keyboard.KEY_HOME, TypeKeys.code("home"));
        assertEquals(Keyboard.KEY_UP, TypeKeys.code("up"));
        assertEquals(Keyboard.KEY_LEFT, TypeKeys.code("left"));
        assertEquals(Keyboard.KEY_RIGHT, TypeKeys.code("right"));
        assertEquals(Keyboard.KEY_END, TypeKeys.code("end"));
        assertEquals(Keyboard.KEY_DOWN, TypeKeys.code("down"));
        assertEquals(Keyboard.KEY_DELETE, TypeKeys.code("delete"));
        assertEquals(0, TypeKeys.code("space"));
        assertEquals(0, TypeKeys.code(null));
    }

    @Test
    @DisplayName("each character's key is the US layout's, by the keyboard library's names; a shifted symbol shares its key; none for other characters")
    void characterTable() {
        // The library's constants, compiled in: its class is not on the test's path.
        String letters = "abcdefghijklmnopqrstuvwxyz";
        int[] letterKeys = {Keyboard.KEY_A, Keyboard.KEY_B, Keyboard.KEY_C, Keyboard.KEY_D, Keyboard.KEY_E,
                Keyboard.KEY_F, Keyboard.KEY_G, Keyboard.KEY_H, Keyboard.KEY_I, Keyboard.KEY_J, Keyboard.KEY_K,
                Keyboard.KEY_L, Keyboard.KEY_M, Keyboard.KEY_N, Keyboard.KEY_O, Keyboard.KEY_P, Keyboard.KEY_Q,
                Keyboard.KEY_R, Keyboard.KEY_S, Keyboard.KEY_T, Keyboard.KEY_U, Keyboard.KEY_V, Keyboard.KEY_W,
                Keyboard.KEY_X, Keyboard.KEY_Y, Keyboard.KEY_Z};
        for (int i = 0; i < letters.length(); i++) {
            char letter = letters.charAt(i);
            assertEquals(letterKeys[i], TypeKeys.keyOf(letter), String.valueOf(letter));
            assertEquals(letterKeys[i], TypeKeys.keyOf(Character.toUpperCase(letter)), "capital " + letter);
        }
        int[] digitKeys = {Keyboard.KEY_0, Keyboard.KEY_1, Keyboard.KEY_2, Keyboard.KEY_3, Keyboard.KEY_4,
                Keyboard.KEY_5, Keyboard.KEY_6, Keyboard.KEY_7, Keyboard.KEY_8, Keyboard.KEY_9};
        for (char digit = '0'; digit <= '9'; digit++) {
            assertEquals(digitKeys[digit - '0'], TypeKeys.keyOf(digit), String.valueOf(digit));
        }
        assertEquals(Keyboard.KEY_1, TypeKeys.keyOf('!'));
        assertEquals(Keyboard.KEY_0, TypeKeys.keyOf(')'));
        assertEquals(Keyboard.KEY_SPACE, TypeKeys.keyOf(' '));
        assertEquals(Keyboard.KEY_MINUS, TypeKeys.keyOf('_'));
        assertEquals(Keyboard.KEY_EQUALS, TypeKeys.keyOf('+'));
        assertEquals(Keyboard.KEY_LBRACKET, TypeKeys.keyOf('{'));
        assertEquals(Keyboard.KEY_RBRACKET, TypeKeys.keyOf(']'));
        assertEquals(Keyboard.KEY_SEMICOLON, TypeKeys.keyOf(':'));
        assertEquals(Keyboard.KEY_APOSTROPHE, TypeKeys.keyOf('"'));
        assertEquals(Keyboard.KEY_GRAVE, TypeKeys.keyOf('~'));
        assertEquals(Keyboard.KEY_BACKSLASH, TypeKeys.keyOf('|'));
        assertEquals(Keyboard.KEY_COMMA, TypeKeys.keyOf('<'));
        assertEquals(Keyboard.KEY_PERIOD, TypeKeys.keyOf('.'));
        assertEquals(Keyboard.KEY_SLASH, TypeKeys.keyOf('?'));
        assertEquals(0, TypeKeys.keyOf('é'));
        assertEquals(0, TypeKeys.keyOf('§'));
        assertEquals(0, TypeKeys.keyOf('\t'), "no control character is typed by key");
    }
}
