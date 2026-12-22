package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCheck;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRegistry;
import com.mahghuuuls.agenttesttoolkit.bundle.ExampleFiles;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the check of a bundle says, with the commands of the real {@code /devtool} and bundle files read as the game reads them. */
class BundleCheckTest {

    @TempDir
    File dir;

    private final BundleRegistry registry = new BundleRegistry();
    private boolean session;
    private boolean operator;
    private final Set<String> fixtures = new HashSet<String>();
    private String version;
    private String steveVersion;
    private String halfNamed;

    private final BundleCheck.Start start = new BundleCheck.Start() {
        @Override
        public boolean hasSession() {
            return session;
        }

        @Override
        public boolean hasOperator() {
            return operator;
        }

        @Override
        public boolean hasFixture(String handle) {
            return fixtures.contains(handle);
        }

        @Override
        public String clientVersion(String player) {
            return "Alex".equals(player) || player.equals(halfNamed) ? version : "Steve".equals(player) ? steveVersion : null;
        }
    };

    private void load(String json) throws Exception {
        Files.write(new File(dir, "b.json").toPath(), json.getBytes(StandardCharsets.UTF_8));
        BundleRegistry.LoadReport report = registry.loadFrom(dir);
        assertFalse(report.hasProblems(), String.valueOf(report.getProblems()));
    }

    private static String bundle(String name, String... commands) {
        List<String> lines = new ArrayList<String>();
        for (String command : commands) {
            lines.add(command.startsWith("{") ? command : '"' + command + '"');
        }
        return '"' + name + "\": {\"commands\": [" + String.join(",", lines) + "]}";
    }

    private BundleCheck check(String name) {
        return BundleCheck.of(registry.get(name), registry::get, new DevToolCommand().lineReader, start);
    }

    /** The findings of a bundle {@code a} with these commands, as "kind index reason detail". */
    private List<String> found(String... commands) throws Exception {
        load("{" + bundle("a", commands) + "}");
        return said(check("a"));
    }

    private static List<String> said(BundleCheck check) {
        List<String> said = new ArrayList<String>();
        for (BundleCheck.Finding f : check.getFindings()) {
            said.add(f.kind.word() + " " + (f.chain == null ? "" : f.bundle + ":") + f.index + " " + f.reason
                    + (f.detail == null || "wrongWords".equals(f.reason) ? "" : " " + f.detail));
        }
        return said;
    }

    private static List<String> list(String... said) {
        return Arrays.asList(said);
    }

    @Test
    @DisplayName("a command that needs a session is a problem before one starts and after it stops, and none between")
    void session() throws Exception {
        assertEquals(list("problem 0 noSession", "problem 4 noSession"), found("devtool ride dismount Alex",
                "devtool session start s", "devtool ride dismount Alex", "devtool session stop", "devtool fixture list"));
        session = true;
        assertEquals(list(), found("devtool ride dismount Alex"));
    }

    @Test
    @DisplayName("a session started in a nested bundle holds after it; a nested finding names its bundle")
    void nested() throws Exception {
        load("{" + bundle("a", "devtool run b", "devtool ride dismount Alex") + ","
                + bundle("b", "devtool ride dismount Alex", "devtool session start s") + "}");
        BundleCheck check = check("a");
        assertEquals(list("problem b:0 noSession"), said(check));
        assertTrue(check.getFindings().get(0).chain.contains("a"));
        assertEquals(4, check.getCommands());
    }

    @Test
    @DisplayName("a bundle that is not loaded, one that runs itself, and a bundle after a reload")
    void bundles() throws Exception {
        assertEquals(list("problem 0 unknownBundle nope", "problem 1 unknownBundle nope", "possible 3 unknownBundle nope"),
                found("devtool run nope", "devtool bundle show nope", "devtool reload", "devtool run nope"));
        load("{" + bundle("a", "devtool run b") + "," + bundle("b", "devtool bundle run a") + "}");
        List<String> said = said(check("a"));
        assertEquals(1, said.size(), said.toString());
        assertTrue(said.get(0).startsWith("problem b:0 nestingRefused"), said.get(0));
    }

    @Test
    @DisplayName("a placeholder of a fixture is a problem until it is claimed, and uncertain after a release or a tolerated claim")
    void fixtures() throws Exception {
        String use = "kill ${fixture.pig.uuid}";
        assertEquals(list("problem 1 fixtureNotClaimed pig", "notChecked 1 notToolkit", "notChecked 3 notToolkit",
                "possible 5 fixtureNotClaimed pig", "notChecked 5 notToolkit"),
                found("devtool session start s", use, "devtool fixture claim pig @e[type=pig]", use,
                        "devtool fixture release pig", use));
        assertEquals(list("possible 2 fixtureNotClaimed pig", "notChecked 2 notToolkit"),
                found("devtool session start s",
                        "{\"command\": \"devtool fixture claim pig @e[type=pig]\", \"toleratedFailures\": [\"x.y\"]}", use));
        assertEquals(list("problem 0 noSession fixture.pig.uuid", "notChecked 0 notToolkit"), found(use));
        session = true;
        fixtures.add("pig");
        assertEquals(list("notChecked 0 notToolkit"), found(use));
    }

    @Test
    @DisplayName("an operator that is not bound is only possible: an inbox run binds the player who opened it")
    void operator() throws Exception {
        session = true;
        String use = "devtool mark ${operator.name}";
        assertEquals(list("possible 0 operatorNotBound operator.name", "possible 3 operatorNotBound operator.name"),
                found(use, use, "devtool session start s", use, use), "said once for a session");
        operator = true;
        assertEquals(list(), found("devtool mark ${operator.name}"));
    }

    @Test
    @DisplayName("wrong words are a problem with the command's own answer; a step that may fail makes them possible")
    void words() throws Exception {
        load("{" + bundle("a", "devtool heldslot Alex 9", "devtool notasubcommand", "devtool client press nothing", "devtool mark ok")
                + "}");
        BundleCheck check = check("a");
        assertEquals(list("problem 0 wrongWords", "problem 1 wrongWords", "problem 2 wrongWords"), said(check));
        assertTrue(check.getFindings().get(1).detail.contains("Unknown subcommand: notasubcommand"));
        assertEquals(list("possible 0 wrongWords"),
                found("{\"command\": \"devtool heldslot Alex 9\", \"expectFailure\": {\"key\": \"commands.generic.num.tooBig\"}}"));
    }

    @Test
    @DisplayName("commands that are not read are listed, not passed over; words from where the player stands are not judged")
    void notRead() throws Exception {
        assertEquals(list("notChecked 0 notToolkit", "notChecked 1 wordsNotRead", "notChecked 3 wordsNotRead"),
                found("say hi", "devtool inspect player", "devtool hold Alex ~ ~1 ~ ticks=5", "devtool hold Alex ~ ~1 ~ ticks=0"));
    }

    @Test
    @DisplayName("what a command of the game runs is not known, so nothing after it is certain")
    void unknownEffect() throws Exception {
        assertEquals(list("notChecked 0 notToolkit", "possible 1 noSession"),
                found("execute @p ~ ~ ~ devtool session start s", "devtool ride dismount Alex"));
    }

    @Test
    @DisplayName("a step to a named player's client that is too old; the player may come back with another one")
    void clients() throws Exception {
        String step = "devtool client for Alex body 40";
        version = "1.14.0";
        assertEquals(list("problem 0 clientTooOld Alex 1.14.0", "possible 2 clientTooOld Alex 1.14.0"),
                found(step, "devtool await client Alex", step));
        version = "1.15.0";
        assertEquals(list(), found(step));
        version = null;
        assertEquals(list(), found(step));
    }

    @Test
    @DisplayName("500 commands are read, and bundles that multiply stop at the limit with a finding")
    void size() throws Exception {
        String[] many = new String[500];
        Arrays.fill(many, "devtool mark x");
        many[499] = "devtool ride dismount Alex";
        assertEquals(list("problem 499 noSession"), found(many));
        String[] runs = new String[60];
        Arrays.fill(runs, "devtool run b");
        load("{" + bundle("a", runs) + "," + bundle("b", many) + "}");
        BundleCheck check = check("a");
        assertEquals(10000, check.getCommands());
        List<String> said = said(check);
        assertEquals(2, said.size(), said.toString());
        assertTrue(said.get(1).startsWith("notChecked") && said.get(1).endsWith("tooManyCommands 10000"), said.get(1));
    }

    @Test
    @DisplayName("a check changes nothing and writes nothing: no session starts, and no wrong word logs what its run would")
    void changesNothing() throws Exception {
        boolean before = ToolkitState.hasActiveSession();
        ToolkitLog.startCaptureForTesting();
        try {
            found("devtool session start s", "devtool session operator Alex", "devtool reload", "devtool hurt @e 0",
                    "devtool hurt @e x", "devtool hurt @e 1 source=nope", "devtool screenshot a.b", "devtool screenshots a.b 0 Alex",
                    "devtool fixture claim a! @e", "devtool await record NOPE", "devtool await chunks 0 0 90000 90000",
                    "devtool client press nothing", "devtool client for Alex body x", "devtool dimension nope",
                    "devtool ride nope", "devtool hold Alex x x x x", "devtool heldslot Alex 9", "devtool session nope",
                    "devtool inbox nope", "devtool inbox open", "devtool run", "devtool bundle nope", "devtool nope");
            assertEquals(Collections.<String>emptyList(), ToolkitLog.capturedForTesting());
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
        assertEquals(before, ToolkitState.hasActiveSession());
    }

    @Test
    @DisplayName("a percent sign in a wrong word does not end the check")
    void percent() throws Exception {
        load("{" + bundle("a", "devtool hurt @e 50%", "devtool session %d", "devtool ride dismount Alex") + "}");
        BundleCheck check = check("a");
        assertEquals(list("problem 0 wrongWords", "problem 1 wrongWords", "problem 2 noSession"), said(check));
        assertTrue(check.getFindings().get(0).detail.contains("50%"), check.getFindings().get(0).detail);
    }

    @Test
    @DisplayName("a name made with a placeholder is not known, so it is never a problem; words wrong for every value are")
    void placeholderInName() throws Exception {
        session = true;
        operator = true;
        assertEquals(list("possible 0 unknownBundle", "possible 1 noSession"),
                found("devtool run setup_${operator.name}", "devtool ride dismount Alex"), "that bundle may do anything");
        assertEquals(list("possible 2 fixtureNotClaimed Alex_pig"),
                found("devtool session start s", "devtool fixture claim ${fixture.x.uuid}_pig @e", "devtool mark ${fixture.Alex_pig.uuid}")
                        .subList(1, 2));
        String label = "devtool screenshot a23456789012345678901234567890123_${operator.name}";
        assertEquals(list("possible 0 wrongWords"), found(label));
        assertEquals(list("problem 0 wrongWords"), found("devtool heldslot ${operator.name} 9"));
        assertEquals(list(), found("devtool heldslot ${operator.name} 8"));
    }

    @Test
    @DisplayName("after a command that may run others, a bundle can be loaded and a player can have another client")
    void unknownEffectOnBundlesAndClients() throws Exception {
        version = "1.14.0";
        for (String first : new String[] {"execute @p ~ ~ ~ devtool reload", "devtool run setup_${operator.name}"}) {
            List<String> said = found(first, "devtool run fresh", "devtool client for Alex body 40");
            assertTrue(said.contains("possible 1 unknownBundle fresh"), said.toString());
            assertTrue(said.contains("possible 2 clientTooOld Alex 1.14.0"), said.toString());
        }
    }

    @Test
    @DisplayName("after a reload, a bundle that is not loaded yet may start a session; one that runs itself still fails")
    void newBundleAfterReload() throws Exception {
        assertEquals(list("possible 1 unknownBundle fresh", "possible 2 noSession"),
                found("devtool reload", "devtool run fresh", "devtool fixture claim pig @e[type=pig]"));
        load("{" + bundle("a", "devtool reload", "devtool run a") + "}");
        List<String> said = said(check("a"));
        assertTrue(said.get(0).startsWith("problem 1 nestingRefused"), said.toString());
        assertEquals(list("problem 0 unknownBundle nope", "problem 1 noSession"),
                found("devtool run nope", "devtool fixture claim pig @e[type=pig]"), "nothing was loaded again");
    }

    @Test
    @DisplayName("a label that may be too long does not hide a named client that is too old; a detail names the placeholder")
    void placeholderKeepsOtherFindings() throws Exception {
        session = true;
        operator = true;
        version = "1.9.0";
        assertEquals(list("possible 0 wrongWords", "problem 0 clientTooOld Alex 1.9.0"),
                found("devtool screenshots a2345678901234567890_${operator.name} 0 Alex"));
        load("{" + bundle("a", "devtool hurt @e ${operator.name}") + "}");
        String detail = check("a").getFindings().get(0).detail;
        assertTrue(detail.contains("${operator.name}"), detail);
    }

    @Test
    @DisplayName("a nested run that may fail can stop anywhere, so what one of its steps did may still hold after it")
    void nestedMayStop() throws Exception {
        String child = bundle("b", "devtool session start s", "devtool heldslot Alex 1", "devtool session stop");
        load("{" + bundle("a", "{\"command\": \"devtool run b\", \"expectFailure\": {\"key\": \"x.y\"}}", "devtool fixture list")
                + "," + child + "}");
        assertEquals(list("possible 1 noSession"), said(check("a")));
        load("{\"a\": {\"stopOnFailure\": false, \"commands\": [\"devtool run c\", \"devtool fixture list\"]},"
                + bundle("c", "devtool run b") + "," + child + "}");
        assertEquals(list("possible 1 noSession"), said(check("a")), "the caller goes on after a failure");
        load("{\"a\": {\"stopOnFailure\": false, \"commands\": [\"devtool run d\", \"devtool fixture list\"]},"
                + bundle("d", "devtool session start s") + "}");
        assertEquals(list(), said(check("a")), "missing only when an earlier command failed, which that one says");
        load("{" + bundle("a", "devtool run b", "devtool fixture list") + "," + child + "}");
        assertEquals(list("problem 1 noSession"), said(check("a")), "reached only when every step passed");
    }

    @Test
    @DisplayName("inside or after a run that is expected to fail, what an earlier failure left out may be missing")
    void insideExpectedFailure() throws Exception {
        String runB = "{\"command\": \"devtool run b\", \"expectFailure\": {\"key\": \"x.y\"}}";
        session = true;
        load("{" + bundle("a", runB, "devtool fixture list") + ","
                + bundle("b", "devtool session stop", "devtool heldslot Alex 1", "devtool session start s") + "}");
        assertEquals(list("possible 1 noSession"), said(check("a")), "active before and at the end, not in the middle");
        session = false;
        load("{" + bundle("a", runB) + ",\"b\": {\"stopOnFailure\": false, \"commands\": [\"devtool run c\", \"devtool fixture list\"]},"
                + bundle("c", "devtool heldslot Alex 1", "devtool session start s") + "}");
        assertEquals(list("possible b:1 noSession"), said(check("a")));
    }

    @Test
    @DisplayName("a player whose name is only partly in the line is not looked up")
    void halfName() throws Exception {
        session = true;
        operator = true;
        version = "1.9.0";
        halfNamed = "Al1";
        assertEquals(list("possible 0 wrongWords"),
                found("devtool screenshots a2345678901234567890_${operator.name} 0 Al${operator.name}"));
    }

    @Test
    @DisplayName("clear and list can find a tagged entity again, so its handle may be known after them; list keeps a known one")
    void foundAgain() throws Exception {
        String use = "devtool mark ${fixture.pig.uuid}";
        for (String look : new String[] {"devtool fixture clear all", "devtool fixture list"}) {
            assertEquals(list("possible 2 fixtureNotClaimed pig"), found("devtool session start s", look, use), look);
            assertEquals(list(), found("devtool session start s", "devtool fixture claim pig @e", look, use), look);
        }
        assertEquals(list("possible 1 fixtureNotClaimed pig", "possible 2 fixtureNotClaimed pig", "problem 3 fixtureNotClaimed cow"),
                found("devtool session start s", "devtool fixture clear pig", use, "devtool mark ${fixture.cow.uuid}"));
        assertEquals(list("possible 3 fixtureNotClaimed pig"),
                found("devtool session start s", "devtool fixture claim pig @e", "devtool fixture release all", use));
    }

    @Test
    @DisplayName("each thing missing at one command is its own finding")
    void severalAtOne() throws Exception {
        assertEquals(list("problem 1 fixtureNotClaimed a", "problem 1 fixtureNotClaimed b"),
                found("devtool session start s", "devtool mark ${fixture.a.uuid} ${fixture.b.uuid} ${fixture.a.uuid}"));
        version = "1.9.0";
        steveVersion = "1.8.0";
        assertEquals(list("problem 0 clientTooOld Alex 1.9.0", "problem 0 clientTooOld Steve 1.8.0"),
                found("devtool screenshots g 0 Alex Steve"));
        version = "1.0.0";
        assertEquals(list("problem 0 clientTooOld Alex 1.0.0"), found("devtool screenshot g 0 Alex hide=hud"));
    }

    @Test
    @DisplayName("every command that needs a session says so, and opening the inbox from a bundle is wrong")
    void needsOfEachCommand() throws Exception {
        for (String line : new String[] {"devtool session operator Alex", "devtool fixture list", "devtool ride dismount Alex",
                "devtool dimension move Alex 0"}) {
            assertTrue(found(line).contains("problem 0 noSession"), line + " " + found(line));
        }
        assertEquals(list("problem 0 wrongWords"), found("devtool inbox open"));
        assertEquals(list(), found("devtool inbox status"));
    }

    /** The problems of every bundle in a folder, as "bundle index reason", each once and sorted. */
    private Set<String> problemsIn(File folder) {
        BundleRegistry loaded = new BundleRegistry();
        java.util.Collection<BundleDefinition> all = loaded.loadFrom(folder).getLoaded().values();
        assertFalse(all.isEmpty(), folder.getPath());
        Set<String> problems = new java.util.TreeSet<String>();
        for (BundleDefinition bundle : all) {
            for (BundleCheck.Finding f : BundleCheck.of(bundle, loaded::get, new DevToolCommand().lineReader, start).getFindings()) {
                if (f.kind == BundleCheck.Kind.PROBLEM) {
                    problems.add(f.bundle + " " + f.index + " " + f.reason);
                }
            }
        }
        return problems;
    }

    @Test
    @DisplayName("the shipped examples give no problem, without a session too")
    void examples() {
        File examples = new File(dir, "examples");
        assertTrue(examples.mkdir());
        ExampleFiles.seed(examples);
        assertEquals(Collections.<String>emptySet(), problemsIn(examples));
    }

    @Test
    @DisplayName("of the toolkit's own test bundles, run in a session, only steps written to fail or needing an earlier bundle are problems")
    void ownBundles() {
        session = true;
        operator = true;
        assertEquals(new java.util.TreeSet<String>(OWN), problemsIn(new File("verification/bundles")));
    }

    /** Steps written to fail, and (v26, v48) steps that need a fixture an earlier bundle of their suite claimed. */
    private static final List<String> OWN = list(
            "v18_await_oversized 1 wrongWords",
            "v19_unbound_control 2 noSession",
            "v26_lookup_from_nether 1 fixtureNotClaimed",
            "v26_lookup_from_nether 2 fixtureNotClaimed",
            "v28_suggestion_control 0 wrongWords",
            "v29_bundle_opens_inbox 1 wrongWords",
            "v36_bad_label 0 wrongWords",
            "v38_dotted_handle 3 wrongWords",
            "v47_hint_fixture 1 noSession",
            "v47_hint_nohandle 2 fixtureNotClaimed",
            "v47_hint_nosession 1 noSession",
            "v48_target_dead 0 fixtureNotClaimed",
            "v48_target_dead 1 fixtureNotClaimed",
            "v48_target_wrong 1 fixtureNotClaimed",
            "v48_target_zombie 0 fixtureNotClaimed",
            "v4_cycle_a 1 nestingRefused",
            "v4_cycle_b 1 nestingRefused",
            "v4_failing_child 1 wrongWords",
            "v4_self_cycle 1 nestingRefused",
            "v5_depth_10 1 nestingRefused",
            "v7_false_success 1 wrongWords",
            "v7_false_success 2 wrongWords",
            "v7_mixed 1 wrongWords",
            "v7_mixed 3 unknownBundle",
            "v7_must_fail_devtool 1 wrongWords",
            "v7_must_fail_devtool 4 wrongWords",
            "v7_must_fail_devtool 8 unknownBundle",
            "v7_must_fail_devtool 9 unknownBundle");
}
