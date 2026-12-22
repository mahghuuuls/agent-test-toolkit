package com.mahghuuuls.agenttesttoolkit.bundle;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What one command line needs before it runs and changes when it does, said without running it.
 *
 * <p>Built by the command that owns the words, with the same reader its own run uses, so the check of
 * a bundle and the run of it cannot disagree about what the words mean.
 */
public final class LineNeeds {

    /** Whether the words are ones the command takes. */
    enum Words { RIGHT, WRONG, NOT_CHECKED }

    /** What the line changes for the lines after it. */
    enum Effect { NONE, STARTS_SESSION, STOPS_SESSION, BINDS_OPERATOR, RELOADS_BUNDLES, UNKNOWN }

    /** The reason of a line that is no command of the toolkit's, so nothing here can read it. */
    public static final String REASON_NOT_TOOLKIT = "notToolkit";
    /** The reason of a toolkit command whose words only its run reads. */
    public static final String REASON_WORDS_NOT_READ = "wordsNotRead";
    /** The reason of words the command would refuse. */
    public static final String REASON_WRONG_WORDS = "wrongWords";

    final Words words;
    final String reason;
    /** For wrong words, what the command would answer; null otherwise. */
    final String detail;
    boolean needsSession;
    Effect effect = Effect.NONE;
    String bundle;
    boolean runsBundle;
    String claims;
    String usesFixture;
    String mayForget;
    String mayFind;
    boolean mayForgetAll;
    boolean mayFindAll;
    /** What the command would answer when a placeholder's real value makes the words wrong; null otherwise. */
    String mayBeWrong;
    String mayJoin;
    /** For each player the line names, whether a client with a given version is too old for it. */
    final Map<String, Predicate<String>> clients = new LinkedHashMap<String, Predicate<String>>();

    private LineNeeds(Words words, String reason, String detail) {
        this.words = words;
        this.reason = reason;
        this.detail = detail;
    }

    /** Words the command takes. */
    public static LineNeeds right() {
        return new LineNeeds(Words.RIGHT, null, null);
    }

    /** Words the command would refuse; {@code detail} is its answer. */
    public static LineNeeds wrong(String detail) {
        return new LineNeeds(Words.WRONG, REASON_WRONG_WORDS, detail);
    }

    /** A toolkit command whose words are read only while it runs. */
    public static LineNeeds wordsNotRead() {
        return new LineNeeds(Words.NOT_CHECKED, REASON_WORDS_NOT_READ, null);
    }

    /** A command of the game or of another mod. */
    public static LineNeeds notToolkit() {
        return new LineNeeds(Words.NOT_CHECKED, REASON_NOT_TOOLKIT, null);
    }

    /** The line fails without an active test session. */
    public LineNeeds needsSession() {
        needsSession = true;
        return this;
    }

    public LineNeeds startsSession() {
        effect = Effect.STARTS_SESSION;
        return this;
    }

    public LineNeeds stopsSession() {
        effect = Effect.STOPS_SESSION;
        return this;
    }

    public LineNeeds bindsOperator() {
        effect = Effect.BINDS_OPERATOR;
        return this;
    }

    /** The bundles after this line may be other ones than those loaded now. */
    public LineNeeds reloadsBundles() {
        effect = Effect.RELOADS_BUNDLES;
        return this;
    }

    /** The line can run other commands that nothing here can see. */
    public LineNeeds unknownEffect() {
        effect = Effect.UNKNOWN;
        return this;
    }

    /** The line runs this bundle. */
    public LineNeeds runs(String name) {
        bundle = name;
        runsBundle = true;
        return this;
    }

    /** The line names this bundle without running it. */
    public LineNeeds namesBundle(String name) {
        bundle = name;
        return this;
    }

    public LineNeeds claims(String handle) {
        claims = handle;
        return this;
    }

    /** The line acts on this handle, which an entity's tag from an earlier session can still bring back. */
    public LineNeeds usesFixture(String handle) {
        usesFixture = handle;
        return this;
    }

    /** After the line this handle may be gone. */
    public LineNeeds mayForget(String handle) {
        mayForget = handle;
        return this;
    }

    /** The line looks for an entity with this handle's tag, so the handle may be known after it. */
    public LineNeeds mayFind(String handle) {
        mayFind = handle;
        return this;
    }

    /** After the line every handle may be gone. */
    public LineNeeds mayForgetAll() {
        mayForgetAll = true;
        return this;
    }

    /** The line looks for every tagged entity, so handles not known before may be known after it. */
    public LineNeeds mayFindAll() {
        mayFindAll = true;
        return this;
    }

    /** The line waits for this player, who may come back with another client. */
    public LineNeeds mayJoin(String player) {
        mayJoin = player;
        return this;
    }

    /** The line goes to this named player's client; {@code tooOld} judges the version it said hello with. */
    public LineNeeds client(String player, Predicate<String> tooOld) {
        clients.put(player, tooOld);
        return this;
    }

    private static final String LONG_NAME = "The_Operator____";
    private static final String SHORT_NAME = "1";

    /** A name in a line that differs with a placeholder's value, so nobody can say it before the run. */
    static final String UNKNOWN_NAME = "${}";

    /**
     * One answer from two readings of a line whose placeholders had different values. Words are wrong
     * only when both readings say so, and a name that differs is {@link #UNKNOWN_NAME}.
     */
    static LineNeeds either(LineNeeds a, LineNeeds b) {
        if (a.words == Words.WRONG && b.words == Words.WRONG) {
            return new LineNeeds(Words.WRONG, a.reason, withPlaceholder(a.detail));
        }
        LineNeeds out = a.words == Words.WRONG ? b : a;
        LineNeeds other = out == a ? b : a;
        out.mayBeWrong = other.words == Words.WRONG ? withPlaceholder(other.detail) : null;
        out.bundle = same(a.bundle, b.bundle);
        out.claims = same(a.claims, b.claims);
        out.usesFixture = same(a.usesFixture, b.usesFixture);
        out.mayForget = same(a.mayForget, b.mayForget);
        out.mayFind = same(a.mayFind, b.mayFind);
        out.mayJoin = same(a.mayJoin, b.mayJoin);
        if (other.words != Words.WRONG) {
            // A refused reading names nobody.
            out.clients.keySet().retainAll(other.clients.keySet());
        }
        return out;
    }

    private static String withPlaceholder(String detail) {
        return detail == null ? null : detail.replace(LONG_NAME, "${operator.name}");
    }

    private static String same(String a, String b) {
        return a == null ? b == null ? null : UNKNOWN_NAME : a.equals(b) ? a : UNKNOWN_NAME;
    }

    /**
     * Two values for each placeholder, whose real value is known only when the line runs: the longest
     * name a player can have, and one that every reader of a name, a label or a number takes.
     */
    static final PlaceholderSource LONG_VALUES = new Values(LONG_NAME, "00000000-0000-0000-0000-000000000000");
    static final PlaceholderSource SHORT_VALUES = new Values(SHORT_NAME, "11111111-1111-1111-1111-111111111111");

    private static final class Values implements PlaceholderSource {
        private final String name;
        private final String uuid;

        Values(String name, String uuid) {
            this.name = name;
            this.uuid = uuid;
        }

        @Override
        public String operatorName() {
            return name;
        }

        @Override
        public String operatorUuid() {
            return uuid;
        }

        @Override
        public String operatorSelector() {
            return "@p[name=" + operatorName() + "]";
        }

        @Override
        public String fixtureUuid(String handle) {
            return uuid;
        }

        @Override
        public String unboundHint(String name) {
            return null;
        }
    }
}
