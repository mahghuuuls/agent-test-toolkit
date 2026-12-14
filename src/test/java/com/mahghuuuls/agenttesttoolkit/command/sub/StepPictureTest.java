package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.TestPlayers;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandDispatcher;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.TeleportPending;
import com.mahghuuuls.agenttesttoolkit.wait.DeferredSends;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import com.mahghuuuls.agenttesttoolkit.wait.ScreenshotWait;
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
 * A picture a client step asks with {@code screenshot=} inside a bundle run is kept for
 * {@code await screenshot}, as one {@code devtool screenshot} asks is: under the step's label and
 * request tick, settled by the client's report of that player, label and tick, the latest under a
 * label winning. A client too old to report it is refused at the wait, at once, naming its version
 * and 1.13.0. The command runs for real; only the game behind it is replaced.
 */
class StepPictureTest {

    private static final UUID ALEX_ID = UUID.fromString("00000000-0000-0000-0000-0000000a1e13");

    private EntityPlayerMP alex;
    private ClientSubCommand command;
    private String clientVersion;
    /** Whether a teleport of Alex waits for the client's confirmation, which holds a turn. */
    private TeleportPending.State teleport;
    private final List<IMessage> sent = new ArrayList<IMessage>();
    private final List<String> failures = new ArrayList<String>();

    /** The game: Alex online, with a client of the version the test sets. */
    private final ClientStepAccess game = new ClientStepAccess() {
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
            return new ClientRequestGate.Facts(false, false, true, Boolean.TRUE, clientVersion);
        }

        @Override
        public List<Entity> loadedTargets(MinecraftServer server, EntityPlayerMP player, String name) {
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
            return ALEX_ID.equals(player) ? alex : null;
        }

        @Override
        public void sayLate(MinecraftServer server, UUID requester, boolean request, String name, String reason) {
        }

        @Override
        public boolean isLocal(EntityPlayerMP player) {
            return false;
        }

        @Override
        public boolean send(EntityPlayerMP player, IMessage message) {
            sent.add(message);
            return true;
        }
    };

    @BeforeEach
    void setUp() {
        alex = TestPlayers.player("Alex", ALEX_ID);
        command = new ClientSubCommand(game);
        clientVersion = "1.13.0";
        teleport = TeleportPending.State.NONE;
        sent.clear();
        failures.clear();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        // Alex leaving cancels the parked step, so the run ends before the next test's starts.
        DeferredSends.loggedOut(ALEX_ID);
        ClientReports.loggedOut(ALEX_ID);
        for (int i = 0; i < 10 && Bundles.scheduler().activeCount() > 0; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        ToolkitLog.stopCaptureForTesting();
    }

    /** The last line of every test bundle: a step that waits, so the run stays open and keeps its pictures. */
    private static final String PARK = "click slot 0 wait=done";
    /** A test line, {@code picture <label>}: the run keeps a picture as devtool screenshot keeps one. */
    private static final String PICTURE = "picture";

    /** The await command, with Alex as the only player online and the client version the test sets. */
    private final AwaitSubCommand await = new AwaitSubCommand(new AwaitSubCommand.PictureClients() {
        @Override
        public EntityPlayerMP online(MinecraftServer server, UUID player) {
            return ALEX_ID.equals(player) ? alex : null;
        }

        @Override
        public String helloVersion(EntityPlayerMP player) {
            return clientVersion;
        }
    });

    /**
     * Submits a bundle whose lines run as Alex's client steps, a failure going on to the next line,
     * then {@link #PARK}; and runs it until it parks there.
     */
    private BundleExecution runInBundle(String... lines) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        for (String line : lines) {
            commands.add(new BundleCommand(line, 0));
        }
        commands.add(new BundleCommand(PARK, 0));
        BundleExecution run = new BundleExecution(new BundleDefinition("pictures", null, false, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String line) {
                        String[] words = line.split(" ");
                        try {
                            if ("await".equals(words[0])) {
                                await.execute(null, alex, Arrays.copyOfRange(words, 1, words.length));
                            } else if (PICTURE.equals(words[0])) {
                                // What devtool screenshot keeps in the run, without its network send.
                                ClientReports.requestedPicture(Bundles.scheduler().getCurrentExecution(), ALEX_ID,
                                        "Alex", false, words[1], alex.world.getTotalWorldTime());
                            } else {
                                command.execute(null, alex, words);
                            }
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
        for (int i = 0; i <= lines.length + 1 && !run.isWaiting(); i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertTrue(run.isWaiting() && !run.isFinished(), "parked on the last step, so its pictures are kept");
        return run;
    }

    @Test
    @DisplayName("a click's screenshot= in a run is kept under its label and request tick, and the client's report of it settles the wait")
    void clickPictureKeptAndSettled() {
        BundleExecution run = runInBundle("click slot 0 screenshot=s1 screenshotDelay=5");
        assertTrue(failures.isEmpty(), failures.toString());
        assertEquals(2, sent.size(), "the click, then the parking step");
        ScreenshotWait wait = ScreenshotWait.forLatest(run, "s1");
        assertNotNull(wait, "kept for await screenshot");
        assertTrue(wait.isFromStep());
        assertEquals(ALEX_ID, wait.getPlayer());
        long requestTick = alex.world.getTotalWorldTime();

        ClientReports.pictureReported(ALEX_ID, "s1", requestTick + 1, true, "screenshots/s1-1.png", 4L, null);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus(), "another request tick");
        ClientReports.pictureReported(ALEX_ID, "s2", requestTick, true, "screenshots/s2-0.png", 4L, null);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(2).getStatus(), "another label");
        ClientReports.pictureReported(ALEX_ID, "s1", requestTick, true, "screenshots/s1-0.png", 4L, null);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(3).getStatus());
    }

    @Test
    @DisplayName("a hover's picture is kept; a failed report fails the wait with devtool.screenshot.failed")
    void hoverPictureFailed() {
        BundleExecution run = runInBundle("hover 10 10 screenshot=h1");
        ScreenshotWait wait = ScreenshotWait.forLatest(run, "h1");
        assertNotNull(wait);
        ClientReports.pictureReported(ALEX_ID, "h1", alex.world.getTotalWorldTime(), false, "", 4L, "noFile");
        WaitCondition.Poll poll = wait.poll(1);
        assertEquals(WaitCondition.Status.FAILED, poll.getStatus());
        assertEquals(ScreenshotWait.KEY_FAILED, poll.getKey());
    }

    @Test
    @DisplayName("a refused step keeps no picture, while the same run's sent step does")
    void refusedKeepsNothing() {
        clientVersion = "1.12.0";
        BundleExecution run = runInBundle("hover 10 10 shift screenshot=k1", "hover 10 10 screenshot=k2");
        assertEquals(1, failures.size(), "a hover with keys is refused to a 1.12.0 client: " + failures);
        assertEquals(2, sent.size(), "the plain hover and the parking step; the refused hover was not sent");
        assertNull(ScreenshotWait.forLatest(run, "k1"), "a refused step asked no picture");
        assertNotNull(ScreenshotWait.forLatest(run, "k2"));
    }

    @Test
    @DisplayName("an older client's step picture is still kept, so the wait can be refused at once rather than time out")
    void olderClientKept() {
        clientVersion = "1.12.0";
        BundleExecution run = runInBundle("click slot 0 screenshot=old");
        ScreenshotWait wait = ScreenshotWait.forLatest(run, "old");
        assertNotNull(wait);
        assertTrue(wait.isFromStep());
        assertEquals(ScreenshotSubCommand.KEY_NO_REPORT, ScreenshotSubCommand.reportRefusal("1.12.0", wait.isFromStep()));
    }

    @Test
    @DisplayName("the latest picture asked under a label is the one awaited, whichever way it was asked")
    void latestWins() {
        BundleExecution run = runInBundle("click slot 0 screenshot=same");
        ClientReports.requestedPicture(run, ALEX_ID, "Alex", false, "same", 500L);
        ScreenshotWait byCommand = ScreenshotWait.forLatest(run, "same");
        assertFalse(byCommand.isFromStep(), "devtool screenshot's request replaced the step's");
        ClientReports.requestedStepPicture(run, ALEX_ID, "Alex", false, "click@600#t", "same", 600L);
        ScreenshotWait step = ScreenshotWait.forLatest(run, "same");
        assertTrue(step.isFromStep());
        ClientReports.pictureReported(ALEX_ID, "same", 500L, true, "screenshots/same-500.png", 4L, null);
        assertEquals(WaitCondition.Status.PENDING, step.poll(1).getStatus(), "the replaced request's report");
        ClientReports.pictureReported(ALEX_ID, "same", 600L, true, "screenshots/same-600.png", 4L, null);
        assertEquals(WaitCondition.Status.SATISFIED, step.poll(2).getStatus());
    }

    @Test
    @DisplayName("a step's picture can be awaited from a 1.13.0 client; an older one is refused noReport naming its version and 1.13.0")
    void reportRefusal() {
        assertNull(ScreenshotSubCommand.reportRefusal("1.13.0", true));
        assertNull(ScreenshotSubCommand.reportRefusal("1.13.1", true));
        assertEquals(ScreenshotSubCommand.KEY_NO_REPORT, ScreenshotSubCommand.reportRefusal("1.12.0", true));
        assertEquals(ScreenshotSubCommand.KEY_NO_REPORT, ScreenshotSubCommand.reportRefusal(null, true));
        assertNull(ScreenshotSubCommand.reportRefusal("1.12.0", false), "a devtool screenshot picture keeps 1.10.0");

        Object[] step = ScreenshotSubCommand.reportRefusalArguments("Alex", "1.12.0", true);
        assertEquals("Alex (client toolkit 1.12.0, reporting a client step's picture needs 1.13.0)", step[0]);
        assertEquals("1.12.0", step[1]);
        assertEquals("1.13.0", step[2]);
        Object[] old = ScreenshotSubCommand.reportRefusalArguments("Alex", null, false);
        assertEquals("Alex (client toolkit none, reporting a picture needs 1.10.0)", old[0],
                "the devtool screenshot refusal's text as before");
    }

    @Test
    @DisplayName("the missing-label refusal says the wait tracks devtool screenshot and client steps' screenshot= in this run")
    void missingLabelText() {
        String text = AwaitSubCommand.noPictureText("h1");
        assertTrue(text.startsWith("[DevToolkit] No screenshot labelled h1 was requested in this bundle"), text);
        assertTrue(text.contains("devtool screenshot"), text);
        assertTrue(text.contains("client step's screenshot="), text);
        assertTrue(text.contains("this run"), text);
    }

    @Test
    @DisplayName("await screenshot on a 1.12.0 client's step picture fails at once with noReport and the step-picture error")
    void awaitOlderStepPicture() {
        clientVersion = "1.12.0";
        runInBundle("click slot 0 screenshot=oldstep", "await screenshot oldstep");
        assertEquals(Collections.singletonList(ScreenshotSubCommand.KEY_NO_REPORT), failures,
                "a 1.12.0 client reports devtool screenshot pictures, so only the step-picture rule refuses it");
        String error = errorRecord();
        assertTrue(error.contains("does not report a client step's picture"), error);
        assertTrue(error.contains("Alex (client toolkit 1.12.0, reporting a client step's picture needs 1.13.0)"),
                error);
    }

    @Test
    @DisplayName("await screenshot on a 1.9.0 client's devtool picture: the record names 1.10.0, as the message does")
    void awaitOlderCommandPicture() {
        clientVersion = "1.9.0";
        runInBundle(PICTURE + " oldcmd", "await screenshot oldcmd");
        assertEquals(Collections.singletonList(ScreenshotSubCommand.KEY_NO_REPORT), failures);
        String error = errorRecord();
        assertTrue(error.contains("Screenshot cannot be awaited, the client does not report pictures"), error);
        assertTrue(error.contains("Alex (client toolkit 1.9.0, reporting a picture needs 1.10.0)"), error);
    }

    @Test
    @DisplayName("await screenshot on a 1.13.0 client's step picture parks the run on the picture")
    void awaitStepPictureParks() {
        BundleExecution run = runInBundle("click slot 0 screenshot=newstep", "await screenshot newstep");
        assertTrue(failures.isEmpty(), failures.toString());
        assertEquals(1, sent.size(), "parked on the await, before the parking step");
        ClientReports.pictureReported(ALEX_ID, "newstep", alex.world.getTotalWorldTime(), true,
                "screenshots/newstep-0.png", 4L, null);
        for (int i = 0; i < 5 && sent.size() < 2; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertEquals(2, sent.size(), "the saved picture let the run go on to the parking step");
        assertFalse(run.isFinished());
    }

    @Test
    @DisplayName("the command refuses await screenshot of a label this run never asked, naming both ways to ask")
    void awaitMissingLabel() {
        runInBundle("await screenshot nothing");
        assertEquals(Collections.singletonList(AwaitSubCommand.noPictureText("nothing")), failures);
    }

    @Test
    @DisplayName("a second picture of one label in one tick is refused before it is sent, after a step's or devtool's")
    void sameLabelSameTickRefused() throws CommandException {
        runInBundle("click slot 0 screenshot=dup", "click slot 1 screenshot=dup", PICTURE + " cmd",
                "hover 10 10 screenshot=cmd");
        assertEquals(java.util.Arrays.asList(ScreenshotSubCommand.KEY_LABEL_IN_USE, ScreenshotSubCommand.KEY_LABEL_IN_USE),
                failures, "a key a bundle can tolerate");
        assertEquals(2, sent.size(), "the first click and the parking step; neither refused step was sent");
        CommandException refused = assertThrows(CommandException.class,
                () -> ScreenshotSubCommand.refuseIfAsked(alex, "dup", 0L), "devtool screenshot after the step's picture is refused too");
        assertEquals(ScreenshotSubCommand.KEY_LABEL_IN_USE, refused.getMessage());
        assertEquals(java.util.Arrays.<Object>asList("Alex", "dup", 0L), java.util.Arrays.asList(refused.getErrorObjects()));
        assertEquals("[DevToolkit] A screenshot labelled dup was already asked of Alex in this tick (requestTick 0); a second"
                + " one would share its file and its report. Use another label, or ask it in a later tick.",
                String.format(langText(ScreenshotSubCommand.KEY_LABEL_IN_USE), refused.getErrorObjects()),
                "the language file's text, with the player, the label and the tick");
        ScreenshotSubCommand.refuseIfAsked(alex, "dup", 1L);
        ScreenshotSubCommand.refuseIfAsked(alex, "other", 0L);
    }

    @Test
    @DisplayName("a held turn whose picture label was taken in its tick meanwhile is refused at its deferred send, never sent")
    void heldStepRefusedAtSend() {
        teleport = TeleportPending.State.PENDING;
        runInBundle("click slot 0 screenshot=held", "look 10 20 screenshot=held");
        assertTrue(failures.isEmpty(), "the look was held, not refused, when asked: " + failures);
        assertEquals(1, sent.size(), "only the click went out");
        teleport = TeleportPending.State.NONE;
        DeferredSends.Probe settled = new DeferredSends.Probe() {
            @Override
            public boolean online(UUID player) {
                return true;
            }

            @Override
            public TeleportPending.State teleport(UUID player) {
                return TeleportPending.State.NONE;
            }
        };
        for (int i = 0; i <= DeferredSends.SETTLE_TICKS; i++) {
            DeferredSends.tick(settled);
        }
        assertEquals(1, sent.size(), "the look was refused at its send, not sent");
        boolean recorded = false;
        for (String record : ToolkitLog.capturedForTesting()) {
            recorded |= record.contains("Screenshot label already asked in this tick") && record.contains("label=held");
        }
        assertTrue(recorded, ToolkitLog.capturedForTesting().toString());
    }

    /** A text of the mod's language file. */
    private static String langText(String key) {
        try {
            for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(
                    "src/main/resources/assets/agenttesttoolkit/lang/en_us.lang"), java.nio.charset.StandardCharsets.UTF_8)) {
                if (line.startsWith(key + "=")) {
                    return line.substring(key.length() + 1);
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        throw new AssertionError("no " + key + " in the language file");
    }

    /** The await refusal's ERROR record, written before the bundle's own record of the failed line. */
    private static String errorRecord() {
        String found = null;
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[ERROR]") && record.contains("Screenshot cannot be awaited")) {
                found = record;
            }
        }
        assertNotNull(found, ToolkitLog.capturedForTesting().toString());
        return found;
    }
}
