package com.mahghuuuls.agenttesttoolkit.client.screen;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Text or an editing key typed into the open screen as a person types it. By default each
 * character goes into the keyboard queue as a person's key gives it: its key going down with the
 * character (the key of a US layout, {@link TypeKeys#keyOf}), then going up, and an editing key
 * as its key going down and up; one character or key at a client tick start, so the screen reads
 * them in order in its own input handling and Forge's screen keyboard events fire with each (a
 * mod's search field listens there). Since the key travels with the character, a typed letter
 * that is also a key binding acts as a person's would, such as {@code e} closing an inventory
 * that has no focused field. A character no key of that layout gives goes down on no key (key 0)
 * with the character, and no key-up follows, since no key went down. The direct route hands each
 * one, key and character, to the screen's own key handling at once, without those events; it is
 * taken when asked, or with the reason recorded when the queue cannot be used before anything
 * went in.
 *
 * <p>Whatever has the focus on the screen gets the keys; a field is focused by clicking it first.
 * When the step ends, the text of the screen's focused vanilla text field is read for the record.
 *
 * <p>What it needs of the running game is behind {@link Game}, so it holds no game type and its
 * stages are tested without one. Client thread only: started at a tick end, then given each tick
 * start and end.
 */
public final class TypeStep {

    /** What the step needs of the running game: the open screen, the keyboard queue, the screen's key handling. */
    public interface Game {
        Object currentScreen();

        /** Whether the keyboard queue can carry this key: on Cleanroom, a key its bridge has a scan code for. */
        boolean reaches(int keyCode);

        /** One event of a key, with its character (0 for none), into the keyboard queue; false when it cannot take it. */
        boolean queueKey(int keyCode, char character, boolean down);

        /** The queue's failure, named once after it failed; null otherwise. */
        String queueFailure();

        /** A character and its key through the open screen's own key handling; throws what the screen threw. */
        void typeDirect(char character, int keyCode) throws Exception;

        /** The text of the open screen's focused vanilla text field; null when there is none. */
        String fieldText();
    }

    /** How the step ended, for its owner's records and answer. */
    public interface Done {
        void finished(String result, String reason, Map<String, String> fields);
    }

    /** Some characters or keys went in through the queue, and then the queue failed. */
    public static final String REASON_QUEUE_FAILED = "queueFailed";
    /** The focused field's text is cut to this many characters in the record. */
    public static final int MAX_FIELD_TEXT = 100;
    /** The detail of an editing key the keyboard queue has no code for (on Cleanroom, no scan code). */
    static final String DETAIL_NO_SCAN_CODE = "noScanCode:";
    /** The detail of a key whose key-down went in and whose key-up could not follow. */
    static final String DETAIL_KEY_UP_NOT_QUEUED = "keyUpNotQueued";

    private final Game game;
    private final Object screen;
    /** The text, or null for an editing key. */
    private final String text;
    private final int keyCode;
    private final int units;
    private final Map<String, String> fields;
    private final Done done;
    private int sent;
    private boolean readDue;
    private boolean ended;

    private TypeStep(Game game, Object screen, String text, int keyCode, int units, Map<String, String> fields,
                     Done done) {
        this.game = game;
        this.screen = screen;
        this.text = text;
        this.keyCode = keyCode;
        this.units = units;
        this.fields = fields;
        this.done = done;
    }

    /**
     * The route of a step: the queue by default, the direct route when asked, and the direct route
     * with its reason when the queue cannot be used: {@code client focus lost} took the game's
     * focus, so the game reads no queued input, or the keyboard queue was not found or failed.
     */
    public static ClickRoute.Choice route(String asked, boolean keyQueue, boolean focusLost) {
        if (ClickRoute.DIRECT.equals(asked)) {
            return new ClickRoute.Choice(ClickRoute.DIRECT, null);
        }
        if (focusLost) {
            return new ClickRoute.Choice(ClickRoute.DIRECT, ClickRoute.FALLBACK_FOCUS_LOST);
        }
        if (!keyQueue) {
            return new ClickRoute.Choice(ClickRoute.DIRECT, ClickRoute.FALLBACK_NO_KEY_QUEUE);
        }
        return new ClickRoute.Choice(ClickRoute.QUEUE, null);
    }

    /**
     * Starts typing into the open screen, which the caller has checked is open. The direct route
     * types everything now and ends; the queue route sends its first character at the next tick
     * start.
     *
     * @param text    the text; null for an editing key
     * @param keyName the editing key's name when {@code text} is null
     * @param times   how many times the key is pressed; ignored for text
     * @return the running step; null when it ended at once
     */
    public static TypeStep start(Game game, Object screen, String text, String keyName, int times,
                                 ClickRoute.Choice route, Done done) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        int units;
        int keyCode = 0;
        if (text != null) {
            fields.put("chars", String.valueOf(text.length()));
            units = text.length();
        } else {
            keyCode = TypeKeys.code(keyName);
            fields.put("key", keyName);
            fields.put("times", String.valueOf(times));
            units = times;
        }
        TypeStep step = new TypeStep(game, screen, text, keyCode, units, fields, done);
        if (ClickRoute.QUEUE.equals(route.route)) {
            fields.put("route", ClickRoute.QUEUE);
            return step;
        }
        step.typeDirectly(route.fallback, null);
        return null;
    }

    public boolean isEnded() {
        return ended;
    }

    /**
     * A client tick start, before the game reads its input: the next character or key goes into
     * the queue, down and up, one per tick, so the screen has handled each before the next comes.
     */
    public void tickStart() {
        if (ended || readDue) {
            return;
        }
        if (game.currentScreen() != screen) {
            end("failed", ScreenTargets.REASON_SCREEN_CHANGED, null);
            return;
        }
        char character = text != null ? text.charAt(sent) : (char) 0;
        int code = text != null ? TypeKeys.keyOf(character) : keyCode;
        if (!game.reaches(code)) {
            if (text == null) {
                notQueued(DETAIL_NO_SCAN_CODE + code);
                return;
            }
            // A character whose key the queue cannot carry still travels on its own.
            code = 0;
        }
        if (!game.queueKey(code, character, true)) {
            notQueued(game.queueFailure());
            return;
        }
        // The key-down went in and was read, or will be: from here it is never typed again.
        sent++;
        if (code != 0 && !game.queueKey(code, (char) 0, false)) {
            // The key-down stays without its key-up. On Cleanroom it also stays the input queues'
            // pending key until the game reads it, later this tick, so a person's own text arriving
            // before then could be written into an editing key's key-down, which has no character.
            // It is not retried; the record says the key-up is missing.
            String failure = game.queueFailure();
            end("failed", REASON_QUEUE_FAILED,
                    failure == null ? DETAIL_KEY_UP_NOT_QUEUED : DETAIL_KEY_UP_NOT_QUEUED + "," + failure);
            return;
        }
        if (sent >= units) {
            readDue = true;
        }
    }

    /**
     * The queue cannot take the next character or key: before anything went in, all of it goes the
     * direct way, as a click does; after, the step fails, since what went in was read and sent
     * again directly it would be typed twice.
     */
    private void notQueued(String detail) {
        if (sent == 0) {
            typeDirectly(ClickRoute.FALLBACK_NO_KEY_QUEUE, detail);
        } else {
            end("failed", REASON_QUEUE_FAILED, detail);
        }
    }

    /** A client tick end: the game read the last character or key in this tick, so the step is done. */
    public void tickEnd() {
        if (!ended && readDue) {
            end("done", null, null);
        }
    }

    /** Everything through the screen's own key handling, in this tick; stops when the screen changes before the end. */
    private void typeDirectly(String fallback, String detail) {
        fields.put("route", ClickRoute.DIRECT);
        if (fallback != null) {
            fields.put("fallback", fallback);
        }
        while (sent < units) {
            if (game.currentScreen() != screen) {
                end("failed", ScreenTargets.REASON_SCREEN_CHANGED, detail);
                return;
            }
            try {
                if (text != null) {
                    char character = text.charAt(sent);
                    game.typeDirect(character, TypeKeys.keyOf(character));
                } else {
                    game.typeDirect((char) 0, keyCode);
                }
            } catch (Exception failure) {
                end("failed", failure.getClass().getSimpleName(), detail);
                return;
            }
            sent++;
        }
        end("done", null, detail);
    }

    private void end(String result, String reason, String detail) {
        ended = true;
        Map<String, String> out = new LinkedHashMap<String, String>(fields);
        out.put("typed", String.valueOf(sent));
        String field = game.fieldText();
        if (field != null) {
            out.put("fieldText", field.length() <= MAX_FIELD_TEXT ? field : field.substring(0, MAX_FIELD_TEXT));
        }
        if (detail != null) {
            out.put("detail", detail);
        }
        done.finished(result, reason, out);
    }
}
