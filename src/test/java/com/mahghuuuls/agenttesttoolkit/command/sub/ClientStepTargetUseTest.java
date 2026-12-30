package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.TestPlayers;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandDispatcher;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.PlayerActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import com.mahghuuuls.agenttesttoolkit.wait.ClientActionWait;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.ClientWaitDecision;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.PlayerNotFoundException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which player each part of a step uses after {@code client for}: the refusal checks, the
 * message and its token, what a bundle keeps of the step and waits on, and the selectors of
 * {@code face} and {@code expect=}. The command runs for real; only the game behind it is
 * replaced ({@link ClientStepAccess}), and every call into it says whose it was, so a step that
 * used its sender anywhere would show the sender's name.
 */
class ClientStepTargetUseTest {

    private static final UUID ALEX_ID = UUID.fromString("00000000-0000-0000-0000-00000000a1e0");
    private static final UUID BOB_ID = UUID.fromString("00000000-0000-0000-0000-00000000b0b0");

    private EntityPlayerMP alex;
    private EntityPlayerMP bob;
    private Recording game;
    private ClientSubCommand command;

    /** The game, recording whose each call was, with Bob online and every client allowing actions. */
    private final class Recording implements ClientStepAccess {
        final List<String> calls = new ArrayList<String>();
        final List<IMessage> sent = new ArrayList<IMessage>();
        Boolean allowed = Boolean.TRUE;
        boolean dead;
        String version = "1.11.0";
        TeleportPending.State teleport = TeleportPending.State.NONE;

        @Override
        public EntityPlayerMP findPlayer(MinecraftServer server, ICommandSender sender, String name)
                throws CommandException {
            if ("Bob".equals(name)) {
                return bob;
            }
            throw new PlayerNotFoundException("commands.generic.player.notFound", name);
        }

        @Override
        public ClientRequestGate.Facts facts(EntityPlayerMP player, String step) {
            calls.add("facts " + player.getName());
            return new ClientRequestGate.Facts(dead, false, true, allowed, version);
        }

        @Override
        public List<Entity> loadedTargets(MinecraftServer server, EntityPlayerMP player, String name) {
            calls.add("targets " + player.getName());
            return Collections.emptyList();
        }

        @Override
        public boolean isBlockLoaded(EntityPlayerMP player, BlockPos pos) {
            calls.add("block " + player.getName());
            return false;
        }

        @Override
        public TeleportPending.State teleport(EntityPlayerMP player) {
            calls.add("teleport " + player.getName());
            return teleport;
        }

        @Override
        public EntityPlayerMP online(MinecraftServer server, UUID player) {
            return BOB_ID.equals(player) ? bob : ALEX_ID.equals(player) ? alex : null;
        }

        @Override
        public void sayLate(MinecraftServer server, UUID requester, boolean request, String name, String reason) {
            calls.add("late " + name);
        }

        @Override
        public boolean isLocal(EntityPlayerMP player) {
            return false;
        }

        @Override
        public boolean send(EntityPlayerMP player, IMessage message) {
            calls.add("send " + player.getName());
            sent.add(message);
            return true;
        }
    }

    /** The console, which may send a step to a named player's client, and has no player of its own. */
    private static final ICommandSender CONSOLE_LIKE = new ICommandSender() {
        @Override
        public String getName() {
            return "Alex";
        }

        @Override
        public boolean canUseCommand(int permLevel, String commandName) {
            return true;
        }

        @Override
        public World getEntityWorld() {
            return null;
        }

        @Override
        public MinecraftServer getServer() {
            return null;
        }
    };

    @BeforeEach
    void setUp() {
        alex = TestPlayers.player("Alex", ALEX_ID);
        bob = TestPlayers.player("Bob", BOB_ID);
        game = new Recording();
        command = new ClientSubCommand(game);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        // A run still waiting is cancelled and leaves the shared scheduler, so no other test meets it.
        ClientReports.loggedOut(BOB_ID);
        ClientReports.loggedOut(ALEX_ID);
        for (int i = 0; i < 3 && Bundles.scheduler().activeCount() > 0; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        ToolkitLog.stopCaptureForTesting();
    }

    private static String[] words(String line) {
        return line.split(" ");
    }

    private static String requested() {
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[CLIENT_ACTION]")) {
                return line;
            }
        }
        return "";
    }

    /** Whose each recorded call was: the names alone. */
    private List<String> whose() {
        List<String> names = new ArrayList<String>();
        for (String call : game.calls) {
            names.add(call.substring(call.indexOf(' ') + 1));
        }
        return names;
    }

    /** Every call into the game was about Bob, and there was at least one. */
    private void assertOnlyBob() {
        assertFalse(game.calls.isEmpty());
        for (String name : whose()) {
            assertEquals("Bob", name, game.calls.toString());
        }
    }

    /** Runs these lines as the steps of one quiet bundle run by Alex, through the scheduler, as the game does. */
    private BundleExecution runInBundle(String... lines) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        for (String line : lines) {
            commands.add(new BundleCommand(line, 0));
        }
        final List<String> failures = new ArrayList<String>();
        BundleExecution run = new BundleExecution(new BundleDefinition("two_clients", null, false, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String line) {
                        try {
                            command.execute(null, alex, words(line));
                            return CommandOutcome.success();
                        } catch (CommandException e) {
                            failures.add(e.getMessage());
                            return CommandOutcome.failure(e.getMessage());
                        }
                    }
                }, () -> RecordContext.Snapshot.NONE);
        run.bindOperator(ALEX_ID, false, null);
        // Quiet, so the replies to Alex, who has no connection here, are counted and dropped.
        run.setQuiet(true);
        Bundles.scheduler().submit(run);
        Bundles.scheduler().tick(new BundleRecorder());
        return run;
    }

    @Test
    @DisplayName("a forwarded player action is checked for, sent to, and recorded as the target, named with its forwarder")
    void playerActionUsesTarget() throws Exception {
        command.execute(null, CONSOLE_LIKE, words("for Bob select 3"));
        assertEquals(Arrays.asList("facts Bob", "send Bob"), game.calls);
        PlayerActionRequest sent = (PlayerActionRequest) game.sent.get(0);
        assertEquals("Alex", sent.getForwardedBy());
        assertEquals(32, sent.getToken().length(), "the step's own token");
        String record = requested();
        assertTrue(record.contains("player=Bob"), record);
        assertTrue(record.contains("playerUuid=" + BOB_ID), record);
        assertTrue(record.contains("forwardedBy=Alex"), record);
    }

    @Test
    @DisplayName("a quoted key name of several words is one name, for a client that reads it")
    void quotedName() throws Exception {
        CommandException refused = assertThrows(CommandException.class,
                () -> command.execute(null, CONSOLE_LIKE, words("for Bob key \"Open Skill GUI\" press")));
        assertEquals(ClientSubCommand.KEY_NO_CLIENT, refused.getMessage());
        game.version = "1.16.0";
        assertThrows(CommandException.class, () -> command.execute(null, CONSOLE_LIKE, words("for Bob key \"Open Skill GUI\" press")));
        assertTrue(game.sent.isEmpty());
        command.execute(null, CONSOLE_LIKE, words("for Bob key key.jump press"));
        game.version = "1.17.0";
        command.execute(null, CONSOLE_LIKE, words("for Bob key \"Open Skill GUI\" press"));
        assertEquals(2, game.sent.size());
    }

    @Test
    @DisplayName("a refusal is the target's and names it")
    void refusalNamesTarget() {
        game.allowed = Boolean.FALSE;
        CommandException refused = assertThrows(CommandException.class,
                () -> command.execute(null, alex, words("for Bob use")));
        assertEquals(ClientSubCommand.KEY_NOT_ALLOWED, refused.getMessage());
        assertEquals("Bob", refused.getErrorObjects()[0]);
        assertEquals(Collections.singletonList("Bob"), whose());
    }

    @Test
    @DisplayName("a player who is not online is refused devtool.client.noPlayer, naming them")
    void noPlayer() {
        CommandException refused = assertThrows(CommandException.class,
                () -> command.execute(null, alex, words("for Carol close")));
        assertEquals(ClientSubCommand.KEY_NO_PLAYER, refused.getMessage());
        assertEquals("Carol", refused.getErrorObjects()[0]);
        assertTrue(game.calls.isEmpty());
    }

    @Test
    @DisplayName("face and expect resolve their selectors as the target")
    void selectorsAsTarget() {
        assertThrows(CommandException.class, () -> command.execute(null, alex, words("for Bob face @e[c=1]")));
        assertThrows(CommandException.class, () -> command.execute(null, alex, words("for Bob face block 1 2 3")));
        runInBundle("for Bob use expect=@e[type=minecraft:cow,c=1]");
        assertOnlyBob();
        assertEquals(2, Collections.frequency(game.calls, "targets Bob"), "face's selector, then expect's");
        assertTrue(game.calls.contains("block Bob"));
    }

    @Test
    @DisplayName("in a bundle the target's step is kept and waited on as the target's, and its loss names the target")
    void waitOnTarget() {
        BundleExecution run = runInBundle("for Bob key key.sneak hold 100 wait=done");
        assertTrue(run.isWaiting(), "parked on Bob's answer");
        assertOnlyBob();
        assertTrue(game.calls.contains("send Bob"));
        assertNotNull(ClientReports.latestHold(run, BOB_ID, "key.sneak"), "kept under the target");
        assertNull(ClientReports.latestHold(run, ALEX_ID, "key.sneak"), "never under the sender");
        ClientReports.loggedOut(BOB_ID);
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(run.isFinished());
        assertEquals("devtool.wait.cancelled: player=Bob", run.getFirstFailureDetail());
        String await = "";
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[AWAIT]")) {
                await = line;
            }
        }
        assertTrue(await.contains("reason=" + ClientActionWait.REASON_TARGET_LOST), await);
        assertTrue(await.contains("player=Bob"), await);
    }

    @Test
    @DisplayName("a respawn takes wait=done in a bundle and is kept by its step and request tick, as its answers carry no token")
    void respawnWaits() {
        game.dead = true;
        BundleExecution run = runInBundle("for Bob respawn wait=done");
        assertTrue(run.isWaiting());
        assertOnlyBob();
        ClientActionRequest sent = (ClientActionRequest) game.sent.get(0);
        assertEquals("respawn", sent.getStep());
        assertEquals("Alex", sent.getForwardedBy());
        assertNotNull(ClientActionWait.forToken(BOB_ID, ClientCapabilities.answerKey("respawn", 0L, ""),
                ClientWaitDecision.MODE_DONE, null), "kept under the key the respawn's answer carries");
        assertTrue(requested().contains("wait=done"), requested());
    }

    @Test
    @DisplayName("a forwarded close is refused as the target's, naming it")
    void closeRefusalNamesTarget() {
        game.allowed = Boolean.FALSE;
        CommandException refused = assertThrows(CommandException.class,
                () -> command.execute(null, alex, words("for Bob close")));
        assertEquals(ClientSubCommand.KEY_NOT_ALLOWED, refused.getMessage());
        assertEquals("Bob", refused.getErrorObjects()[0]);
        assertOnlyBob();
        assertTrue(game.sent.isEmpty());
    }

    @Test
    @DisplayName("a respawn with wait= outside a bundle is refused before anything is sent")
    void respawnWaitOutsideBundle() {
        game.dead = true;
        CommandException refused = assertThrows(CommandException.class,
                () -> command.execute(null, alex, words("respawn wait=done")));
        assertEquals(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, refused.getMessage());
        assertFalse(game.calls.contains("send Alex"));
    }

    @Test
    @DisplayName("a quit takes no wait, so its words stay the step's and it is the usage")
    void quitTakesNoWait() {
        assertThrows(CommandException.class, () -> command.execute(null, alex, words("quit wait=done")));
        assertTrue(game.sent.isEmpty());
    }
}
