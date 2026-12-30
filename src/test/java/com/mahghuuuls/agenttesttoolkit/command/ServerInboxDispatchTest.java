package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import com.mahghuuuls.agenttesttoolkit.inbox.ServerInbox;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandManager;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server inbox's handler through its normal entry: a request runs with the server itself as
 * sender, is answered in the server inbox's folder, and its records name the server inbox's
 * opening even while the command inbox is open for a player.
 */
class ServerInboxDispatchTest {

    private static final RecordContext.Snapshot CONTEXT = new RecordContext.Snapshot(RecordContext.SERVER, 5L);
    private static final UUID DEV = UUID.fromString("00000000-0000-0000-0000-0000000000d1");

    /**
     * A server that offers its command list and keeps what is said to it as a sender. Made
     * without its constructor, which would start the game's networking; it has no world.
     */
    static final class ListeningServer extends CommandRunnerToleranceTest.CommandsOnlyServer {
        ICommandManager manager;
        List<String> said;

        @Override
        public ICommandManager getCommandManager() {
            return manager;
        }

        @Override
        public World getEntityWorld() {
            return null;
        }

        @Override
        public void sendMessage(ITextComponent component) {
            said.add(component.getUnformattedText());
        }

        @Override
        public boolean init() {
            return false;
        }

        @Override
        public boolean canStructuresSpawn() {
            return false;
        }

        @Override
        public GameType getGameType() {
            return GameType.CREATIVE;
        }

        @Override
        public EnumDifficulty getDifficulty() {
            return EnumDifficulty.PEACEFUL;
        }

        @Override
        public boolean isHardcore() {
            return false;
        }

        @Override
        public int getOpPermissionLevel() {
            return 4;
        }

        @Override
        public boolean shouldBroadcastRconToOps() {
            return false;
        }

        @Override
        public boolean shouldBroadcastConsoleToOps() {
            return false;
        }

        @Override
        public boolean isDedicatedServer() {
            return true;
        }

        @Override
        public boolean shouldUseNativeTransport() {
            return false;
        }

        @Override
        public boolean isCommandBlockEnabled() {
            return false;
        }

        @Override
        public String shareToLAN(GameType type, boolean allowCheats) {
            return null;
        }
    }

    private static final class Manager implements ICommandManager {
        final Map<String, ICommand> commands = new HashMap<String, ICommand>();

        @Override
        public int executeCommand(ICommandSender sender, String rawCommand) {
            throw new UnsupportedOperationException("the runner dispatches itself");
        }

        @Override
        public List<String> getTabCompletions(ICommandSender sender, String input, BlockPos pos) {
            return Collections.emptyList();
        }

        @Override
        public List<ICommand> getPossibleCommands(ICommandSender sender) {
            return Collections.emptyList();
        }

        @Override
        public Map<String, ICommand> getCommands() {
            return commands;
        }
    }

    private File previousConfig;

    @BeforeEach
    void reset() {
        ToolkitState.resetForTesting();
        ToolkitLog.startCaptureForTesting();
        previousConfig = ToolkitConfigLoader.getConfigDirectory();
    }

    @AfterEach
    void restore() {
        GameObjects.set(ToolkitConfigLoader.class, "configDirectory", null, previousConfig);
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
    }

    @Test
    @DisplayName("a request runs as the server, is answered in the server inbox's folder, and names the server inbox")
    void runsAsTheServer(@TempDir File config) throws Exception {
        GameObjects.set(ToolkitConfigLoader.class, "configDirectory", null, config);
        assertTrue(ServerInbox.directory().mkdirs());
        assertTrue(new File(config, "inbox").mkdirs());
        ToolkitState.setServerInboxOpening(InboxOpening.server(0L, 0L, null));
        // The command inbox is open for a player too, so a record naming the wrong opening shows.
        ToolkitState.setInboxOpening(new InboxOpening(DEV, "Dev", 0L, 0L));
        ListeningServer server = GameObjects.allocate(ListeningServer.class);
        server.said = new ArrayList<String>();
        Manager manager = new Manager();
        manager.commands.put(DevToolCommand.NAME, new DevToolCommand());
        server.manager = manager;

        // entities needs a player sender, so it fails exactly when the server is the sender.
        InboxRequest request = InboxRequest.parse("s1", "entities 16");
        assertTrue(request.isAccepted());
        InboxDispatch.forServer().handle(server, request, CONTEXT);

        String answer = new String(Files.readAllBytes(new File(ServerInbox.directory(), "s1.result.json").toPath()),
                Charset.forName("UTF-8"));
        assertTrue(answer.contains("\"outcome\": \"failed\"") && answer.contains("requires a player sender"), answer);
        assertTrue(answer.contains("\"failureText\": \"") && !answer.contains("\"failureText\": \"\""), answer);
        assertFalse(new File(new File(config, "inbox"), "s1.result.json").exists(), "not in the command inbox's folder");
        assertEquals(1, server.said.size(), "the failure line was said to the server: " + server.said);
        assertTrue(server.said.get(0).contains("Inbox request 'entities' failed"), server.said.get(0));
        String failed = null;
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[INBOX]") && record.contains("action=failed")) {
                failed = record;
            }
        }
        assertTrue(failed != null && failed.contains("operator=server") && failed.contains("inbox=server")
                && failed.contains("failureText=") && !failed.contains("operator=Dev") && !failed.contains("operatorUuid"), String.valueOf(failed));
    }

    @Test
    @DisplayName("the command inbox's state never takes a server opening, so its code always has an opener's UUID")
    void commandInboxNeverHoldsAServerOpening() {
        try {
            ToolkitState.setInboxOpening(InboxOpening.server(0L, 0L, null));
        } catch (IllegalArgumentException expected) {
            assertEquals(null, ToolkitState.getInboxOpening());
            return;
        }
        throw new AssertionError("a server opening was taken as the command inbox's");
    }

    @Test
    @DisplayName("the server inbox's state never takes a player's opening, and keeps a server opening")
    void serverInboxNeverHoldsAPlayerOpening() {
        InboxOpening player = new InboxOpening(DEV, "Dev", 0L, 0L);
        try {
            ToolkitState.setServerInboxOpening(player);
            throw new AssertionError("a player's opening was taken as the server inbox's");
        } catch (IllegalArgumentException expected) {
            assertEquals(null, ToolkitState.getServerInboxOpening());
        }
        InboxOpening server = InboxOpening.server(5L, 6L, null);
        ToolkitState.setServerInboxOpening(server);
        assertEquals(server, ToolkitState.getServerInboxOpening());
        try {
            ToolkitState.setServerInboxOpening(player);
            throw new AssertionError("a player's opening replaced the server's");
        } catch (IllegalArgumentException expected) {
            assertEquals(server, ToolkitState.getServerInboxOpening(), "a refused opening changes nothing");
        }
        ToolkitState.setServerInboxOpening(null);
        assertEquals(null, ToolkitState.getServerInboxOpening(), "closing is allowed");
    }
}
