package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.command.StatePlaceholderSource;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.session.SessionManager;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.server.dedicated.DedicatedServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The inbox opener as operator: when an inbox run binds the player who
 * opened the inbox, at its start and after a step that started a session, and when it does not.
 */
class InboxOpenerBindTest {

    private static final UUID OPENER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final RecordContext.Snapshot SNAPSHOT = new RecordContext.Snapshot(RecordContext.SERVER, 11L);
    private static final ContextSource CONTEXT = new ContextSource() {
        @Override
        public RecordContext.Snapshot snapshot() {
            return SNAPSHOT;
        }
    };
    private static final RunOrigin INBOX = new RunOrigin("Opener", RunOrigin.INBOX, 2, "r1");

    /**
     * Fills placeholders from the toolkit's state, as the server does, and plays the session
     * steps on the session manager, so a step's text can start a session or bind a player.
     */
    private static final class SessionDispatcher implements CommandDispatcher {
        final List<String> dispatched = new ArrayList<String>();

        @Override
        public String resolve(String command) throws PlaceholderException {
            return Placeholders.substitute(command, new StatePlaceholderSource());
        }

        @Override
        public CommandOutcome dispatch(String command) {
            dispatched.add(command);
            if (command.startsWith("devtool session start ")) {
                SessionManager.start(command.substring("devtool session start ".length()), SNAPSHOT);
            } else if ("devtool session operator Other".equals(command)) {
                SessionManager.bindOperator(OTHER, "Other", SNAPSHOT);
            }
            return CommandOutcome.success();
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

    private static BundleExecution run(SessionDispatcher dispatcher, RunOrigin origin, UUID runsAs, String... steps) {
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        for (String step : steps) {
            commands.add(new BundleCommand(step, 0));
        }
        BundleExecution execution = new BundleExecution(
                new BundleDefinition("bind_test", null, true, false, commands), dispatcher, CONTEXT);
        execution.setOrigin(origin);
        execution.bindOperator(runsAs, false, null);
        int safety = 0;
        while (!execution.isFinished() && safety++ < 20) {
            execution.onTick();
            execution.advance(new BundleRecorder());
        }
        assertTrue(execution.isFinished());
        return execution;
    }

    private static List<String> operatorRecords() {
        List<String> out = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[OPERATOR]")) {
                out.add(line);
            }
        }
        return out;
    }

    private static void openInbox() {
        ToolkitState.setInboxOpening(new InboxOpening(OPENER, "Opener", 0L, 0L));
    }

    @Test
    @DisplayName("each condition of the bind is needed: an inbox run, as the opener, a session, nobody bound")
    void bindConditions() {
        assertTrue(BundleExecution.bindsOpener(INBOX, OPENER, OPENER, true, false));
        assertFalse(BundleExecution.bindsOpener(null, OPENER, OPENER, true, false), "no origin");
        assertFalse(BundleExecution.bindsOpener(new RunOrigin("Opener", RunOrigin.CHAT, 2), OPENER, OPENER, true, false),
                "typed in chat");
        assertFalse(BundleExecution.bindsOpener(new RunOrigin("Opener", RunOrigin.NESTED, 2, "r1"), OPENER, OPENER,
                true, false), "a nested run");
        assertFalse(BundleExecution.bindsOpener(INBOX, null, OPENER, true, false), "a run that acts as no player");
        assertFalse(BundleExecution.bindsOpener(INBOX, OPENER, null, true, false), "the inbox closed");
        assertFalse(BundleExecution.bindsOpener(INBOX, OTHER, OPENER, true, false), "a run as someone else");
        assertFalse(BundleExecution.bindsOpener(INBOX, OPENER, OPENER, false, false), "no session");
        assertFalse(BundleExecution.bindsOpener(INBOX, OPENER, OPENER, true, true), "someone already bound");
    }

    @Test
    @DisplayName("a run the server inbox started, with the server as sender, binds nobody though the command inbox is open")
    void serverSenderBindsNobody() {
        openInbox();
        SessionManager.start("t", SNAPSHOT);
        List<BundleCommand> commands = new ArrayList<BundleCommand>();
        commands.add(new BundleCommand("say ${operator.name}", 0));
        SessionDispatcher dispatcher = new SessionDispatcher();
        BundleExecution execution = new BundleExecution(
                new BundleDefinition("bind_test", null, false, false, commands), dispatcher, CONTEXT);
        execution.setOrigin(new RunOrigin("Server", RunOrigin.INBOX, 2, "s1"));
        // As the server inbox's run is told who it acts as: the sender is the server itself.
        com.mahghuuuls.agenttesttoolkit.command.sub.RunSubCommand.bindOperator(execution,
                GameObjects.allocate(DedicatedServer.class), null);
        execution.onTick();
        execution.advance(new BundleRecorder());

        assertTrue(execution.isFinished());
        assertEquals(null, execution.getOperator(), "the server is no player");
        assertEquals(null, ToolkitState.getOperator(), "nobody bound");
        assertEquals(1, execution.getFailed(), "the operator placeholder stays unbound, as from the console");
        assertTrue(dispatcher.dispatched.isEmpty());
    }

    @Test
    @DisplayName("session start then say ${operator.name}: the line names the opener, and the binding says by=inbox")
    void bindsAfterSessionStart() {
        openInbox();
        SessionDispatcher dispatcher = new SessionDispatcher();

        BundleExecution execution = run(dispatcher, INBOX, OPENER, "devtool session start t", "say ${operator.name}");

        assertEquals(0, execution.getFailed());
        assertEquals(Arrays.asList("devtool session start t", "say Opener"), dispatcher.dispatched);
        List<String> bound = operatorRecords();
        assertEquals(1, bound.size(), "one binding: " + bound);
        assertTrue(bound.get(0).contains("action=bound") && bound.get(0).contains("name=Opener")
                && bound.get(0).contains("by=inbox"), bound.get(0));
    }

    @Test
    @DisplayName("a session active before the run: the opener is bound at its start, before the first step")
    void bindsAtStart() {
        openInbox();
        SessionManager.start("t", SNAPSHOT);
        SessionDispatcher dispatcher = new SessionDispatcher();

        run(dispatcher, INBOX, OPENER, "say ${operator.name}");

        assertEquals(Arrays.asList("say Opener"), dispatcher.dispatched);
        assertEquals(OPENER, ToolkitState.getOperator().getUuid());
    }

    @Test
    @DisplayName("an explicit session operator step replaces the inbox's binding from the next step")
    void explicitBindReplaces() {
        openInbox();
        SessionDispatcher dispatcher = new SessionDispatcher();

        run(dispatcher, INBOX, OPENER, "devtool session start t", "devtool session operator Other", "say ${operator.name}");

        assertEquals("say Other", dispatcher.dispatched.get(2));
        List<String> bound = operatorRecords();
        assertEquals(2, bound.size(), bound.toString());
        assertTrue(bound.get(1).contains("name=Other") && bound.get(1).contains("replaced=Opener")
                && !bound.get(1).contains("by=inbox"), bound.get(1));
    }

    @Test
    @DisplayName("nobody bound already: an operator bound before the run is kept, and a chat run binds nobody")
    void keepsAnExistingBindingAndIgnoresChat() {
        openInbox();
        SessionManager.start("t", SNAPSHOT);
        SessionManager.bindOperator(OTHER, "Other", SNAPSHOT);
        SessionDispatcher dispatcher = new SessionDispatcher();

        run(dispatcher, INBOX, OPENER, "say ${operator.name}");
        assertEquals(Arrays.asList("say Other"), dispatcher.dispatched);

        ToolkitState.resetForTesting();
        openInbox();
        SessionDispatcher chat = new SessionDispatcher();
        run(chat, new RunOrigin("Opener", RunOrigin.CHAT, 2), OPENER, "devtool session start t");
        assertEquals(null, ToolkitState.getOperator(), "a run typed in chat binds nobody");
    }
}
