package com.mahghuuuls.agenttesttoolkit;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code AGENTS.md} is the agent's only manual, so everything an agent can meet in a log must be
 * named there: every record type, every toolkit failure key, and every reason a record or a
 * result file can carry. Checked over the source, so a new record, key or reason without
 * documentation fails the build.
 */
class DocumentationCoverageTest {

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), Charset.forName("UTF-8"));
    }

    private static void collect(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                collect(child, out);
            } else if (child.getName().endsWith(".java")) {
                out.add(child);
            }
        }
    }

    @Test
    @DisplayName("the record-type counts written in AGENTS.md, docs/logging.md and README.md match the vocabulary, and docs/logging.md names every type")
    void recordTypeCountsAndHumanDocs() throws IOException {
        int count = EventType.values().length;
        String agents = read(new File("AGENTS.md"));
        String logging = read(new File("docs/logging.md"));
        String readme = read(new File("README.md"));
        assertTrue(agents.contains("There are " + count + " record types"), "AGENTS.md count");
        assertTrue(logging.contains(count + " in total."), "docs/logging.md count");
        assertTrue(readme.contains("all " + count + " record types"), "README.md count");
        List<String> missing = new ArrayList<String>();
        for (EventType type : EventType.values()) {
            if (!logging.contains("`" + type.name() + "`")) {
                missing.add(type.name());
            }
        }
        assertEquals(new ArrayList<String>(), missing, "docs/logging.md");
    }

    @Test
    @DisplayName("every record type is named in AGENTS.md")
    void everyRecordTypeDocumented() throws IOException {
        String agents = read(new File("AGENTS.md"));
        List<String> missing = new ArrayList<String>();
        for (EventType type : EventType.values()) {
            if (!agents.contains("`" + type.name() + "`")) {
                missing.add(type.name());
            }
        }
        assertEquals(new ArrayList<String>(), missing);
    }

    @Test
    @DisplayName("every devtool. failure key in the source is named in AGENTS.md")
    void everyFailureKeyDocumented() throws IOException {
        List<File> files = new ArrayList<File>();
        collect(new File("src/main/java"), files);
        assertTrue(files.size() > 50, "the scan found the sources");
        Pattern key = Pattern.compile("\"(devtool\\.[a-z]+\\.[A-Za-z]+)\"");
        TreeSet<String> keys = new TreeSet<String>();
        for (File file : files) {
            Matcher m = key.matcher(read(file));
            while (m.find()) {
                keys.add(m.group(1));
            }
        }
        assertTrue(keys.size() >= 10, "the scan found the keys: " + keys);
        for (String known : new String[] {"devtool.client.actionFailed", "devtool.client.releasedEarly",
                "devtool.client.wrongTarget", "devtool.client.targetDead", "devtool.client.ambiguousTarget",
                "devtool.client.waitOutsideBundle", "devtool.client.expectNeedsNewClient", "devtool.screenshot.failed", "devtool.screenshot.noReport",
                "devtool.client.noTarget", "devtool.baubles.unsupported"}) {
            assertTrue(keys.contains(known), "the scan found " + known);
        }
        String agents = read(new File("AGENTS.md"));
        List<String> missing = new ArrayList<String>();
        for (String k : keys) {
            if (!agents.contains(k)) {
                missing.add(k);
            }
        }
        assertEquals(new ArrayList<String>(), missing);
    }

    /**
     * The shapes the source writes a reason in. A reason is a plain word, not a key, so it is
     * found by where it is written: a {@code REASON_} constant, the value of a field named
     * {@code reason}, {@code reason=} text, the reason argument of the methods that write
     * refusals, failures and closings for the inbox, the client request channel and client
     * actions, and the words returned by a method whose name says it gives a refusal. A
     * {@code detail}, such as which create option was wrong, is not a reason and is not scanned.
     * A reason written in another shape is not found, so a new one goes in one of these.
     */
    private static final Pattern[] REASON_SHAPES = {
            Pattern.compile("REASON_[A-Z_]+\\s*=\\s*\"([A-Za-z]+)\""),
            Pattern.compile("\"reason\"\\s*,\\s*\"([A-Za-z]+)\""),
            Pattern.compile("reason=([A-Za-z]{2,})"),
            Pattern.compile("recordRefusal\\((?:[^,;]+,){2,3}\\s*\"([A-Za-z]+)\""),
            Pattern.compile("InboxResult\\.(?:refused|failed)\\([^,;]+,\\s*\"([A-Za-z]+)\""),
            Pattern.compile("(?<![A-Za-z])close\\(\\s*\"([A-Za-z]+)\""),
            Pattern.compile("(?:record|write)\\([^,;]+,\\s*\"(?:refused|failed)\"\\s*,(?:\\s*[^,;]+,){1,2}\\s*\"([A-Za-z]+)\""),
            Pattern.compile("refuse\\(\\s*files\\s*,\\s*request\\s*,\\s*\"([A-Za-z]+)\""),
    };

    /** A method that returns the reason for a refusal, such as {@code respawnRefusal} or {@code refusalFor}. */
    private static final Pattern REFUSAL_METHOD =
            Pattern.compile("String\\s+[A-Za-z]*[Rr]efusal[A-Za-z]*\\s*\\([^)]*\\)\\s*\\{");
    private static final Pattern RETURNED_WORD = Pattern.compile("return\\s+\"([A-Za-z]+)\"\\s*;");

    /** A step's outcome and reason, where the reason may be a choice between two words. */
    private static final Pattern FINISH_REASON =
            Pattern.compile("finish\\([^,;]+,\\s*\"(?:failed|refused)\"\\s*,\\s*([^,;]+)");
    private static final Pattern WORD = Pattern.compile("\"([A-Za-z]+)\"");

    static TreeSet<String> reasonsIn(String source) {
        TreeSet<String> reasons = new TreeSet<String>();
        for (Pattern shape : REASON_SHAPES) {
            Matcher m = shape.matcher(source);
            while (m.find()) {
                reasons.add(m.group(1));
            }
        }
        Matcher finish = FINISH_REASON.matcher(source);
        while (finish.find()) {
            Matcher word = WORD.matcher(finish.group(1));
            while (word.find()) {
                reasons.add(word.group(1));
            }
        }
        Matcher method = REFUSAL_METHOD.matcher(source);
        while (method.find()) {
            Matcher word = RETURNED_WORD.matcher(body(source, method.end()));
            while (word.find()) {
                reasons.add(word.group(1));
            }
        }
        return reasons;
    }

    /** The method body that starts after an opening brace at {@code start}, up to its closing brace. */
    private static String body(String source, int start) {
        int depth = 1;
        int i = start;
        while (depth > 0 && i < source.length()) {
            char c = source.charAt(i++);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            }
        }
        return source.substring(start, i);
    }

    /** Named as a word in backticks, or as a whole word after {@code reason=} in an example. */
    static List<String> undocumented(TreeSet<String> reasons, String agents) {
        List<String> missing = new ArrayList<String>();
        for (String reason : reasons) {
            boolean example = Pattern.compile("reason=" + Pattern.quote(reason) + "(?![A-Za-z])")
                    .matcher(agents).find();
            if (!agents.contains("`" + reason + "`") && !example) {
                missing.add(reason);
            }
        }
        return missing;
    }

    @Test
    @DisplayName("every reason in the source is named in AGENTS.md")
    void everyReasonDocumented() throws IOException {
        List<File> files = new ArrayList<File>();
        collect(new File("src/main/java"), files);
        TreeSet<String> reasons = new TreeSet<String>();
        for (File file : files) {
            reasons.addAll(reasonsIn(read(file)));
        }
        for (String known : new String[] {"localJoinNotHost", "placedBeforeStart", "notLocal",
                "localJoinNotOperator", "stillAlive", "connectFailed", "openForAnother", "tokenMismatch",
                "rejoinTimeout", "returnedOtherRoute", "wrongBundle", "changedHash", "notDeadYet",
                "noDeathScreen", "ambiguousTarget", "senderLost", "playerGone", "loadFailed"}) {
            assertTrue(reasons.contains(known), "the scan found " + known + ": " + reasons);
        }
        assertEquals(new ArrayList<String>(), undocumented(reasons, read(new File("AGENTS.md"))));
    }

    @Test
    @DisplayName("a reason missing from the manual is reported by name")
    void missingReasonIsReported() {
        TreeSet<String> reasons = reasonsIn("refuse(files, request, \"notLocal\", null);\n"
                + "record.add(\"reason\", \"stillAlive\");");
        assertEquals(java.util.Arrays.asList("notLocal"), undocumented(reasons, "a `stillAlive` reason"));
        TreeSet<String> one = new TreeSet<String>(java.util.Arrays.asList("localJoin"));
        assertEquals(java.util.Arrays.asList("localJoin"), undocumented(one, "`reason=localJoinNotOperator`"),
                "a longer reason does not document a shorter one");
        assertEquals(new ArrayList<String>(), undocumented(one, "`INBOX action=opened reason=localJoin`"));
    }

    @Test
    @DisplayName("NBT paths, the following radius filter, the connect failure's text and the client identity fields are documented")
    void valuesFollowAndIdentityDocumented() throws IOException {
        String agents = read(new File("AGENTS.md"));
        String commands = read(new File("docs/commands.md"));
        String logging = read(new File("docs/logging.md"));
        for (String needed : new String[] {"path=<path>", "`NBT_VALUE`", "ForgeCaps.\"jawms:player_mana\".currentMana",
                "`missingAt`", "assert nbt held <path> <value>", "`comparedAs`", "radius <n> follow",
                "radius=<n> follow player=<name>", "LOGGING filter=paused reason=playerGone", "`disconnectTitle`",
                "`disconnectMessage`", "`waitedMs`", "`playerUuid`", "`connection`"}) {
            assertTrue(agents.contains(needed), "AGENTS.md names " + needed);
        }
        for (String needed : new String[] {"path=<path>", "ForgeCaps.\"jawms:player_mana\".currentMana",
                "assert nbt held Damage 5", "radius <n> follow", "The centre stays there when you move",
                "`disconnectMessage`", "`waitedMs`", "`playerUuid`"}) {
            assertTrue(commands.contains(needed), "docs/commands.md names " + needed);
        }
        for (String needed : new String[] {"`NBT_VALUE`", "`LOGGING`", "reason=playerGone", "radius 16 follow",
                "`disconnectMessage`", "`playerUuid`"}) {
            assertTrue(logging.contains(needed), "docs/logging.md names " + needed);
        }
    }

    @Test
    @DisplayName("the 1.10.0 manual: the built-in tolerance list and its change, example J rebinding the operator, the default use route, the two-client example, and the changelog's tolerance change")
    void cycleManualDocumented() throws IOException {
        String agents = read(new File("AGENTS.md"));
        String commands = read(new File("docs/commands.md"));
        String changelog = read(new File("CHANGELOG.md"));
        assertTrue(agents.contains("`kill`; `clear`; `effect <target> clear`; `scoreboard players reset`; `scoreboard players tag <target> remove`")
                && agents.contains("Changed in 1.10.0"), "AGENTS.md lists the built-in tolerance and names the change");
        int exampleJ = agents.indexOf("### J. A reconnect in the middle of a test");
        int exampleK = agents.indexOf("### K. ");
        assertTrue(exampleJ > 0 && exampleK > exampleJ, "example J is found");
        String j = agents.substring(exampleJ, exampleK);
        assertTrue(j.contains("\"devtool session operator @s\",") && j.indexOf("devtool session operator @s")
                < j.indexOf("${operator.name}"), "example J binds the operator before using it");
        assertTrue(j.contains("reason=disconnect"), "example J says why");
        assertTrue(j.indexOf("\"devtool session start ") >= 0
                && j.indexOf("\"devtool session start ") < j.indexOf("\"devtool session operator @s\","),
                "example J starts the session the operator binding needs");
        assertTrue(j.contains("in single player only with `client reconnect 3 logout`")
                && j.contains("does not log the player out, so the binding stays"),
                "example J says a single-player reconnect without logout keeps the binding");
        assertFalse(j.contains("in single player too"), "example J does not claim every reconnect unbinds");
        for (String doc : new String[] {agents, commands}) {
            assertTrue(doc.contains("calls the interaction directly") && doc.contains("RLCombat's off-hand attack"),
                    "the default use route and RLCombat's route=queue");
        }
        int two = agents.indexOf("### N. Two clients, and one of them rejoins");
        assertTrue(two > 0, "the two-client example");
        String n = agents.substring(two, agents.indexOf("## Limits", two));
        for (String needed : new String[] {"`playerUuid`", "`connection`", "target=Player2", "requestTick", "acts on its sender",
                "What would fool you"}) {
            assertTrue(n.contains(needed), "the two-client example names " + needed);
        }
        String examples = workedExamples(agents);
        for (String needed : new String[] {"wait=done", "client await", "expect="}) {
            assertTrue(examples.contains(needed), "the worked examples show " + needed);
        }
        int unreleased = changelog.indexOf("## 1.10.0");
        int previous = changelog.indexOf("## 1.9.0");
        assertTrue(unreleased > 0 && previous > unreleased, "the changelog's 1.10.0 section comes first");
        String section = changelog.substring(unreleased, previous);
        int changed = section.indexOf("### Changed");
        assertTrue(changed > 0 && section.substring(changed).contains("`scoreboard players tag <target> remove`")
                && section.substring(changed).contains("`testfor`"), "the tolerance change is listed under Changed");
    }

    @Test
    @DisplayName("the 1.11.0 manual: each of worked examples O to S keeps its own steps, the turn comes after the tp, and the changelog's Changed items are listed")
    void screensAndClientsManualDocumented() throws IOException {
        String examples = workedExamples(read(new File("AGENTS.md")));
        // Each example's own command lines, so deleting or rewriting a step of it fails here.
        String[][] steps = {
            {"### O. ", "### P. ",
                "\"devtool client face block 0 4 2 wait=server\"",
                "\"devtool client hover 168 77 item=minecraft:stone screenshot=hover_chest screenshotHide=toasts wait=done\"",
                "\"devtool client hover 343 36 item=minecraft:stone screenshot=hover_hei screenshotHide=toasts wait=done\"",
                "\"devtool client pointer park wait=done\"", "\"devtool client pointer release wait=done\"",
                "tooltip=drawn item=minecraft:stone line1=Stone"},
            {"### P. ", "### Q. ",
                "-1.req   config yourmod", "-2.req   screen", "-4.req   click at 282 56", "-5.req   type key=end",
                "-6.req   type key=backspace times=5", "-7.req   type 9", "-9.req   click button label=Done",
                "`fieldText=9`", "`modid=yourmod`", "`parent=net.minecraft.client.gui.GuiMainMenu`"},
            {"### Q. ", "### R. ",
                "\"tp @s 0.5 4 0.5 0 0\"", "\"devtool client look 0 90 wait=server\"",
                "\"devtool client select 0 wait=server\"", "\"devtool client use wait=done\"",
                "heldForTeleport=<ticks>", "The order to use"},
            {"### R. ", "### S. ",
                "\"devtool await record SCREENSHOT action=saved label=shot1\"",
                "\"devtool await log client \\\"Saved screenshot\\\"\"",
                "\"devtool await log server \\\"charge=100\\\" 200\"",
                "the logger's name"},
            {"### S. ", null,
                "\"devtool await client Player2 600\"",
                "\"devtool client for Player2 face block 0 4 3 wait=server\"",
                "\"devtool client for Player2 use wait=done\"",
                "\"devtool client for Player2 click button label=Apply\"",
                "\"devtool await log server \\\"apply player=Player2 result=applied_ok\\\"\"",
                "\"devtool client click button label=Apply\"",
                "\"devtool await log client \\\"answer=stale\\\"\"",
                "forwardedBy=Developer", "player=Player2", "own folder", "A passing run", "An inconclusive run",
                "releases the other client's step", "not the toolkit's `CLIENT_ACTION` report"},
        };
        for (String[] example : steps) {
            int from = examples.indexOf(example[0]);
            int to = example[1] == null ? examples.length() : examples.indexOf(example[1]);
            assertTrue(from > 0 && to > from, "worked example " + example[0] + "is found");
            String body = examples.substring(from, to);
            for (int i = 2; i < example.length; i++) {
                assertTrue(body.contains(example[i]), "worked example " + example[0] + "has " + example[i]);
            }
        }
        String turn = examples.substring(examples.indexOf("### Q. "), examples.indexOf("### R. "));
        assertTrue(turn.indexOf("\"tp @s ") < turn.indexOf("\"devtool client look "),
                "the teleport example puts the turn after the tp");
        String changelog = read(new File("CHANGELOG.md"));
        int current = changelog.indexOf("## 1.11.0");
        int previous = changelog.indexOf("## 1.10.0");
        assertTrue(current > 0 && previous > current, "the changelog's 1.11.0 section comes first");
        String section = changelog.substring(current, previous);
        int changed = section.indexOf("### Changed");
        int compatibility = section.indexOf("### Compatibility");
        assertTrue(changed > 0 && compatibility > changed, "the 1.11.0 section has Changed, then Compatibility");
        String items = section.substring(changed, compatibility);
        for (String needed : new String[] {"`route=direct`", "`route=screen`", "\"operatorMayDie\": true", "`heldForTeleport`",
                "`quit` works in a world", "`devtool.client.busy`", "late inbox failure line", "`targetLost`",
                "A queued click lands a tick or two later"}) {
            assertTrue(items.contains(needed), "the 1.11.0 Changed items name " + needed);
        }
        assertTrue(section.substring(compatibility).contains("A 1.11.0 client on a 1.10.0 server"),
                "the 1.11.0 Compatibility names an older server");
    }

    @Test
    @DisplayName("every devtool. failure key in the source is named in docs/bundles.md, the human key table")
    void everyFailureKeyInHumanDocs() throws IOException {
        List<File> files = new ArrayList<File>();
        collect(new File("src/main/java"), files);
        Pattern key = Pattern.compile("\"(devtool\\.[a-z]+\\.[A-Za-z]+)\"");
        TreeSet<String> keys = new TreeSet<String>();
        for (File file : files) {
            Matcher m = key.matcher(read(file));
            while (m.find()) {
                keys.add(m.group(1));
            }
        }
        assertTrue(keys.contains("devtool.client.noPlayer") && keys.contains("devtool.bundle.operatorDied"),
                "the scan found the 1.11.0 keys: " + keys);
        String bundles = read(new File("docs/bundles.md"));
        List<String> missing = new ArrayList<String>();
        for (String k : keys) {
            if (!bundles.contains("`" + k + "`")) {
                missing.add(k);
            }
        }
        assertEquals(new ArrayList<String>(), missing);
    }

    /** The worked examples' bodies: from their heading to the next top-level section. */
    private static String workedExamples(String text) {
        // A checkout may turn the line ends into CRLF; the headings are matched on LF.
        String agents = text.replace("\r\n", "\n");
        int start = agents.indexOf("\n## Worked examples\n");
        assertTrue(start >= 0, "the worked examples section is found");
        int end = agents.indexOf("\n## ", start + 1);
        return agents.substring(start, end < 0 ? agents.length() : end);
    }

    private static final String[] COUNT_WORDS = {"zero", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
            "eighteen", "nineteen", "twenty", "twenty-one"};

    @Test
    @DisplayName("the 1.15.0 recipes: the mouse setting, a picture of two players, a bundle check and two worlds in one launch")
    void backlogRecipesDocumented() throws IOException {
        String examples = workedExamples(read(new File("AGENTS.md")));
        String recipes = examples.substring(examples.indexOf("### U. "));
        for (String needed : new String[] {"B:leaveMouseAlone=true", "MOUSE_POLICY side=CLIENT action=installed",
                "\"devtool screenshots duel 10 Alex@180,0,4 Bobby hide=hud\"", "SCREENSHOT_GROUP label=duel",
                "check my_long_test", "reason=noSession", "3.req    leave", "step=leave leftWorld=true saved=true"}) {
            assertTrue(recipes.contains(needed), "example U shows " + needed);
        }
    }

    @Test
    @DisplayName("README.md counts the worked examples AGENTS.md has")
    void workedExampleCount() throws IOException {
        Matcher heading = Pattern.compile("(?m)^### [A-Z]\\. ").matcher(workedExamples(read(new File("AGENTS.md"))));
        int count = 0;
        while (heading.find()) {
            count++;
        }
        assertTrue(count >= 14 && count < COUNT_WORDS.length, "worked examples found: " + count);
        String readme = read(new File("README.md"));
        assertTrue(readme.contains(COUNT_WORDS[count] + " worked examples"),
                "README.md says " + COUNT_WORDS[count] + " worked examples");
    }

    @Test
    @DisplayName("the chat history option, its key binding and its record are documented, and the key has its names")
    void chatHistoryDocumented() throws IOException {
        String agents = read(new File("AGENTS.md"));
        String commands = read(new File("docs/commands.md"));
        String logging = read(new File("docs/logging.md"));
        for (String needed : new String[] {"`client.hideChatHistory`", "Toggle chat history",
                "`CLIENT_OPTION option=hideChatHistory"}) {
            assertTrue(agents.contains(needed), "AGENTS.md names " + needed);
        }
        assertTrue(commands.contains("`hideChatHistory`") && commands.contains("Toggle chat history"),
                "docs/commands.md describes the option and its key");
        assertTrue(logging.contains("`CLIENT_OPTION`") && logging.contains("by=key"), "docs/logging.md");
        String lang = read(new File("src/main/resources/assets/agenttesttoolkit/lang/en_us.lang"));
        // Without these the Controls screen shows the raw names of the binding and its category.
        assertTrue(lang.contains("\nkey.agenttesttoolkit.toggleChatHistory=Toggle chat history"), "the binding's name");
        assertTrue(lang.contains("\nkey.categories.agenttesttoolkit=Agent Test Toolkit"), "the category's name");
        assertTrue(agents.contains("Quiet mode keeps out of the chat"), "AGENTS.md says what quiet mode covers");
    }

    /** The text from {@code from} up to the next {@code to} after it, or to the end; fails when {@code from} is missing. */
    private static String section(String text, String from, String to) {
        String lf = text.replace("\r\n", "\n");
        int start = lf.indexOf(from);
        assertTrue(start >= 0, "found: " + from);
        int end = to == null ? -1 : lf.indexOf(to, start + from.length());
        return lf.substring(start, end < 0 ? lf.length() : end);
    }

    /** The one table row that starts with this cell. */
    private static String row(String text, String firstCell) {
        return section(text, "\n| " + firstCell + " |", "\n");
    }

    @Test
    @DisplayName("the 1.12.0 manual: the hover scope rule in its three places with its example, random ticks, holds and ladders, RCON, the new keys and fields, and the changelog")
    void evidenceScopeManualDocumented() throws IOException {
        String agents = read(new File("AGENTS.md"));
        String commands = read(new File("docs/commands.md"));
        String bundles = read(new File("docs/bundles.md"));
        String logging = read(new File("docs/logging.md"));
        String readme = read(new File("README.md"));

        // The hover scope rule beside the step, in the record table and by the failure keys.
        String hover = section(agents, "`client hover <x> <y>", "`client pointer park`");
        for (String needed : new String[] {"[probe=true]", "`watched=forgeTooltipEvent`", "`tooltip=notObserved` is not \"no tooltip\"",
                "draws its own tooltip box", "judge the picture", "only for an item's tooltip", "`detail=probeNeedsItem`",
                "tooltip=drawn item=minecraft:stone line1=Stone", "can end `tooltip=notObserved` while the picture shows"}) {
            assertTrue(hover.contains(needed), "AGENTS.md's hover step has " + needed);
        }
        for (String table : new String[] {agents, logging}) {
            String hoverRow = row(table, "`HOVER`");
            assertTrue(hoverRow.contains("`watched") && hoverRow.contains("is not \"no tooltip\""), hoverRow);
        }
        String keys = section(agents, "**The toolkit has failure keys of its own**", "That is the whole list");
        String tooltipKeys = section(keys, "`devtool.client.noTooltip`", "`devtool.client.ambiguousTarget`");
        assertTrue(tooltipKeys.contains("Forge's tooltip drawing"), "AGENTS.md states the rule by the tooltip keys");
        for (String key : new String[] {"`devtool.client.noTooltip`", "`devtool.client.wrongItem`"}) {
            assertTrue(row(bundles, key).contains("Forge's tooltip drawing"), "docs/bundles.md states the rule at " + key);
        }
        String commandsHover = section(commands, "- `client hover <x> <y>", "- `client pointer park`");
        assertTrue(commandsHover.contains("`watched=forgeTooltipEvent`") && commandsHover.contains("judge the picture")
                && commandsHover.contains("`detail=probeNeedsItem`"), "docs/commands.md's hover step");

        // The whole list of failure keys says what each 1.12.0 step needs of a client.
        assertTrue(keys.contains("for `camera`, `hud` or a hover with `probe=true`, one older than 1.12.0"), "noClient's 1.12.0 clause");
        assertTrue(row(bundles, "`devtool.client.noClient`").contains("a client older than 1.12.0"), "noClient's row");

        // Random ticks: the 128-block rule and the spectator, in each manual.
        for (String[] doc : new String[][] {{"AGENTS.md", agents}, {"docs/commands.md", commands}, {"docs/bundles.md", bundles}}) {
            assertTrue(doc[1].contains("128 blocks") && doc[1].contains("not a spectator"), doc[0] + " states the random-tick rule");
        }
        assertTrue(agents.contains("A spectator never counts") && bundles.contains("A spectator does not count"),
                "the spectator is said not to count");

        // A hold: block clicks, and sneak on a ladder.
        String holding = section(agents, "### Holding, dimension moves and riding (from 1.12.0)", "\n### ");
        String holdingCommands = section(commands, "## Holding, dimension moves and riding (1.12.0)", "\n## ");
        for (String body : new String[] {holding, holdingCommands}) {
            assertTrue(body.contains("right clicks on blocks") && body.contains("may do nothing"), "block clicks during a hold");
            assertTrue(body.contains("ladder") && body.contains("key.sneak hold 1200"), "sneak on a ladder");
        }

        // The RCON cause next to the server inbox.
        assertTrue(section(agents, "### The server inbox (from 1.12.0)", "\n## ").contains("RConThreadClient.run"),
                "AGENTS.md gives the RCON cause by the server inbox");
        assertTrue(section(commands, "### The server inbox (1.12.0)", "\n## ").contains("RConThreadClient.run"),
                "docs/commands.md gives the RCON cause by the server inbox");

        // The config keys, the HUD heights' fields and the result file's inbox.
        for (String key : new String[] {"`client.hudHeights`", "`inbox.serverInbox`",
                "`inbox.serverInboxSinglePlayer`", "`diagnostics.removeIncludeUnloads`"}) {
            assertTrue(section(agents, "\n## Configuration\n", "\n## ").contains("| " + key + " |"), "the config table has " + key);
        }
        assertTrue(readme.contains("`inbox.serverInbox`") && readme.contains("`client.hudHeights`"), "README's Configuration");
        for (String table : new String[] {agents, logging}) {
            String hud = row(table, "`HUD_HEIGHT`");
            assertTrue(hud.contains("`suppressed") && hud.contains("`cancelled=true`"), hud);
        }
        assertTrue(section(agents, "**Result files.**", "\n- ").contains("`inbox=server`"), "AGENTS.md's result files");
        assertTrue(section(bundles, "\n## Result files\n", "\n## ").contains("`inbox=server`"), "docs/bundles.md's result files");

        // A copied tag's way out, as the refusal's message gives it.
        assertTrue(agents.contains("`scoreboard players tag <uuid> remove <tag>`") && agents.contains("to claim, in order:"), "the copiedTag way out");

        // The changelog: 1.12.0 first, the fixture change under Changed, nothing claimed as seen in a game.
        String changelog = read(new File("CHANGELOG.md"));
        int current = changelog.indexOf("## 1.12.0");
        int previous = changelog.indexOf("## 1.11.0");
        assertTrue(current > 0 && previous > current, "the changelog's 1.12.0 section comes first");
        String release = changelog.substring(current, previous);
        int changed = release.indexOf("### Changed");
        assertTrue(release.indexOf("### Added") > 0 && changed > release.indexOf("### Added"), "Added, then Changed");
        String changes = section(release, "### Changed", "\n### ");
        assertTrue(changes.contains("`reason=copiedTag`") && changes.contains("What an existing bundle may see"),
                "the fixture change is under Changed with what a bundle may see");
        // The wordings earlier notes used for what was seen in a game: "Seen on Cleanroom", "(on Cleanroom)".
        String lower = release.toLowerCase(java.util.Locale.ROOT);
        for (String claim : new String[] {"cleanroom", "seen on", "seen in", "observed on", "observed in", "tested in",
                "tested on", "in-game", "in game", "verified", "in a running game"}) {
            assertFalse(lower.contains(claim), "the 1.12.0 notes claim nothing as seen in a running game: " + claim);
        }
    }
}
