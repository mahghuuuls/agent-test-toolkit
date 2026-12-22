package com.mahghuuuls.agenttesttoolkit.bundle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Reads a bundle and the bundles it runs, in the order they would run, and says which commands would
 * fail as written. Nothing is run and nothing is changed.
 *
 * <p>It follows a small picture of the test session, its fixtures and the clients, which starts as they
 * are now. What a command means is asked of {@link Reader}, so this class knows no command's words. When
 * the picture is not certain, a finding is {@link Kind#POSSIBLE} and never a problem: a reader must be
 * able to trust that a problem is one.
 */
public final class BundleCheck {

    /** How sure a finding is. */
    public enum Kind {
        /** Fails as written. */
        PROBLEM("problem"),
        /** Fails or passes depending on the run. */
        POSSIBLE("possible"),
        /** Not read, so nothing is said about it. */
        NOT_CHECKED("notChecked");

        private final String word;

        Kind(String word) {
            this.word = word;
        }

        /** The word the records use. */
        public String word() {
            return word;
        }
    }

    public static final String REASON_UNKNOWN_BUNDLE = "unknownBundle";
    /** A bundle that would run itself, or a nesting deeper than a run allows. */
    public static final String REASON_NESTING = "nestingRefused";
    public static final String REASON_NO_SESSION = "noSession";
    public static final String REASON_NOT_CLAIMED = "fixtureNotClaimed";
    public static final String REASON_NO_OPERATOR = "operatorNotBound";
    public static final String REASON_OLD_CLIENT = "clientTooOld";
    /** The check stopped at this command, since the bundles run more commands than it reads. */
    public static final String REASON_TOO_MANY = "tooManyCommands";

    /**
     * The most commands one check reads, nested ones counted each time they would run. Bundles that run
     * each other a few times over multiply, and the check answers within the tick it was asked in.
     */
    static final int MAX_COMMANDS = 10000;

    /** Says what a command line needs, without running it. */
    public interface Reader {
        LineNeeds read(String commandLine);
    }

    /** What exists now, before the bundle would start. */
    public interface Start {
        boolean hasSession();

        boolean hasOperator();

        boolean hasFixture(String handle);

        /** The toolkit version this player's client said hello with; null when that is not known. */
        String clientVersion(String player);
    }

    /** One thing found at one command. */
    public static final class Finding {
        public final Kind kind;
        public final String bundle;
        /** The command's place in its bundle, counted from 0 as a run's records count it. */
        public final int index;
        public final String command;
        public final String reason;
        /** What the reason is about, such as the missing handle; null when the reason says it all. */
        public final String detail;
        /** The bundles from the checked one to this one, for a command of a nested bundle; null otherwise. */
        public final String chain;

        private Finding(Kind kind, BundleCallStack stack, int index, String command, String reason, String detail) {
            this.kind = kind;
            this.bundle = stack.getCurrentName();
            this.index = index;
            this.command = command;
            this.reason = reason;
            this.detail = detail;
            this.chain = stack.getDepth() == 1 ? null : stack.describe();
        }
    }

    private enum Known { YES, NO, MAYBE;

        static Known of(boolean yes) {
            return yes ? YES : NO;
        }

        static Known either(Known a, Known b) {
            return a == b ? a : MAYBE;
        }
    }

    /** What is known at one point of the walk. */
    private static final class Picture {
        Known session;
        Known operator;
        final Map<String, Known> fixtures = new HashMap<String, Known>();
        /** A handle not in the map: null while it is still as at the start. */
        Known otherFixtures;
        /** Any handle can have been found again by its tag. */
        boolean found;
        final Set<String> rejoined = new HashSet<String>();
        /** The bundles may be other ones than those loaded now. */
        boolean reloaded;

        Picture copy() {
            Picture out = new Picture();
            out.session = session;
            out.operator = operator;
            out.fixtures.putAll(fixtures);
            out.otherFixtures = otherFixtures;
            out.found = found;
            out.rejoined.addAll(rejoined);
            out.reloaded = reloaded;
            return out;
        }

        void newSession(Known active) {
            session = active;
            operator = Known.NO;
            fixtures.clear();
            otherFixtures = Known.NO;
            found = false;
        }

        void forgetFixtures() {
            fixtures.clear();
            otherFixtures = Known.MAYBE;
        }

        void forget() {
            session = Known.MAYBE;
            operator = Known.MAYBE;
            forgetFixtures();
            reloaded = true;
            rejoined.add(LineNeeds.UNKNOWN_NAME);
        }
    }

    private final Function<String, BundleDefinition> bundles;
    private final Reader reader;
    private final Start start;
    private final List<Finding> findings = new ArrayList<Finding>();
    private final Set<String> seen = new HashSet<String>();
    private Picture now = new Picture();
    /** What holds at any place a nested run can stop at while its caller goes on; null when none can. */
    private Picture reached;
    private int commands;
    private boolean stopped;

    private BundleCheck(Function<String, BundleDefinition> bundles, Reader reader, Start start) {
        this.bundles = bundles;
        this.reader = reader;
        this.start = start;
        now.session = Known.of(start.hasSession());
        now.operator = Known.of(start.hasOperator());
    }

    /**
     * @param bundles finds a loaded bundle by name, null when there is none
     */
    public static BundleCheck of(BundleDefinition bundle, Function<String, BundleDefinition> bundles, Reader reader,
                                 Start start) {
        BundleCheck check = new BundleCheck(bundles, reader, start);
        check.walk(bundle, BundleCallStack.root(bundle.getName()), false);
        return check;
    }

    /** In the order the commands would run; the same finding at the same command only once. */
    public List<Finding> getFindings() {
        return Collections.unmodifiableList(findings);
    }

    /** How many commands were read, a nested bundle's counted each time it would run. */
    public int getCommands() {
        return commands;
    }

    public int count(Kind kind) {
        int count = 0;
        for (Finding finding : findings) {
            if (finding.kind == kind) {
                count++;
            }
        }
        return count;
    }

    /** @param uncertain whether a failure in here can be part of a passing run, or may not happen at all */
    private void walk(BundleDefinition bundle, BundleCallStack stack, boolean uncertain) {
        List<BundleCommand> lines = bundle.getCommands();
        for (int index = 0; index < lines.size() && !stopped; index++) {
            BundleCommand line = lines.get(index);
            if (commands == MAX_COMMANDS) {
                stopped = true;
                findings.add(new Finding(Kind.NOT_CHECKED, stack, index, line.getCommand(), REASON_TOO_MANY,
                        String.valueOf(MAX_COMMANDS)));
                return;
            }
            commands++;
            boolean mayFail = !line.getToleratedFailures().isEmpty() || line.getExpectedFailure() != null;
            // A step that may fail may have changed nothing, so what holds after it is either of the two.
            Picture before = mayFail ? now.copy() : null;
            new Step(stack, index, line.getCommand(), uncertain || mayFail, mayFail || !bundle.isStopOnFailure()).check();
            if (before != null) {
                now = either(before, now, false);
            }
            if (reached != null) {
                reached = either(reached, now, false);
            }
        }
    }

    private Known fixture(Picture picture, String handle) {
        Known known = picture.fixtures.get(handle);
        if (known == null) {
            known = picture.otherFixtures != null ? picture.otherFixtures : Known.of(start.hasFixture(handle));
        }
        return known == Known.NO && picture.found ? Known.MAYBE : known;
    }

    /** @param keepSure whether what surely exists in {@code b} stays sure */
    private Picture either(Picture a, Picture b, boolean keepSure) {
        BinaryOperator<Known> merge = (x, y) -> keepSure && y == Known.YES ? y : Known.either(x, y);
        Picture out = new Picture();
        out.session = merge.apply(a.session, b.session);
        out.operator = merge.apply(a.operator, b.operator);
        out.otherFixtures = a.otherFixtures == b.otherFixtures ? a.otherFixtures : Known.MAYBE;
        Set<String> handles = new HashSet<String>(a.fixtures.keySet());
        handles.addAll(b.fixtures.keySet());
        for (String handle : handles) {
            out.fixtures.put(handle, merge.apply(fixture(a, handle), fixture(b, handle)));
        }
        out.found = a.found || b.found;
        out.rejoined.addAll(a.rejoined);
        out.rejoined.addAll(b.rejoined);
        out.reloaded = a.reloaded || b.reloaded;
        return out;
    }

    /** The check of one command. */
    private final class Step {
        private final BundleCallStack stack;
        private final int index;
        private final String command;
        private final boolean uncertain;
        /** Whether the bundle goes on when this command fails. */
        private final boolean goesOn;

        Step(BundleCallStack stack, int index, String command, boolean uncertain, boolean goesOn) {
            this.stack = stack;
            this.index = index;
            this.command = command;
            this.uncertain = uncertain;
            this.goesOn = goesOn;
        }

        void check() {
            for (String name : Placeholders.names(command)) {
                placeholder(name);
            }
            LineNeeds needs = read(LineNeeds.LONG_VALUES);
            if (Placeholders.containsAny(command)) {
                needs = LineNeeds.either(needs, read(LineNeeds.SHORT_VALUES));
            }
            if (needs.words == LineNeeds.Words.WRONG) {
                add(Kind.PROBLEM, needs.reason, needs.detail);
                return;
            }
            if (needs.mayBeWrong != null) {
                add(Kind.POSSIBLE, LineNeeds.REASON_WRONG_WORDS, needs.mayBeWrong);
            }
            if (needs.words == LineNeeds.Words.NOT_CHECKED) {
                add(Kind.NOT_CHECKED, needs.reason, null);
            }
            if (needs.needsSession) {
                missing(now.session, REASON_NO_SESSION, null);
            }
            if (needs.usesFixture != null && now.session != Known.NO
                    && fixture(now, needs.usesFixture) != Known.YES) {
                // Never certain: an entity can still carry the handle's tag from an earlier session.
                add(Kind.POSSIBLE, REASON_NOT_CLAIMED,
                        LineNeeds.UNKNOWN_NAME.equals(needs.usesFixture) ? null : needs.usesFixture);
            }
            for (Map.Entry<String, Predicate<String>> client : needs.clients.entrySet()) {
                client(client.getKey(), client.getValue());
            }
            if (needs.bundle != null) {
                bundle(needs.bundle, needs.runsBundle);
            }
            apply(needs);
        }

        private LineNeeds read(PlaceholderSource values) {
            try {
                return reader.read(Placeholders.substitute(command, values));
            } catch (PlaceholderException impossible) {
                // Every value here is a safe one.
                return LineNeeds.wordsNotRead();
            }
        }

        private void placeholder(String name) {
            String handle = Placeholders.fixtureHandle(name);
            if (now.session == Known.NO) {
                // Neither an operator nor a fixture is bound without a session.
                add(Kind.PROBLEM, REASON_NO_SESSION, name);
            } else if (handle != null) {
                missing(fixture(now, handle), REASON_NOT_CLAIMED, handle);
            } else if (now.operator != Known.YES) {
                // Never certain: a run from the inbox binds the player who opened it by itself.
                add(Kind.POSSIBLE, REASON_NO_OPERATOR, name);
                // Said once: binding one answers it for every command after this one too.
                now.operator = Known.YES;
            }
        }

        private void client(String player, Predicate<String> tooOld) {
            // A name that does not stand in the line was made with a value that only stands in for the real one.
            String version = command.contains(player) ? start.clientVersion(player) : null;
            if (version != null && tooOld.test(version)) {
                add(now.rejoined.contains(player.toLowerCase(Locale.ROOT))
                                || now.rejoined.contains(LineNeeds.UNKNOWN_NAME) ? Kind.POSSIBLE : Kind.PROBLEM,
                        REASON_OLD_CLIENT, player + " " + version);
            }
        }

        private void bundle(String name, boolean runs) {
            if (LineNeeds.UNKNOWN_NAME.equals(name)) {
                add(Kind.POSSIBLE, REASON_UNKNOWN_BUNDLE, null);
                if (runs) {
                    now.forget();
                }
                return;
            }
            BundleDefinition child = bundles.apply(name);
            if (child == null) {
                add(now.reloaded ? Kind.POSSIBLE : Kind.PROBLEM, REASON_UNKNOWN_BUNDLE, name);
                if (runs && now.reloaded) {
                    // It may be loaded now, and do anything.
                    now.forget();
                }
                return;
            }
            if (!runs) {
                return;
            }
            String refused = stack.rejectionReason(child.getName());
            if (refused != null) {
                // By the names of the runs under way, which a reload does not change.
                add(Kind.PROBLEM, REASON_NESTING, refused);
                return;
            }
            boolean mayDiffer = now.reloaded;
            // A nested run stops at its first failure, and then only the steps before it changed something.
            Picture outer = reached;
            if (goesOn) {
                reached = now.copy();
            }
            walk(child, stack.push(child.getName()), uncertain || mayDiffer);
            if (goesOn) {
                // When that failure fails the whole run too, what it left out is not worth a finding of its own.
                Picture places = reached;
                reached = outer == null ? null : either(outer, places, false);
                now = either(places, now, !uncertain);
            }
            if (mayDiffer) {
                now.forget();
            }
        }

        private void apply(LineNeeds needs) {
            switch (needs.effect) {
                case STARTS_SESSION:
                    now.newSession(Known.YES);
                    break;
                case STOPS_SESSION:
                    now.newSession(Known.NO);
                    break;
                case BINDS_OPERATOR:
                    now.operator = Known.YES;
                    break;
                case RELOADS_BUNDLES:
                    now.reloaded = true;
                    break;
                case UNKNOWN:
                    now.forget();
                    break;
                default:
                    break;
            }
            if (LineNeeds.UNKNOWN_NAME.equals(needs.claims)) {
                now.found = true;
            } else if (needs.claims != null) {
                now.fixtures.put(needs.claims, Known.YES);
            }
            if (needs.mayForgetAll || LineNeeds.UNKNOWN_NAME.equals(needs.mayForget)) {
                now.forgetFixtures();
            } else if (needs.mayForget != null) {
                now.fixtures.put(needs.mayForget, Known.MAYBE);
            }
            if (needs.mayFindAll || LineNeeds.UNKNOWN_NAME.equals(needs.mayFind)) {
                now.found = true;
            } else if (needs.mayFind != null) {
                now.fixtures.put(needs.mayFind, Known.either(fixture(now, needs.mayFind), Known.YES));
            }
            if (needs.mayJoin != null) {
                now.rejoined.add(needs.mayJoin.toLowerCase(Locale.ROOT));
            }
        }

        /** A finding when something is missing, or may be. */
        private void missing(Known known, String reason, String detail) {
            if (known != Known.YES) {
                add(known == Known.NO ? Kind.PROBLEM : Kind.POSSIBLE, reason, detail);
            }
        }

        private void add(Kind kind, String reason, String detail) {
            Kind sure = kind == Kind.PROBLEM && uncertain ? Kind.POSSIBLE : kind;
            // A bundle that runs many times would say the same about each of its commands every time. A
            // command can lack several things, one session, and a nesting's detail is only the way there.
            String about = REASON_NO_SESSION.equals(reason) || REASON_NESTING.equals(reason) ? null : detail;
            if (seen.add(stack.getCurrentName() + '\n' + index + '\n' + sure + '\n' + reason + '\n' + about)) {
                findings.add(new Finding(sure, stack, index, command, reason, detail));
            }
        }
    }
}
