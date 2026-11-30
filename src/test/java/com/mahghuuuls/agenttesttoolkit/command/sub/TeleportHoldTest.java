package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.TestPlayers;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandDispatcher;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.QuietScope;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.InputRequest;
import com.mahghuuuls.agenttesttoolkit.net.PlayerActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import com.mahghuuuls.agenttesttoolkit.wait.ClientActionWait;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.DeferredSends;
import com.mahghuuuls.agenttesttoolkit.wait.ServerSeenDecision;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.PlayerNotFoundException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A step asked while a teleport of its player waits for the client's confirmation: a turn held on
 * the server, its bundle parked on it, sent once the teleport is settled with the ticks it waited in
 * its record, failed after the longest hold with a late line to whoever asked, dropped when its
 * player leaves, and its entity found when it is sent; every other step of that player held behind
 * it in order. And {@code wait=server}, wired from the step's words to the wait that compares the
 * server's view. The command runs for real; only the game behind it and the teleport are replaced.
 */
class TeleportHoldTest {

    private static final UUID ALEX_ID = UUID.fromString("00000000-0000-0000-0000-00000000a1e1");

    private EntityPlayerMP alex;
    private Game game;
    private ClientSubCommand command;
    private final List<String> failures = new ArrayList<String>();

    /** The game: Alex online with a 1.11.0 client, and a teleport state the test sets. */
    private final class Game implements ClientStepAccess {
        final List<String> calls = new ArrayList<String>();
        final List<IMessage> sent = new ArrayList<IMessage>();
        final List<String> late = new ArrayList<String>();
        TeleportPending.State teleport = TeleportPending.State.NONE;
        boolean online = true;
        /** A close was sent and has not been answered, as the server's outstanding close says. */
        boolean closePending;

        @Override
        public EntityPlayerMP findPlayer(MinecraftServer server, ICommandSender sender, String name)
                throws CommandException {
            if ("Alex".equals(name)) {
                return alex;
            }
            throw new PlayerNotFoundException("commands.generic.player.notFound", name);
        }

        @Override
        public ClientRequestGate.Facts facts(EntityPlayerMP player, String step) {
            return new ClientRequestGate.Facts(false, false, true, Boolean.TRUE, "1.11.0",
                    closePending && "close".equals(step));
        }

        @Override
        public List<Entity> loadedTargets(MinecraftServer server, EntityPlayerMP player, String name) {
            calls.add("targets");
            return Collections.emptyList();
        }

        @Override
        public boolean isBlockLoaded(EntityPlayerMP player, BlockPos pos) {
            return true;
        }

        @Override
        public TeleportPending.State teleport(EntityPlayerMP player) {
            return teleport;
        }

        @Override
        public EntityPlayerMP online(MinecraftServer server, UUID player) {
            return online && ALEX_ID.equals(player) ? alex : null;
        }

        @Override
        public void sayLate(MinecraftServer server, UUID requester, boolean request, String name, String reason) {
            late.add(requester + " " + request + " " + name + " " + reason);
        }

        @Override
        public boolean isLocal(EntityPlayerMP player) {
            return false;
        }

        @Override
        public boolean send(EntityPlayerMP player, IMessage message) {
            calls.add("send");
            sent.add(message);
            if (message instanceof ClientActionRequest) {
                closePending = true;
            }
            return true;
        }
    }

    /** The console, which sends a step to Alex's client by name and takes the replies a test cannot. */
    private static final ICommandSender CONSOLE = new ICommandSender() {
        @Override
        public String getName() {
            return "Server";
        }

        @Override
        public boolean canUseCommand(int permLevel, String commandName) {
            return true;
        }

        @Override
        public net.minecraft.world.World getEntityWorld() {
            return null;
        }

        @Override
        public MinecraftServer getServer() {
            return null;
        }

        @Override
        public void sendMessage(net.minecraft.util.text.ITextComponent component) {
        }
    };

    private static final TeleportPending.State PENDING = TeleportPending.State.PENDING;
    private static final TeleportPending.State NONE = TeleportPending.State.NONE;

    /** One tick of the held steps, with this teleport state and Alex online as the game says. */
    private void holdTick(final TeleportPending.State state) {
        DeferredSends.tick(new DeferredSends.Probe() {
            @Override
            public boolean online(UUID player) {
                return game.online;
            }

            @Override
            public TeleportPending.State teleport(UUID player) {
                return state;
            }
        });
    }

    @BeforeEach
    void setUp() {
        alex = TestPlayers.player("Alex", ALEX_ID);
        game = new Game();
        command = new ClientSubCommand(game);
        failures.clear();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        DeferredSends.loggedOut(ALEX_ID);
        ClientReports.loggedOut(ALEX_ID);
        for (int i = 0; i < 3 && Bundles.scheduler().activeCount() > 0; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        ToolkitLog.stopCaptureForTesting();
    }

    private static String[] words(String line) {
        return line.split(" ");
    }

    private static String last(String type) {
        String found = "";
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[" + type + "]")) {
                found = line;
            }
        }
        return found;
    }

    private static List<String> requested() {
        List<String> out = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("action=requested")) {
                out.add(line);
            }
        }
        return out;
    }

    /** Runs a line as a single inbox request by Alex: quiet, so the replies to Alex are dropped. */
    private void asRequest(String line) throws CommandException {
        QuietScope.enter(QuietScope.REQUEST);
        try {
            command.execute(null, alex, words(line));
        } finally {
            QuietScope.exit();
        }
    }

    private BundleExecution runInBundle(String... lines) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        for (String line : lines) {
            commands.add(new BundleCommand(line, 0));
        }
        BundleExecution run = new BundleExecution(new BundleDefinition("turns", null, false, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String line) {
                        if (line.startsWith("say ")) {
                            failures.add("ran " + line);
                            return CommandOutcome.success();
                        }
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
        run.setQuiet(true);
        Bundles.scheduler().submit(run);
        Bundles.scheduler().tick(new BundleRecorder());
        return run;
    }

    @Test
    @DisplayName("with no teleport pending a turn is sent at once with heldForTeleport=0, and unknown when the server cannot tell")
    void notPending() throws Exception {
        command.execute(null, CONSOLE, words("for Alex look 0 -90"));
        assertEquals(1, game.sent.size());
        assertTrue(last("CLIENT_ACTION").contains("heldForTeleport=0"), last("CLIENT_ACTION"));
        game.teleport = TeleportPending.State.UNKNOWN;
        command.execute(null, CONSOLE, words("for Alex look 0 90"));
        assertEquals(2, game.sent.size());
        assertTrue(last("CLIENT_ACTION").contains("heldForTeleport=unknown"), last("CLIENT_ACTION"));
    }

    @Test
    @DisplayName("a select alone is no turn: sent at once without heldForTeleport, whatever the teleport")
    void selectNotHeld() throws Exception {
        game.teleport = PENDING;
        command.execute(null, CONSOLE, words("for Alex select 3"));
        assertEquals(1, game.sent.size());
        assertFalse(last("CLIENT_ACTION").contains("heldForTeleport"), last("CLIENT_ACTION"));
    }

    @Test
    @DisplayName("a look after a tp in the same tick is held, its bundle parked, and sent once the teleport is settled")
    void heldThenSent() {
        game.teleport = PENDING;
        BundleExecution run = runInBundle("look 0 -90", "say after");
        assertTrue(run.isWaiting(), "parked on the held turn");
        assertTrue(game.sent.isEmpty(), "nothing sent while the teleport is pending");
        holdTick(PENDING);
        Bundles.scheduler().tick(new BundleRecorder());
        holdTick(NONE);
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(game.sent.isEmpty(), "one clear tick end is not settled");
        assertFalse(failures.contains("ran say after"), "the next step waits for the turn");
        holdTick(NONE);
        assertEquals(1, game.sent.size(), "sent once");
        assertTrue(game.sent.get(0) instanceof InputRequest);
        assertTrue(last("CLIENT_ACTION").contains("heldForTeleport=3"), last("CLIENT_ACTION"));
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(last("AWAIT").contains("heldForTeleport=3"), last("AWAIT"));
        assertTrue(last("AWAIT").contains("outcome=satisfied"), last("AWAIT"));
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(failures.contains("ran say after"), failures.toString());
        holdTick(NONE);
        assertEquals(1, game.sent.size(), "never sent twice");
    }

    @Test
    @DisplayName("a teleport still pending after 40 ticks fails the step with devtool.client.teleportPending, and nothing is sent")
    void heldTooLong() {
        game.teleport = PENDING;
        BundleExecution run = runInBundle("look 0 -90");
        for (int i = 0; i < DeferredSends.MAX_HOLD_TICKS; i++) {
            holdTick(PENDING);
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertTrue(game.sent.isEmpty());
        assertTrue(run.isFinished(), "the step failed and the bundle ended");
        assertTrue(run.getFirstFailureDetail().startsWith(DeferredSends.KEY_TELEPORT_PENDING),
                run.getFirstFailureDetail());
        String refused = last("CLIENT_ACTION");
        assertTrue(refused.contains("action=refused") && refused.contains("reason=teleportPending")
                && refused.contains("heldForTeleport=40"), refused);
        assertTrue(game.late.isEmpty(), "a bundle's failure is its own, not a late line");
    }

    @Test
    @DisplayName("a single inbox request's turn held too long is told later to whoever asked, as a failure line")
    void requestToldLate() throws Exception {
        game.teleport = PENDING;
        asRequest("look 0 -90");
        assertTrue(game.sent.isEmpty());
        for (int i = 0; i < DeferredSends.MAX_HOLD_TICKS; i++) {
            holdTick(PENDING);
        }
        assertTrue(game.sent.isEmpty());
        assertEquals(Collections.singletonList(ALEX_ID + " true client look " + DeferredSends.KEY_TELEPORT_PENDING),
                game.late);
        assertTrue(last("CLIENT_ACTION").contains("reason=teleportPending"), last("CLIENT_ACTION"));
    }

    @Test
    @DisplayName("look then use as two single requests: the use is held behind the look and reaches the client after it")
    void requestsKeepOrder() throws Exception {
        game.teleport = PENDING;
        asRequest("look 0 -90");
        game.teleport = NONE;
        asRequest("use route=queue");
        asRequest("select 2");
        assertTrue(game.sent.isEmpty(), "every step of the player waits behind the held turn");
        holdTick(PENDING);
        holdTick(NONE);
        assertTrue(game.sent.isEmpty());
        holdTick(NONE);
        assertEquals(3, game.sent.size());
        assertTrue(game.sent.get(0) instanceof InputRequest, "the look first");
        assertTrue(game.sent.get(1) instanceof InputRequest, "the queued use");
        assertTrue(game.sent.get(2) instanceof PlayerActionRequest, "the select");
        List<String> requested = requested();
        assertTrue(requested.get(0).contains("step=look") && requested.get(0).contains("heldForTeleport=3"),
                requested.toString());
        assertTrue(requested.get(1).contains("step=use") && requested.get(1).contains("heldForTeleport=3"),
                requested.toString());
        assertTrue(requested.get(2).contains("step=select"), requested.toString());
    }

    @Test
    @DisplayName("a close held behind a turn goes after it with heldForTeleport; a second close is refused busy late, when released")
    void closeHeldBehindTurn() throws Exception {
        game.teleport = PENDING;
        asRequest("look 0 -90");
        asRequest("close");
        asRequest("close");
        assertTrue(game.sent.isEmpty(), "both closes wait behind the turn");
        holdTick(NONE);
        holdTick(NONE);
        assertEquals(2, game.sent.size(), "the look, then the first close");
        assertTrue(game.sent.get(1) instanceof ClientActionRequest);
        assertEquals("close", ((ClientActionRequest) game.sent.get(1)).getStep());
        List<String> requested = requested();
        assertTrue(requested.get(1).contains("step=close") && requested.get(1).contains("heldForTeleport=2"),
                requested.toString());
        assertEquals(Collections.singletonList(ALEX_ID + " true client close " + ClientSubCommand.KEY_BUSY),
                game.late, "the second close refused when released, with the key it would have had at once");
    }

    @Test
    @DisplayName("face resolves its entity when it is sent, not when it is asked, and a missing one fails the step then")
    void faceResolvedAtSend() {
        game.teleport = PENDING;
        BundleExecution run = runInBundle("face @e[type=minecraft:cow,c=1]");
        assertFalse(game.calls.contains("targets"), "not looked up while held");
        holdTick(NONE);
        holdTick(NONE);
        assertTrue(game.calls.contains("targets"), "looked up at the send");
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(run.isFinished());
        assertTrue(run.getFirstFailureDetail().startsWith(ClientSubCommand.KEY_NO_TARGET), run.getFirstFailureDetail());
        assertTrue(game.sent.isEmpty());
    }

    @Test
    @DisplayName("the player leaving drops the held turn: a bundle's wait is cancelled, a request's asker told targetLost")
    void playerLeaves() throws Exception {
        game.teleport = PENDING;
        BundleExecution run = runInBundle("look 0 -90 wait=done");
        game.online = false;
        holdTick(NONE);
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(game.sent.isEmpty());
        assertTrue(run.isFinished());
        assertTrue(run.getFirstFailureDetail().startsWith("devtool.wait.cancelled"), run.getFirstFailureDetail());
        assertTrue(game.late.isEmpty());

        game.online = true;
        asRequest("look 0 -90");
        DeferredSends.loggedOut(ALEX_ID);
        assertEquals(Collections.singletonList(ALEX_ID + " true client look " + ClientActionWait.REASON_TARGET_LOST),
                game.late);
    }

    @Test
    @DisplayName("a held look with wait=server parks on one limit: the hold's, and the answer's waitTicks after it")
    void heldWaitServer() {
        game.teleport = PENDING;
        BundleExecution run = runInBundle("look 0 -90 wait=server waitTicks=5");
        holdTick(NONE);
        holdTick(NONE);
        assertEquals(1, game.sent.size());
        int ticks = 0;
        while (!run.isFinished() && ticks < 100) {
            Bundles.scheduler().tick(new BundleRecorder());
            ticks++;
        }
        assertTrue(run.getFirstFailureDetail().startsWith("devtool.wait.timeout"), run.getFirstFailureDetail());
        String await = last("AWAIT");
        assertTrue(await.contains("timeoutTicks=" + (DeferredSends.MAX_HOLD_TICKS + 1 + 5)), await);
        assertTrue(await.contains("mode=server") && await.contains("heldForTeleport=2"), await);
    }

    @Test
    @DisplayName("wait=server on select is recorded, parks the bundle, and without an answer times out as a wait=server")
    void selectWaitServer() {
        BundleExecution run = runInBundle("select 3 wait=server waitTicks=3");
        assertTrue(run.isWaiting());
        assertTrue(last("CLIENT_ACTION").contains("wait=server"), last("CLIENT_ACTION"));
        for (int i = 0; i < 4; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertTrue(run.isFinished());
        assertTrue(run.getFirstFailureDetail().startsWith("devtool.wait.timeout"), run.getFirstFailureDetail());
        assertTrue(last("AWAIT").contains("mode=server"), last("AWAIT"));
        assertFalse(last("AWAIT").contains(ServerSeenDecision.KEY_SERVER_MISMATCH), "no answer is not a mismatch");
    }
}
