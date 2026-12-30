package com.mahghuuuls.agenttesttoolkit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The package rules the player actions touch, checked over the source, so a forbidden reference
 * fails the build instead of waiting for a reviewer: what the client code may use, what the
 * session code may take from the inbox, and which decisions stay free of the game so their
 * tests need none.
 */
class PackageRulesTest {

    private static final File MAIN = new File("src/main/java/com/mahghuuuls/agenttesttoolkit");

    /** A reference to one of the toolkit's packages: the package, then the class or subpackage. */
    private static final Pattern TOOLKIT_REFERENCE =
            Pattern.compile("com\\.mahghuuuls\\.agenttesttoolkit\\.([a-z]\\w*)\\.(\\w+|\\*)");
    /** A class in the toolkit's root package, such as the mod class. */
    private static final Pattern ROOT_REFERENCE = Pattern.compile("com\\.mahghuuuls\\.agenttesttoolkit\\.([A-Z]\\w*)");
    /** Any Minecraft or Forge type, imported or written out. */
    private static final Pattern GAME_REFERENCE = Pattern.compile("\\bnet\\.minecraft(forge)?\\.");
    /**
     * A string literal. A pure class may compare class names as text, which loads nothing, so a
     * game class's name inside quotes is not a use of the game type.
     */
    private static final Pattern STRING_LITERAL = Pattern.compile("\"(?:[^\"\\\\\n]|\\\\.)*\"");
    /**
     * A class loaded by its name. Text alone loads nothing, but text handed to these calls does,
     * so a pure class may not reach a game type through quotes this way.
     */
    private static final Pattern LOAD_BY_NAME = Pattern.compile("\\bClass\\.forName\\s*\\(|\\bloadClass\\s*\\(");

    private static final Set<String> CLIENT_MAY_USE =
            new HashSet<String>(Arrays.asList("client", "net", "logging", "config", "files"));
    /**
     * From the inbox, the client uses only the request-file protocol, the pure parsers of the
     * newer steps, the pure hide set and options its pictures share with the server, and the
     * accepted forms a refusal names.
     */
    private static final Set<String> CLIENT_MAY_USE_FROM_INBOX = new HashSet<String>(Arrays.asList(
            "InboxFiles", "InputOptions", "ScreenOptions", "HideSet", "PictureOptions", "RequestForms",
            "QuotedName", "HeldRequests"));
    /** From the inbox, the session code uses only the pure name check. */
    private static final Set<String> SESSION_MAY_USE_FROM_INBOX = new HashSet<String>(Arrays.asList("LocalJoin"));

    /** Decisions kept pure; a class listed here that does not exist yet is skipped. */
    private static final String[] PURE = {
            "fixture/FixtureOwnership.java", "inbox/InboxRequest.java", "inbox/LocalJoin.java",
            "inbox/PlayerActionOptions.java", "client/menu/MenuRequest.java", "client/menu/WorldOptions.java",
            "client/menu/SaveFolders.java", "client/menu/LocalAddresses.java", "client/PlayerActionGate.java",
            "client/HoldRelease.java", "client/TooltipLines.java", "client/LeaveStep.java", "inbox/InputOptions.java",
            "inbox/ScreenOptions.java", "inbox/StepExtras.java", "command/sub/ClientStepRoute.java",
            "client/KeyLookup.java", "client/Aim.java", "client/PressTaken.java", "client/RouteState.java",
            "client/screen/ScreenTargets.java", "client/menu/ConfirmScreens.java", "client/menu/ModListChoice.java",
            "client/FrameHide.java", "inbox/HideSet.java", "client/menu/QuestionAnswers.java",
            "client/PanelLayout.java", "wait/PromptPanels.java", "client/PressStages.java", "client/QueueChoice.java",
            "client/TooltipCapture.java", "integration/baubles/BaubleEquipCalls.java",
            "command/BuiltInTolerance.java", "wait/ClientWaitDecision.java", "inbox/ClientWaitOptions.java",
            "client/ChatHistory.java", "inspect/NbtPath.java", "client/PointerPixels.java",
            "client/screen/HoverDecision.java", "client/screen/ClickRoute.java",
            "client/screen/TypeKeys.java", "client/screen/TypeStep.java", "client/menu/WorldQuit.java",
            "client/menu/ChannelAnswer.java", "client/WorldLeave.java", "client/WaitingSteps.java",
            "wait/ServerSeenDecision.java", "client/HudHeightFilter.java", "client/CameraFields.java",
            "wait/RandomTickRule.java", "hold/HoldDrift.java", "wait/RandomTickTally.java",
            "observe/OwnerRule.java", "observe/RemovalReason.java", "observe/SpawnFields.java",
            "observe/TravelMemory.java", "observe/damage/ImpactMemory.java", "inbox/ServerInboxRules.java",
            "inspect/AttributeLimits.java", "client/menu/JoinEnded.java", "wait/ClientReadiness.java",
            "client/ForcedFocusRule.java", "client/mouse/MousePolicy.java", "client/screen/ScreenWait.java", "client/record/LineBudget.java",
            "client/record/FrameTimes.java", "client/record/InputLine.java", "client/record/KeyNaming.java",
            "client/record/EventClock.java", "client/record/TopCounts.java", "client/record/CameraAngles.java",
            "inbox/PictureOptions.java", "client/picture/PictureMeasure.java", "client/picture/Burst.java",
            "client/menu/ConnectAttempts.java", "inbox/RequestForms.java", "work/WorkQueue.java", "land/LandArea.java",
            "land/LandLimit.java", "land/LandHold.java", "land/Lands.java", "blocks/BlockBox.java",
            "blocks/BlockFilter.java", "blocks/CountFilter.java", "wait/LandReach.java", "blocks/StateNames.java", "blocks/Totals.java", "blocks/SnapshotFile.java",
            "blocks/BlockJob.java", "blocks/SnapshotJob.java", "blocks/CompareJob.java", "blocks/CountJob.java",
            "blocks/UpdateJob.java", "phase/PhaseTicks.java", "phase/Phases.java", "logging/Durations.java",
            "client/picture/QuietFrames.java", "client/record/DrawnPlayers.java",
            "tour/TourRun.java", "tour/TourPlace.java", "tour/TourPicture.java",
            "walk/WalkRun.java", "walk/WalkPlace.java", "walk/WalkAnswer.java", "client/walk/WalkKeys.java",
            "client/look/LookKey.java", "client/DistanceKeeper.java",
            "inbox/AllowedCommands.java", "inbox/ReplyLines.java", "inbox/QuotedName.java",
            "inbox/HeldRequests.java"};
    /** The packages of long server work, and what of the toolkit each may use beside itself. */
    private static final java.util.Map<String, List<String>> WORK_MAY_USE = workMayUse();
    /** The one class that asks Forge to keep land loaded, so every ticket has one owner who gives it back. */
    private static final String TICKETS_OWNER = "land/LandTickets.java";
    private static final Pattern TICKETS = Pattern.compile(
            "ForgeChunkManager\\s*\\.\\s*(?:requestTicket|requestPlayerTicket|forceChunk|unforceChunk|releaseTicket|setForcedChunkLoadingCallback)\\b");

    /** Writing or renaming a file: tried once, it is lost when another program holds the file. */
    private static final Pattern WRITES_FILE = Pattern.compile("\\bFiles\\s*\\.\\s*(?:write|move)\\s*\\(|\\bATOMIC_MOVE\\b");
    /** Written before any program waits for them: the shipped examples and the local join's secret. */
    private static final Set<String> MAY_WRITE = new HashSet<String>(Arrays.asList(
            "files/FileKeeper.java", "bundle/ExampleBundles.java", "inbox/LocalJoinListener.java"));

    /** Setting a key in the keyboard's own state: written anywhere else, it comes after mods that read it first. */
    private static final Pattern WRITES_KEY = Pattern.compile("\\bRawKeys\\s*\\.\\s*Choice\\s*\\.\\s*(write\\s*\\(|\\w+\\s*\\([^)]*\\)\\s*\\.\\s*setDown\\s*\\()");
    /** The one that holds keys, and the two owners that let their keys go at a hold's end. */
    private static final Set<String> MAY_WRITE_KEYS = new HashSet<String>(Arrays.asList(
            "client/RawHold.java", "client/HeldInputs.java", "client/HeldModifiers.java"));

    private static java.util.Map<String, List<String>> workMayUse() {
        java.util.Map<String, List<String>> rules = new java.util.HashMap<String, List<String>>();
        rules.put("work", Arrays.asList("work", "logging", "state"));
        rules.put("land", Arrays.asList("land", "work", "logging", "state"));
        rules.put("blocks", Arrays.asList("blocks", "work", "logging", "state", "files"));
        rules.put("tour", Arrays.asList("tour", "logging", "state"));
        rules.put("walk", Arrays.asList("walk", "logging", "state"));
        rules.put("phase", Arrays.asList("phase", "work", "logging", "state", "files"));
        rules.put("files", Arrays.asList("files", "logging"));
        return rules;
    }

    /**
     * The only toolkit packages the holds may use, besides their own: the command, the wait and the
     * mod call into the holds, never the reverse, so a hold's rules stay testable with a fake player.
     */
    private static final Set<String> HOLD_MAY_USE = new HashSet<String>(Arrays.asList("hold", "state", "logging"));

    /**
     * The roots a source file may import from. Another loader's or mod's classes are reached by
     * reflection by name, so the build never needs them; Baubles is the one integration compiled
     * against, and only its bridge may import it.
     */
    private static final String[] IMPORT_ROOTS = {"java.", "javax.", "net.minecraft.", "net.minecraftforge.",
            "com.mahghuuuls.agenttesttoolkit.", "com.google.", "com.mojang.", "io.netty.", "org.apache.", "org.lwjgl."};
    private static final Pattern IMPORT = Pattern.compile("(?m)^import\\s+(?:static\\s+)?([\\w.]+)");
    /**
     * Baubles' API written out in the code rather than imported. Only the bridge's package may
     * use it at all, since a provider of that API may lack any part of it.
     */
    private static final Pattern BAUBLES_API_REFERENCE = Pattern.compile("\\bbaubles\\.api\\.");
    /**
     * The per-slot type that only some Baubles providers have. Never a compile reference, so the
     * toolkit loads on a provider without it; it is reached by reflection, by method name.
     */
    private static final Pattern BAUBLE_TYPE_REFERENCE = Pattern.compile("\\bIBaubleType\\b");
    /** A direct call to the event flag only official Baubles has; on another provider the call does not link. */
    private static final Pattern EVENT_FLAG_CALL = Pattern.compile("\\.\\s*isEventBlocked\\s*\\(");
    private static final Pattern COMMENT = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*");
    /**
     * Asking for the Baubles bridge. Only the command code's one access point may, so every
     * caller gets the bridge that records an unsupported provider and none can forget to.
     */
    private static final Pattern BRIDGE_LOOKUP = Pattern.compile("\\bIntegrations\\s*\\.\\s*baubles\\s*\\(");
    private static final String BRIDGE_ACCESS = "command/sub/BaublesAccess.java";
    /**
     * The input libraries' own state reached by name: a private field of LWJGL's mouse or keyboard,
     * or Cleanroom's main window. One place per backend, so a change of a library's insides is
     * met in one file each.
     */
    private static final Pattern INPUT_LIBRARY_STATE =
            Pattern.compile("\\b(?:Mouse|Keyboard)\\.class\\s*\\.\\s*getDeclaredField\\s*\\(|\\bCleanroomWindow\\s*\\.\\s*main\\s*\\(");
    /** The input steps' backends: the pointer, the two queues, and the keyboard's key state. */
    private static final Set<String> INPUT_LIBRARY_OWNERS = new HashSet<String>(Arrays.asList(
            "client/Pointer.java", "client/KeyQueue.java", "client/MouseQueue.java", "client/RawKeys.java"));

    /**
     * A write of the game's own focus field. One owner, the forced focus, so its flag and the
     * field cannot disagree and no other code moves the game's focus behind the window's back;
     * the {@code focus lost} step goes through the game's own call instead.
     */
    private static final Pattern GAME_FOCUS_WRITE = Pattern.compile("\\binGameHasFocus\\s*=(?!=)");
    private static final String GAME_FOCUS_OWNER = "client/ForcedFocus.java";

    /**
     * The clip writers use nothing but Java, not even another package of the toolkit, so they can be
     * checked, and replaced by a library one day, without the game.
     */
    private static final Pattern NOT_JAVA = Pattern.compile(
            "(?m)^import\\s+(?:static\\s+)?(?!java\\.|javax\\.)|\\b(?:net\\.minecraft|org\\.lwjgl|com\\.mahghuuuls\\.agenttesttoolkit\\.(?!clip\\b))");

    /**
     * A recorder is registered with the game only while its kind records, by the recordings' one
     * owner; a recorder that registered itself could stay behind and cost something while off.
     */
    private static final Pattern REGISTERS = Pattern.compile("\\bEVENT_BUS\\b|\\.\\s*addListener\\s*\\(|\\baddEventListener\\s*\\(");
    private static final String RECORDINGS_OWNER = "client/record/Recordings.java";
    /** The character of a key event is a person's text; no recording may even read it. */
    private static final Pattern TYPED_CHARACTER = Pattern.compile("\\bgetEventCharacter\\b");
    /** Recorders only read: a cancelled event or a changed result would change the game being tested. */
    private static final Pattern TOUCHES_EVENT = Pattern.compile("\\bsetCanceled\\s*\\(|\\bsetResult\\s*\\(");

    /** One thread for pictures and no other, so what runs beside the game can be seen in one place. */
    private static final Pattern STARTS_THREAD = Pattern.compile("\\bnew\\s+Thread\\s*\\(|\\bExecutors\\s*\\.|\\bextends\\s+Thread\\b");
    private static final String PICTURE_THREAD = "client/picture/PictureWriter.java";
    /** Its one thread runs while the process ends, when no tick is left to write the last files. */
    private static final String CLOSING_THREAD = "files/FileKeeper.java";

    /**
     * The game's mouse helper is replaced, and the real mouse taken or let go, in one package only,
     * which knows nothing of the toolkit but its log. The mouse is never moved by the toolkit.
     */
    private static final String MOUSE_OWNER = "client/mouse/";
    private static final Pattern MOUSE_HELPER_CHANGE = Pattern.compile(
            "\\bextends\\s+MouseHelper\\b|\\bmouseHelper\\s*=(?!=)|\\bMouse\\s*\\.\\s*setGrabbed\\s*\\(");
    private static final Pattern MOUSE_MOVE = Pattern.compile("\\bMouse\\s*\\.\\s*setCursorPosition\\s*\\(");

    /**
     * The message context's own answer to who sent a message: shared by every connection, so it can
     * name another player. The sender helper reads the packet instead, and nothing may ask this.
     */
    private static final Pattern CONTEXT_SENDER = Pattern.compile("\\bgetServerHandler\\s*\\(|\\.\\s*netHandler\\b");

    /** What both sides of the owner's tour share: values and the meaning of a key, never the server's run of it. */
    private static final List<String> WALK_VALUES = Arrays.asList("WalkRun", "WalkPlace", "WalkAnswer");

    /** The rule broken by a file at this path, relative to the toolkit's package, with this text. */
    static List<String> violations(String path, String text) {
        List<String> out = new ArrayList<String>();
        String unixPath = path.replace('\\', '/');
        boolean client = unixPath.startsWith("client/");
        boolean session = unixPath.startsWith("session/");
        boolean hold = unixPath.startsWith("hold/");
        Matcher reference = TOOLKIT_REFERENCE.matcher(text);
        while (reference.find()) {
            String pkg = reference.group(1);
            String name = reference.group(2);
            if (client && !CLIENT_MAY_USE.contains(pkg)
                    && !("inbox".equals(pkg) && CLIENT_MAY_USE_FROM_INBOX.contains(name))
                    && !("clip".equals(pkg) && unixPath.startsWith("client/picture/"))
                    && !(unixPath.startsWith("client/walk/") && "walk".equals(pkg) && WALK_VALUES.contains(name))) {
                out.add(unixPath + ": client uses " + pkg + "." + name);
            }
            if (session && "inbox".equals(pkg) && !SESSION_MAY_USE_FROM_INBOX.contains(name)) {
                out.add(unixPath + ": session uses inbox." + name);
            }
            if (unixPath.startsWith(MOUSE_OWNER) && !"logging".equals(pkg)
                    && !("client".equals(pkg) && "mouse".equals(name))) {
                out.add(unixPath + ": the mouse helper uses " + pkg + "." + name);
            }
            List<String> workRule = WORK_MAY_USE.get(unixPath.contains("/") ? unixPath.substring(0, unixPath.indexOf('/')) : "");
            if (workRule != null && !workRule.contains(pkg)) {
                out.add(unixPath + ": long server work uses " + pkg + "." + name);
            }
            if (hold && !HOLD_MAY_USE.contains(pkg)) {
                out.add(unixPath + ": hold uses " + pkg + "." + name);
            }
        }
        Matcher root = ROOT_REFERENCE.matcher(text);
        while (root.find()) {
            // The build's own constants are shared; the mod class and the rest are not.
            if (client && !"Tags".equals(root.group(1))) {
                out.add(unixPath + ": client uses " + root.group(1));
            }
            if (hold) {
                out.add(unixPath + ": hold uses " + root.group(1));
            }
        }
        if (!MAY_WRITE.contains(unixPath) && WRITES_FILE.matcher(COMMENT.matcher(text).replaceAll(" ")).find()) {
            out.add(unixPath + ": writes a file itself instead of through files/FileKeeper.java");
        }
        if (!MAY_WRITE_KEYS.contains(unixPath) && WRITES_KEY.matcher(COMMENT.matcher(text).replaceAll(" ")).find()) {
            out.add(unixPath + ": sets a held key itself instead of through client/RawHold.java");
        }
        if (unixPath.startsWith("client/record/")) {
            String source = COMMENT.matcher(text).replaceAll(" ");
            if (!RECORDINGS_OWNER.equals(unixPath) && REGISTERS.matcher(source).find()) {
                out.add(unixPath + ": a recorder registers itself instead of through " + RECORDINGS_OWNER);
            }
            if (TYPED_CHARACTER.matcher(source).find()) {
                out.add(unixPath + ": a recorder reads a typed character");
            }
            if (TOUCHES_EVENT.matcher(source).find()) {
                out.add(unixPath + ": a recorder changes what it watches");
            }
        }
        if (unixPath.startsWith("clip/") && NOT_JAVA.matcher(text).find()) {
            out.add(unixPath + ": clip uses more than Java");
        }
        if (Arrays.asList(PURE).contains(unixPath)) {
            String code = STRING_LITERAL.matcher(text).replaceAll("\"\"");
            if (GAME_REFERENCE.matcher(code).find()) {
                out.add(unixPath + ": a pure decision uses a game type");
            }
            if (LOAD_BY_NAME.matcher(code).find()) {
                out.add(unixPath + ": a pure decision loads a class by name");
            }
        }
        // Quoted text and comments name things without using them, so they are left out here.
        String code = COMMENT.matcher(STRING_LITERAL.matcher(text).replaceAll("\"\"")).replaceAll(" ");
        if (!unixPath.startsWith("integration/baubles/") && BAUBLES_API_REFERENCE.matcher(code).find()) {
            out.add(unixPath + ": uses baubles.api outside the bridge");
        }
        if (BAUBLE_TYPE_REFERENCE.matcher(code).find()) {
            out.add(unixPath + ": references IBaubleType");
        }
        if (EVENT_FLAG_CALL.matcher(code).find()) {
            out.add(unixPath + ": calls isEventBlocked directly");
        }
        if (!INPUT_LIBRARY_OWNERS.contains(unixPath) && INPUT_LIBRARY_STATE.matcher(code).find()) {
            out.add(unixPath + ": reaches an input library's own state outside its backend");
        }
        if (!GAME_FOCUS_OWNER.equals(unixPath) && GAME_FOCUS_WRITE.matcher(code).find()) {
            out.add(unixPath + ": writes the game's focus outside " + GAME_FOCUS_OWNER);
        }
        if (!unixPath.startsWith(MOUSE_OWNER) && MOUSE_HELPER_CHANGE.matcher(code).find()) {
            out.add(unixPath + ": takes the mouse outside " + MOUSE_OWNER);
        }
        if (MOUSE_MOVE.matcher(code).find()) {
            out.add(unixPath + ": moves the person's mouse");
        }
        if (!TICKETS_OWNER.equals(unixPath) && TICKETS.matcher(code).find()) {
            out.add(unixPath + ": asks Forge to keep land loaded outside " + TICKETS_OWNER);
        }
        if (CONTEXT_SENDER.matcher(code).find()) {
            out.add(unixPath + ": asks the message context who sent a message");
        }
        if (!PICTURE_THREAD.equals(unixPath) && !CLOSING_THREAD.equals(unixPath) && STARTS_THREAD.matcher(code).find()) {
            out.add(unixPath + ": starts a thread outside " + PICTURE_THREAD);
        }
        if (!BRIDGE_ACCESS.equals(unixPath) && BRIDGE_LOOKUP.matcher(code).find()) {
            out.add(unixPath + ": asks Integrations for the Baubles bridge instead of " + BRIDGE_ACCESS);
        }
        Matcher imported = IMPORT.matcher(text);
        while (imported.find()) {
            String name = imported.group(1);
            boolean allowed = unixPath.startsWith("integration/baubles/") && name.startsWith("baubles.");
            for (String importRoot : IMPORT_ROOTS) {
                allowed |= name.startsWith(importRoot);
            }
            if (!allowed) {
                out.add(unixPath + ": imports " + name);
            }
            if (hold && !(name.startsWith("java.") || name.startsWith("net.minecraft.")
                    || name.startsWith("net.minecraftforge.") || name.startsWith("com.mahghuuuls.agenttesttoolkit."))) {
                out.add(unixPath + ": hold imports " + name);
            }
        }
        return out;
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
    @DisplayName("the client, session and pure classes keep to their package rules")
    void sourcesKeepTheRules() throws IOException {
        assertTrue(MAIN.isDirectory(), "the test runs from the project folder: " + MAIN.getAbsolutePath());
        List<File> files = new ArrayList<File>();
        collect(MAIN, files);
        assertTrue(files.size() > 50, "the scan found the sources");
        String base = MAIN.getPath().replace('\\', '/') + "/";
        List<String> found = new ArrayList<String>();
        int clientFiles = 0;
        int pureFiles = 0;
        for (File file : files) {
            String path = file.getPath().replace('\\', '/').substring(base.length());
            if (path.startsWith("client/")) {
                clientFiles++;
            }
            if (Arrays.asList(PURE).contains(path)) {
                pureFiles++;
            }
            found.addAll(violations(path, new String(Files.readAllBytes(file.toPath()), Charset.forName("UTF-8"))));
        }
        assertEquals(new ArrayList<String>(), found);
        // The paths were read as the rules name them, so the rules were applied at all.
        assertTrue(clientFiles >= 5, "client files reached: " + clientFiles);
        assertTrue(pureFiles >= 63, "pure files reached: " + pureFiles);
        assertTrue(new File(MAIN, "inbox/PlayerActionOptions.java").isFile(), "a pure class the list names exists");
    }

    @Test
    @DisplayName("each rule catches a planted breach, and allows what the rules allow")
    void rulesCatchBreaches() {
        assertFalse(violations("net/ClientHello.java", "ctx.getServerHandler().player").isEmpty(), "the shared sender");
        assertFalse(violations("blocks/CountJob.java", "import com.mahghuuuls.agenttesttoolkit.land.Lands;").isEmpty(),
                "one kind of long work knows no other");
        assertTrue(violations("blocks/CountJob.java", "import com.mahghuuuls.agenttesttoolkit.work.ServerJob;").isEmpty());
        assertFalse(violations("land/GameGround.java", "ForgeChunkManager.requestTicket(mod, world, type);").isEmpty(),
                "a ticket outside its owner");
        assertTrue(violations("land/LandTickets.java", "ForgeChunkManager.requestTicket(mod, world, type);").isEmpty());
        assertTrue(violations("wait/RandomTickWatch.java", "ForgeChunkManager.getPersistentChunksFor(world);").isEmpty(),
                "reading what is kept takes no ticket");
        assertFalse(violations("client/PlayerInput.java", "Mouse.setGrabbed(false);").isEmpty(), "takes the mouse elsewhere");
        assertFalse(violations("client/PlayerInput.java", "mc.mouseHelper = helper;").isEmpty(), "replaces the helper elsewhere");
        assertTrue(violations("client/mouse/FreeMouseHelper.java", "mc.mouseHelper = helper; Mouse.setGrabbed(false);").isEmpty());
        assertFalse(violations("client/mouse/FreeMouseHelper.java", "Mouse.setCursorPosition(1, 1);").isEmpty(), "moves the mouse");
        assertFalse(violations("client/mouse/FreeMouseHelper.java",
                "import com.mahghuuuls.agenttesttoolkit.client.PlayerInput;").isEmpty(), "the helper knows only the log");
        assertFalse(violations("client/PlayerInput.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions;").isEmpty(), "client to inbox");
        assertFalse(violations("client/menu/MenuChannel.java",
                "com.mahghuuuls.agenttesttoolkit.state.ToolkitState.get()").isEmpty(), "client to state, written out");
        assertTrue(violations("client/menu/MenuChannel.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.InboxFiles;").isEmpty(), "the request-file protocol");
        assertFalse(violations("client/menu/MenuChannel.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.*;").isEmpty(), "a wildcard import");
        assertFalse(violations("client/PlayerInput.java",
                "com.mahghuuuls.agenttesttoolkit.AgentTestToolkitMod.instance()").isEmpty(), "the mod class");
        assertTrue(violations("client/PlayerInput.java",
                "import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;\nimport com.mahghuuuls.agenttesttoolkit.Tags;")
                .isEmpty(), "net, and the build's own constants");
        assertFalse(violations("session/HostName.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.InboxGate;").isEmpty(), "session to the inbox gate");
        assertTrue(violations("session/HostName.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.LocalJoin;").isEmpty(), "the pure name check");
        assertFalse(violations("inbox/PlayerActionOptions.java", "import net.minecraft.client.Minecraft;").isEmpty());
        assertFalse(violations("client/PlayerActionGate.java",
                "boolean x = net.minecraftforge.fml.common.Loader.isModLoaded(\"a\");").isEmpty());
        assertTrue(violations("client/PlayerInput.java", "import net.minecraft.client.Minecraft;").isEmpty(),
                "not a pure class");
        assertTrue(violations("client/PlayerInput.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;\nimport com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;")
                .isEmpty(), "the pure parsers of the newer steps");
        assertFalse(violations("client/LeaveStep.java", "import net.minecraft.client.Minecraft;").isEmpty(),
                "the leave's decision stays pure");
        assertTrue(violations("client/menu/ConfirmScreens.java",
                "static final String YES_NO = \"net.minecraft.client.gui.GuiYesNo\";").isEmpty(),
                "a class name compared as text loads nothing");
        assertFalse(violations("client/menu/ConfirmScreens.java",
                "String a = \"x\"; String b = net.minecraft.client.gui.GuiYesNo.class.getName();").isEmpty(),
                "the type itself, outside the quotes, is still a use");
        assertFalse(violations("client/menu/ConfirmScreens.java",
                "String a = \"x\"; Object b = net.minecraft.client.gui.GuiYesNo.class; String c = \"y\";").isEmpty(),
                "two quoted texts around a game type on one line: each quote ends at its own closing mark");
        assertFalse(violations("client/menu/ConfirmScreens.java",
                "Class<?> c = Class.forName(\"net.minecraft.client.gui.GuiYesNo\");").isEmpty(),
                "a pure class does not load a class by its name");
        assertFalse(violations("client/menu/ConfirmScreens.java",
                "Object c = getClass().getClassLoader().loadClass(\"a.B\");").isEmpty(), "nor through a loader");
        assertTrue(violations("client/menu/ConfirmScreens.java", "Charset utf8 = Charset.forName(\"UTF-8\");").isEmpty(),
                "a charset by its name loads no class");
        assertTrue(violations("client/menu/MenuRequest.java",
                "import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;").isEmpty(), "the pure hide set");
        assertFalse(violations("client/RawKeys.java", "import com.cleanroommc.client.sdl.Window;").isEmpty(),
                "another loader's class is not compiled against");
        assertTrue(violations("client/RawKeys.java",
                "Class<?> window = Class.forName(\"com.cleanroommc.client.sdl.Window\");").isEmpty(), "but reached by name");
        assertFalse(violations("command/sub/BaublesSubCommand.java", "import baubles.api.BaublesApi;").isEmpty());
        assertTrue(violations("integration/baubles/BaublesBridgeImpl.java", "import baubles.api.BaublesApi;").isEmpty());
        assertFalse(violations("inspect/Inventories.java",
                "Object h = baubles.api.BaublesApi.getBaublesHandler(player);").isEmpty(), "baubles.api written out");
        assertTrue(violations("integration/baubles/BaublesBridgeImpl.java",
                "Object h = baubles.api.BaublesApi.getBaublesHandler(player);").isEmpty(), "inside the bridge");
        assertFalse(violations("integration/baubles/BaublesBridgeImpl.java",
                "import baubles.api.IBaubleType;").isEmpty(), "the per-slot type, even in the bridge");
        assertFalse(violations("integration/baubles/ProviderMethods.java",
                "IBaubleType type = handler.getSlotType(0);").isEmpty(), "the per-slot type, written out");
        assertFalse(violations("integration/baubles/BaublesBridgeImpl.java",
                "boolean events = !handler.isEventBlocked();").isEmpty(), "the event flag called directly");
        assertTrue(violations("integration/baubles/ProviderMethods.java",
                "static final String IS_EVENT_BLOCKED = \"isEventBlocked\"; // not handler.isEventBlocked()").isEmpty(),
                "the method named as text or in a comment is not a call");
        assertTrue(violations("integration/baubles/ProviderMethods.java",
                "/* the provider's IBaubleType */ Method m = type.getMethod(\"getSlotType\", int.class);").isEmpty(),
                "the type named in a comment is not a reference");
        assertFalse(violations("inspect/Inventories.java",
                "BaublesBridge b = com.mahghuuuls.agenttesttoolkit.integration.Integrations.baubles();").isEmpty(),
                "a caller asking for the bridge itself");
        assertFalse(violations("command/sub/BaublesSubCommand.java",
                "BaublesBridge baubles = Integrations.baubles();").isEmpty(), "even a command");
        assertTrue(violations(BRIDGE_ACCESS, "BaublesBridge bridge = Integrations.baubles();").isEmpty(),
                "the one access point");
        // The client answers; only the server waits, so the client code never reaches the waits.
        assertFalse(violations("client/PlayerInput.java",
                "import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;").isEmpty(), "client to wait");
        assertFalse(violations("client/ScreenshotTaker.java",
                "com.mahghuuuls.agenttesttoolkit.bundle.Bundles.scheduler()").isEmpty(), "client to bundle");
        assertFalse(violations("wait/ClientWaitDecision.java", "import net.minecraft.entity.Entity;").isEmpty(),
                "the wait outcomes stay pure");
        assertFalse(violations("inspect/NbtPath.java", "import net.minecraft.nbt.NBTTagCompound;").isEmpty(),
                "the path grammar stays pure");
        assertFalse(violations("client/screen/HoverStep.java",
                "Field x = Mouse.class.getDeclaredField(\"x\");").isEmpty(), "the pointer's field outside Pointer");
        assertFalse(violations("client/QueuedScreenClick.java",
                "Object window = RawKeys.CleanroomWindow.main();").isEmpty(), "Cleanroom's window outside a backend");
        assertTrue(violations("client/Pointer.java",
                "Field x = Mouse.class.getDeclaredField(\"x\"); Object w = RawKeys.CleanroomWindow.main();").isEmpty(),
                "inside the pointer's backends");
        assertTrue(violations("client/menu/QuestionWatch.java",
                "Field field = GuiNotification.class.getDeclaredField(\"query\");").isEmpty(),
                "a screen's own field is no input library's");
        assertFalse(violations("client/screen/HoverDecision.java", "import net.minecraft.item.ItemStack;").isEmpty(),
                "the hover's expectation stays pure");
        assertFalse(violations("client/PointerPixels.java", "import net.minecraft.client.Minecraft;").isEmpty(),
                "the pointer's conversion stays pure");
        assertTrue(violations("wait/ClientReports.java",
                "import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;").isEmpty(),
                "the waits listen to the client reports");
        assertFalse(violations("hold/Holds.java", "import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;").isEmpty(),
                "the holds do not reach the bundles");
        assertFalse(violations("hold/HoldTicker.java",
                "com.mahghuuuls.agenttesttoolkit.command.sub.HoldSubCommand.KEY_RIDING").isEmpty(),
                "nor the command, written out");
        assertTrue(violations("hold/Holds.java", "import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;\n"
                + "import com.mahghuuuls.agenttesttoolkit.logging.filter.ArenaBounds;\n"
                + "import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;\n"
                + "import com.mahghuuuls.agenttesttoolkit.hold.HoldDrift;").isEmpty(), "logging, state and its own");
        assertFalse(violations("hold/Holds.java", "import com.mahghuuuls.agenttesttoolkit.wait.HoldWait;").isEmpty(),
                "the holds do not reach the waits");
        assertFalse(violations("hold/Holds.java", "import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;").isEmpty(),
                "nor any other package");
        assertFalse(violations("hold/HoldTicker.java", "com.mahghuuuls.agenttesttoolkit.AgentTestToolkitMod.instance")
                .isEmpty(), "nor the mod class");
        assertFalse(violations("hold/Holds.java", "import com.google.common.collect.Maps;").isEmpty(),
                "beyond the toolkit, only Java, Minecraft and Forge");
        assertTrue(violations("hold/HoldTicker.java", "import net.minecraftforge.fml.common.FMLCommonHandler;")
                .isEmpty(), "Forge is allowed");
        assertFalse(violations("wait/RandomTickRule.java", "import net.minecraft.world.WorldServer;").isEmpty(),
                "the random-tick rule stays pure");
        assertFalse(violations("hold/HoldDrift.java", "import net.minecraft.entity.player.EntityPlayerMP;").isEmpty(),
                "the drift rule stays pure");
        assertFalse(violations("observe/OwnerRule.java", "import net.minecraft.util.DamageSource;").isEmpty(),
                "the owner rule stays pure");
        assertFalse(violations("observe/RemovalReason.java", "import net.minecraft.entity.Entity;").isEmpty(),
                "the removal reasons stay pure");
        assertFalse(violations("observe/SpawnFields.java", "import net.minecraft.item.ItemStack;").isEmpty(),
                "the spawn fields are built from plain values");
        assertFalse(violations("fixture/FixtureOwnership.java", "import net.minecraft.entity.Entity;").isEmpty(),
                "the fixture decision, the copied-tag cases with it, stays pure");
        assertFalse(violations("client/menu/JoinEnded.java", "import net.minecraft.client.Minecraft;").isEmpty(),
                "the join's end stays pure");
        assertFalse(violations("wait/ClientReadiness.java", "import net.minecraft.entity.player.EntityPlayerMP;")
                .isEmpty(), "the client's readiness stays pure");
        assertFalse(violations("client/ForcedFocusRule.java", "import net.minecraft.client.Minecraft;").isEmpty(),
                "the forced focus rule stays pure");
        assertFalse(violations("client/InputSteps.java", "mc.inGameHasFocus = true;").isEmpty(),
                "only the forced focus writes the game's focus");
        assertTrue(violations("client/ForcedFocus.java", "mc.inGameHasFocus = true;").isEmpty(),
                "the forced focus may");
        assertFalse(violations("client/record/SoundRecorder.java", "MinecraftForge.EVENT_BUS.register(this);").isEmpty(),
                "a recorder that registers itself");
        assertFalse(violations("client/record/SoundRecorder.java", "mc.getSoundHandler().addListener(this);").isEmpty());
        assertTrue(violations("client/record/Recordings.java", "mc.getSoundHandler().addListener(recorder);").isEmpty(),
                "their owner does");
        assertFalse(violations("client/record/InputRecorder.java", "char c = Keyboard.getEventCharacter();").isEmpty(),
                "a recorder that reads what a person types");
        assertFalse(violations("client/record/Recordings.java", "event.setCanceled(true);").isEmpty(),
                "nobody there cancels an event");
        String clip = "import com.mahghuuuls.agenttesttoolkit.clip.ClipPlan;";
        assertTrue(violations("client/picture/ClipFiles.java", clip).isEmpty());
        assertFalse(violations("client/ScreenshotTaker.java", clip).isEmpty(), "clips are the picture package's");
        String walk = "import com.mahghuuuls.agenttesttoolkit.walk.WalkPlace;";
        assertTrue(violations("client/walk/Walk.java", walk).isEmpty());
        assertFalse(violations("client/PlayerInput.java", walk).isEmpty(), "the owner's tour has its own client package");
        assertFalse(violations("client/walk/Walk.java", "import com.mahghuuuls.agenttesttoolkit.walk.Walks;").isEmpty(), "the runs are the server's");
        assertFalse(violations("client/ScreenshotTaker.java", "new Thread(work).start();").isEmpty(), "a second thread");
        assertTrue(violations("client/picture/PictureWriter.java", "Executors.newSingleThreadExecutor(f);").isEmpty());
        assertFalse(violations("clip/Mp4File.java", "import net.minecraft.client.Minecraft;").isEmpty(), "the game in a clip");
        assertFalse(violations("clip/Mp4File.java", "com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog.error(a, b);")
                .isEmpty(), "the toolkit's log in a clip");
        assertTrue(violations("clip/Mp4File.java", "package com.mahghuuuls.agenttesttoolkit.clip;\n"
                + "import java.io.IOException;\nimport javax.imageio.ImageIO;").isEmpty(), "Java alone");
        assertTrue(violations("client/PlayerInput.java", "boolean f = mc.inGameHasFocus == true;").isEmpty(),
                "reading it is no write");
    }

    @Test
    @DisplayName("the input recorder passes every key a screen reads as typed in a screen, and makes no click of it")
    void screenKeysAreScreenKeys() throws IOException {
        String source = new String(Files.readAllBytes(new File(MAIN, "client/record/InputRecorder.java").toPath()),
                Charset.forName("UTF-8")).replaceAll("\\s+", " ");
        assertTrue(source.contains("onScreenKey(GuiScreenEvent.KeyboardInputEvent.Pre event) { key(Keyboard.getEventKey(), "
                + "Keyboard.getEventKeyState(), Keyboard.getEventNanoseconds(), true, false); }"));
        // A person's click on a key waits for the tick's end and is written only with its key's name.
        assertTrue(source.contains("if (keyCode < 0 || own) { ToolkitLog.write(record); } else { "
                + "keyClicks.add(new KeyClick(record, line.lastKey())); }"));
        assertTrue(source.contains("if (text.keyNamed[click.key]) { ToolkitLog.write(click.record); } else { "
                + "lines.takeBack(); }"));
    }

    @Test
    @DisplayName("Files that a program waits for are written by the one keeper")
    void oneKeeperWritesFiles() {
        assertFalse(violations("results/Other.java", "Files.write(file.toPath(), bytes);").isEmpty());
        assertFalse(violations("inbox/Other.java", "Files.move(a, b, StandardCopyOption.ATOMIC_MOVE);").isEmpty());
        assertTrue(violations("files/FileKeeper.java", "Files.write(file, bytes);").isEmpty());
        assertFalse(violations("files/FileKeeper.java", "import com.mahghuuuls.agenttesttoolkit.inbox.Inbox;").isEmpty());
    }

    @Test
    @DisplayName("Held keys are set in one place, before other mods read them")
    void oneHolderSetsKeys() {
        assertFalse(violations("client/Other.java", "RawKeys.Choice.write(42, true);").isEmpty());
        assertFalse(violations("client/Other.java", "RawKeys.Choice.get().setDown(42, true);").isEmpty());
        assertTrue(violations("client/RawHold.java", "RawKeys.Choice.write(code, true);").isEmpty());
    }
}
