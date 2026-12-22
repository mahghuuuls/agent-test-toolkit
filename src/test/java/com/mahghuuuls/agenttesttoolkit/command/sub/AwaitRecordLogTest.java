package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandDispatcher;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogLineTap;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code await record} and {@code await log}, run as bundle steps through the scheduler as the game
 * runs them: the words (the time limit, the quoted text), a pass on a record written after the step,
 * a timeout naming what was waited for, and the refusals outside a bundle and for a client that
 * cannot watch its log.
 */
class AwaitRecordLogTest {

    private final AwaitSubCommand command = new AwaitSubCommand();
    private final List<String> failures = new ArrayList<String>();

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
        failures.clear();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        for (int i = 0; i < 3 && Bundles.scheduler().activeCount() > 0; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        ToolkitLog.stopCaptureForTesting();
    }

    private BundleExecution runInBundle(String... lines) {
        return runInBundle(CONSOLE, true, lines);
    }

    private BundleExecution runInBundle(final ICommandSender sender, boolean quiet, String... lines) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        for (String line : lines) {
            commands.add(new BundleCommand(line, 0));
        }
        BundleExecution run = new BundleExecution(new BundleDefinition("waits", null, false, commands),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String line) {
                        String[] words = line.split(" ");
                        try {
                            command.execute(null, sender, Arrays.copyOfRange(words, 2, words.length));
                            return CommandOutcome.success();
                        } catch (CommandException e) {
                            failures.add(e.getMessage());
                            return CommandOutcome.failure(e.getMessage());
                        }
                    }
                }, () -> RecordContext.Snapshot.NONE);
        run.setQuiet(quiet);
        Bundles.scheduler().submit(run);
        Bundles.scheduler().tick(new BundleRecorder());
        return run;
    }

    /** A console that logs what it is told, as a dedicated server logs what it says to its console. */
    private static final ICommandSender LOGGING_CONSOLE = new ICommandSender() {
        @Override
        public String getName() {
            return "Server";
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

        @Override
        public void sendMessage(net.minecraft.util.text.ITextComponent component) {
            org.apache.logging.log4j.LogManager.getLogger("minecraft/DedicatedServer")
                    .error(component.getUnformattedText());
        }
    };

    @Test
    @DisplayName("a wait the run cannot take (a second in one dispatch) is ended, so no appender or listener is left armed")
    void refusedParkEnds() {
        final List<String> thrown = new ArrayList<String>();
        BundleExecution run = new BundleExecution(new BundleDefinition("double", null, false,
                java.util.Collections.singletonList(new BundleCommand("double", 0))),
                new CommandDispatcher() {
                    @Override
                    public CommandOutcome dispatch(String line) {
                        try {
                            command.execute(null, CONSOLE, new String[] {"log", "server", "first", "3"});
                            command.execute(null, CONSOLE, new String[] {"log", "server", "second", "3"});
                        } catch (CommandException | RuntimeException e) {
                            thrown.add(e.getClass().getSimpleName());
                        }
                        return CommandOutcome.success();
                    }
                }, () -> RecordContext.Snapshot.NONE);
        run.setQuiet(true);
        Bundles.scheduler().submit(run);
        Bundles.scheduler().tick(new BundleRecorder());
        assertEquals(java.util.Collections.singletonList("IllegalStateException"), thrown);
        for (int i = 0; i < 5 && !run.isFinished(); i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertTrue(run.isFinished());
        assertFalse(LogLineTap.isArmed(), "the refused second watch was ended, and the first with its wait");
    }

    @Test
    @DisplayName("a log wait is not answered by its own reply, which the console logs")
    void ownReplyNotMatched() {
        BundleExecution run = runInBundle(LOGGING_CONSOLE, false, "devtool await log server never_written 3");
        assertTrue(run.isWaiting());
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(run.isWaiting(), "the reply naming the text did not answer the wait");
        for (int i = 0; i < 4; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertEquals("devtool.wait.timeout: waitedFor=never_written", run.getFirstFailureDetail());

        BundleExecution second = runInBundle(LOGGING_CONSOLE, false, "devtool await log server \"Waiting up\" 3");
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(second.isWaiting(), "a text the reply itself contains is not answered by the reply");
        for (int i = 0; i < 4; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertTrue(second.getFirstFailureDetail().startsWith("devtool.wait.timeout"), second.getFirstFailureDetail());
    }

    private static String lastAwait() {
        String found = "";
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[AWAIT]")) {
                found = line;
            }
        }
        return found;
    }

    @Test
    @DisplayName("a trailing number is the time limit, up to 6000; quotes around the text come off")
    void words() throws Exception {
        List<String> words = new ArrayList<String>(Arrays.asList("label=a", "40"));
        assertEquals(40, AwaitSubCommand.takeTimeout(words));
        assertEquals(Arrays.asList("label=a"), words);
        assertEquals(200, AwaitSubCommand.takeTimeout(new ArrayList<String>(Arrays.asList("label=a"))));
        assertEquals(6000, AwaitSubCommand.takeTimeout(new ArrayList<String>(Arrays.asList("6000"))));
        assertThrows(CommandException.class,
                () -> AwaitSubCommand.takeTimeout(new ArrayList<String>(Arrays.asList("6001"))));
        assertEquals("Saved screenshot", AwaitSubCommand.logText(Arrays.asList("\"Saved", "screenshot\"")));
        assertEquals("tick 40", AwaitSubCommand.logText(Arrays.asList("\"tick", "40\"")));
        assertEquals("joined the game", AwaitSubCommand.logText(Arrays.asList("joined", "the", "game")));
        assertNull(AwaitSubCommand.logText(new ArrayList<String>()));
        assertNull(AwaitSubCommand.logText(Arrays.asList("\"\"")));
        StringBuilder tooLong = new StringBuilder();
        for (int i = 0; i < 257; i++) {
            tooLong.append('a');
        }
        assertNull(AwaitSubCommand.logText(Arrays.asList(tooLong.toString())));
    }

    @Test
    @DisplayName("a client that cannot watch its log, without a hello or below 1.11.0, is refused noClientReport")
    void clientVersion() {
        assertEquals("devtool.await.noClientReport", AwaitSubCommand.KEY_NO_CLIENT_REPORT);
        assertEquals(AwaitSubCommand.KEY_NO_CLIENT_REPORT, AwaitSubCommand.clientWatchRefusal(null));
        assertEquals(AwaitSubCommand.KEY_NO_CLIENT_REPORT, AwaitSubCommand.clientWatchRefusal("1.10.0"));
        assertNull(AwaitSubCommand.clientWatchRefusal("1.11.0"));
        assertNull(AwaitSubCommand.clientWatchRefusal("1.12.0"));
    }

    @Test
    @DisplayName("typed outside a bundle, both waits are refused devtool.client.waitOutsideBundle")
    void outsideBundle() {
        CommandException record = assertThrows(CommandException.class,
                () -> command.execute(null, CONSOLE, new String[] {"record", "MARK"}));
        assertEquals(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, record.getMessage());
        CommandException wrong = assertThrows(CommandException.class,
                () -> command.execute(null, CONSOLE, new String[] {"record", "NO_SUCH_TYPE"}));
        assertEquals(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, wrong.getMessage(), "said before a wrong type is");
        CommandException log = assertThrows(CommandException.class,
                () -> command.execute(null, CONSOLE, new String[] {"log", "server", "x"}));
        assertEquals(ClientSubCommand.KEY_WAIT_OUTSIDE_BUNDLE, log.getMessage());
        assertFalse(LogLineTap.isArmed(), "nothing armed for a refused wait");
    }

    @Test
    @DisplayName("await record passes on a matching record written after it, with its type in the AWAIT record")
    void recordPasses() {
        BundleExecution run = runInBundle("devtool await record MARK label=ready 40");
        assertTrue(run.isWaiting());
        ToolkitLog.write(LogRecord.of(EventType.MARK).add("side", "SERVER").add("label", "other"));
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(run.isWaiting(), "another label does not answer it");
        ToolkitLog.write(LogRecord.of(EventType.MARK).add("side", "SERVER").add("worldTick", 15L).add("label", "ready"));
        Bundles.scheduler().tick(new BundleRecorder());
        assertTrue(run.isFinished());
        String await = lastAwait();
        assertTrue(await.contains("condition=record") && await.contains("outcome=satisfied")
                && await.contains("waitedFor=\"MARK label=ready\"") && await.contains("matchedType=MARK")
                && await.contains("matchedTick=15"), await);
    }

    @Test
    @DisplayName("await log server that never sees its text times out naming what it waited for, and the tap is disarmed")
    void logTimesOut() {
        BundleExecution run = runInBundle("devtool await log server never_written 3");
        assertTrue(run.isWaiting());
        assertTrue(LogLineTap.isArmed());
        for (int i = 0; i < 4; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        assertTrue(run.isFinished());
        assertEquals("devtool.wait.timeout: waitedFor=never_written", run.getFirstFailureDetail());
        String await = lastAwait();
        assertTrue(await.contains("condition=log") && await.contains("outcome=timedOut")
                && await.contains("waitedFor=never_written") && await.contains("source=server"), await);
        assertFalse(LogLineTap.isArmed(), "the appender left with the wait");
    }

    @Test
    @DisplayName("await log client without a player's 1.11.0 client is refused at once, and a bad record type with a message")
    void refusedAtOnce() {
        runInBundle("devtool await log client \"Saved screenshot\"", "devtool await record screenshot");
        assertEquals(AwaitSubCommand.KEY_NO_CLIENT_REPORT, failures.get(0));
        String await = lastAwait();
        assertTrue(await.contains("outcome=failed") && await.contains("key=devtool.await.noClientReport")
                && await.contains("condition=log") && await.contains("source=client")
                && await.contains("waitedFor=\"Saved screenshot\"") && await.contains("waitedTicks=0")
                && await.contains("index=0"), "a refused wait has its record too: " + await);
        assertTrue(failures.get(1).contains("No record type screenshot"), failures.toString());
    }
}
