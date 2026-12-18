package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server inbox without a server: when it opens, what it writes at start, which lines it
 * refuses as needing a player, and one pass over its folder.
 */
class ServerInboxTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final RecordContext.Snapshot CONTEXT = new RecordContext.Snapshot(RecordContext.SERVER, 900L);

    /** Records every request it is handed. */
    private static final class Recorder implements InboxRequestHandler {
        final List<String> lines = new ArrayList<String>();

        @Override
        public void handle(MinecraftServer server, InboxRequest request, RecordContext.Snapshot context) {
            lines.add(request.getCommandLine());
        }
    }

    @BeforeEach
    void reset() {
        ToolkitState.resetForTesting();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
    }

    private static List<String> inboxRecords() {
        List<String> found = new ArrayList<String>();
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[INBOX]")) {
                found.add(record);
            }
        }
        return found;
    }

    private static void write(File dir, String name, String content) throws Exception {
        Files.write(new File(dir, name).toPath(), content.getBytes(UTF8));
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), UTF8);
    }

    @Test
    @DisplayName("each kind of server opens it with its own key; single player with only the server's key is refused")
    void openingRule() {
        assertEquals(ServerInboxRules.Start.OPEN, ServerInboxRules.decide(true, true, false));
        assertEquals(ServerInboxRules.Start.OPEN, ServerInboxRules.decide(true, true, true));
        assertEquals(ServerInboxRules.Start.OFF, ServerInboxRules.decide(true, false, false), "off by default means nothing opens");
        assertEquals(ServerInboxRules.Start.OFF, ServerInboxRules.decide(true, false, true),
                "the single-player key does nothing on a dedicated server");
        assertEquals(ServerInboxRules.Start.REFUSED_INTEGRATED, ServerInboxRules.decide(false, true, false));
        assertEquals(ServerInboxRules.Start.OFF, ServerInboxRules.decide(false, false, false));
        assertEquals(ServerInboxRules.Start.OPEN, ServerInboxRules.decide(false, false, true));
        assertEquals(ServerInboxRules.Start.OPEN, ServerInboxRules.decide(false, true, true));
        assertFalse(com.mahghuuuls.agenttesttoolkit.config.ToolkitConfig.DEFAULTS.isInboxServerInboxSinglePlayer(),
                "the single-player key is off by default");
        assertFalse(com.mahghuuuls.agenttesttoolkit.config.ToolkitConfig.DEFAULTS.isInboxServerInbox(),
                "the key is off by default");
    }

    @Test
    @DisplayName("single player with the key on opens nothing and writes one refusal")
    void integratedServerRefused(@TempDir File dir) throws Exception {
        write(dir, "a1.req", "run gamerule_check");

        assertEquals(ServerInboxRules.Start.REFUSED_INTEGRATED, ServerInbox.atServerStart(false, true, false,
                () -> false, dir, "World", CONTEXT));

        assertFalse(ServerInbox.isOpen());
        List<String> records = inboxRecords();
        assertEquals(1, records.size(), "one record: " + records);
        assertTrue(records.get(0).contains("action=refused") && records.get(0).contains("reason=integratedServer")
                && records.get(0).contains("inbox=server"), records.get(0));
        assertFalse(new File(dir, InboxStatus.FILE_NAME).exists());
        assertTrue(new File(dir, "a1.req").exists(), "nothing in the folder is read");
        assertEquals(0, InboxPoller.pollServerOnce(new InboxFiles(dir), new Recorder(), null, CONTEXT),
                "a closed server inbox reads nothing");
    }

    @Test
    @DisplayName("a dedicated server with the key off writes nothing and removes a status file a crash left")
    void keyOffWritesNothing(@TempDir File dir) throws Exception {
        write(dir, InboxStatus.FILE_NAME, "{\"open\": true}");

        assertEquals(ServerInboxRules.Start.OFF, ServerInbox.atServerStart(true, false, false,
                null, dir, "world", CONTEXT));

        assertFalse(ServerInbox.isOpen());
        assertTrue(inboxRecords().isEmpty());
        assertFalse(new File(dir, InboxStatus.FILE_NAME).exists());
    }

    @Test
    @DisplayName("a dedicated server with the key on opens it as the server, refuses waiting requests, and writes its status")
    void dedicatedServerOpens(@TempDir File parent) throws Exception {
        File dir = new File(parent, InboxFiles.SERVER_INBOX_FOLDER);
        assertTrue(dir.mkdirs());
        write(dir, "old.req", "run gamerule_check");

        assertEquals(ServerInboxRules.Start.OPEN, ServerInbox.atServerStart(true, true, false,
                null, dir, "world", CONTEXT));

        assertTrue(ServerInbox.isOpen());
        assertTrue(Inbox.SERVER.current().isServer());
        assertNull(ToolkitState.getInboxOpening(), "the command inbox stays closed");
        List<String> records = inboxRecords();
        assertTrue(records.get(0).contains("action=opened") && records.get(0).contains("operator=server")
                && records.get(0).contains("inbox=server") && !records.get(0).contains("operatorUuid"), records.get(0));
        String leftover = records.get(records.size() - 1);
        assertTrue(leftover.contains("action=refused") && leftover.contains("reason=placedBeforeOpen")
                && leftover.contains("inbox=server"), leftover);
        assertTrue(read(new File(dir, "old.result.json")).contains("placedBeforeOpen"));
        String status = read(new File(dir, InboxStatus.FILE_NAME));
        assertTrue(status.contains("\"operator\": \"server\"") && !status.contains("operatorUuid"), status);

        assertTrue(ServerInbox.close("serverStopped", dir, CONTEXT));
        assertFalse(ServerInbox.isOpen());
        assertFalse(new File(dir, InboxStatus.FILE_NAME).exists());
        String closed = inboxRecords().get(inboxRecords().size() - 1);
        assertTrue(closed.contains("action=closed") && closed.contains("reason=serverStopped")
                && closed.contains("inbox=server"), closed);
        assertFalse(ServerInbox.close("serverStopped", dir, CONTEXT), "closing twice does nothing");
    }

    @Test
    @DisplayName("single player with its own key opens it, runs requests, and closes before the first pass after the world is opened to LAN")
    void singlePlayerOpensAndLanCloses(@TempDir File dir) throws Exception {
        boolean[] lan = {false};
        assertEquals(ServerInboxRules.Start.OPEN, ServerInbox.atServerStart(false, false, true,
                () -> lan[0], dir, "World", CONTEXT));
        assertTrue(ServerInbox.isOpen());
        String opened = inboxRecords().get(0);
        assertTrue(opened.contains("action=opened") && opened.contains("world=singlePlayer")
                && opened.contains("operator=server"), opened);

        Recorder handler = new Recorder();
        write(dir, "a1.req", "run check");
        assertEquals(1, InboxPoller.pollServerOnce(new InboxFiles(dir), handler, null, CONTEXT));
        assertEquals(1, handler.lines.size());

        lan[0] = true;
        write(dir, "a2.req", "run check");
        assertEquals(0, InboxPoller.pollServerOnce(new InboxFiles(dir), handler, null, CONTEXT));
        assertFalse(ServerInbox.isOpen());
        assertEquals(1, handler.lines.size(), "nothing runs once others can join");
        assertTrue(new File(dir, "a2.req").exists());
        String closed = inboxRecords().get(inboxRecords().size() - 1);
        assertTrue(closed.contains("action=closed") && closed.contains("reason=openedToLan"), closed);
        assertFalse(closed.contains("world=singlePlayer"), closed);

        lan[0] = false;
        assertEquals(0, InboxPoller.pollServerOnce(new InboxFiles(dir), handler, null, CONTEXT), "closed for good");
    }

    private static InboxRequest accepted(String line) {
        InboxRequest request = InboxRequest.parse("r", line);
        assertTrue(request.isAccepted(), "the command inbox accepts " + line + ": " + request.getRefusal());
        return request;
    }

    @Test
    @DisplayName("a screenshot and every step for the sender's own client need a player; client for and the other verbs do not")
    void needsPlayer() {
        for (String line : Arrays.asList("screenshot a", "screenshot a 20", "screenshot a hide=chat",
                "client reconnect", "client reconnect 3 logout", "client respawn", "client close", "client quit",
                "client use", "client select 3", "client tooltip 5", "client look 90 0", "client screen",
                "client hover 10 10", "client await use")) {
            assertTrue(ServerInboxRules.needsPlayer(accepted(line)), line);
        }
        for (String line : Arrays.asList("client for Bob use", "client for Bob respawn", "client for Bob screen",
                "run gamerule_check", "reload", "save", "mark here", "inspect block 0 64 0", "entities 16",
                "nbt held", "find block minecraft:stone 0 0 0 1 1 1")) {
            assertFalse(ServerInboxRules.needsPlayer(accepted(line)), line);
        }
        assertFalse(ServerInboxRules.needsPlayer(InboxRequest.parse("r", "gamerule doDaylightCycle false")),
                "a refused line keeps its own refusal");
    }

    @Test
    @DisplayName("one pass: a screenshot with no player named is refused needsPlayer and never handed on; a run and client for are")
    void pollRefusesNeedsPlayer(@TempDir File dir) throws Exception {
        ServerInbox.atServerStart(true, true, false, null, dir, "world", CONTEXT);
        write(dir, "a1.req", "screenshot a");
        write(dir, "a2.req", "run gamerule_check");
        write(dir, "a3.req", "client for Bob use");
        write(dir, "a4.req", "client use");
        write(dir, "a5.req", "gamerule doDaylightCycle false");
        Recorder handler = new Recorder();

        assertEquals(5, InboxPoller.pollServerOnce(new InboxFiles(dir), handler, null, CONTEXT));

        assertEquals(Arrays.asList("devtool run gamerule_check", "devtool client for Bob use"), handler.lines);
        String screenshot = read(new File(dir, "a1.result.json"));
        assertTrue(screenshot.contains("\"outcome\": \"refused\"") && screenshot.contains("\"reason\": \"badArguments\"")
                && screenshot.contains("\"detail\": \"needsPlayer\""), screenshot);
        assertTrue(read(new File(dir, "a4.result.json")).contains("needsPlayer"));
        assertTrue(read(new File(dir, "a5.result.json")).contains("verbNotAllowed"), "a raw command stays outside the allow-list, as in the command inbox");
        int needsPlayer = 0;
        for (String record : inboxRecords()) {
            assertTrue(record.contains("inbox=server"), record);
            if (record.contains("action=refused") && record.contains("reason=badArguments")
                    && record.contains("detail=needsPlayer")) {
                needsPlayer++;
            }
        }
        assertEquals(2, needsPlayer);
    }

    @Test
    @DisplayName("the command inbox's records say inbox=player")
    void commandInboxRecordsSayPlayer() {
        InboxGate.open(true, UUID.fromString("00000000-0000-0000-0000-000000000001"), "Dev", CONTEXT);
        assertTrue(inboxRecords().get(0).contains("inbox=player"), inboxRecords().get(0));
    }
}
