package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.session.SessionManager;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.util.text.ITextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code devtool session end} goes the way of {@code stop}: the same records and replies, with a
 * session and without one; the usage and the unknown-action message name it; and the {@code ERROR}
 * a step writes for want of a session names the command that starts one, the step as its detail.
 */
class SessionEndTest {

    /** A console that keeps what it is told. */
    private static final class Console implements ICommandSender {
        final List<String> replies = new ArrayList<String>();

        @Override
        public String getName() {
            return "console";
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
        public Entity getCommandSenderEntity() {
            return null;
        }

        @Override
        public net.minecraft.server.MinecraftServer getServer() {
            return null;
        }

        @Override
        public void sendMessage(ITextComponent component) {
            replies.add(component.getUnformattedText());
        }
    }

    @BeforeEach
    void setUp() {
        ToolkitState.resetForTesting();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
    }

    /** The records and replies of one action on a session named {@code s1}, started first when asked. */
    private static List<String> run(String action, boolean withSession) throws CommandException {
        ToolkitState.resetForTesting();
        ToolkitLog.stopCaptureForTesting();
        ToolkitLog.startCaptureForTesting();
        if (withSession) {
            SessionManager.start("s1", com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE);
        }
        int before = ToolkitLog.capturedForTesting().size();
        Console console = new Console();
        new SessionSubCommand().execute(null, console, new String[] {action});
        List<String> out = new ArrayList<String>(
                ToolkitLog.capturedForTesting().subList(before, ToolkitLog.capturedForTesting().size()));
        out.addAll(console.replies);
        assertFalse(ToolkitState.hasActiveSession(), action + " leaves no session");
        return out;
    }

    @Test
    @DisplayName("end stops an active session with the same records and replies as stop, and answers the same with none")
    void endIsStop() throws CommandException {
        List<String> stopped = run("stop", true);
        assertTrue(stopped.contains("[DevToolkit] Session stopped: s1"), stopped.toString());
        assertTrue(stopped.size() >= 2, "a SESSION_STOP record and the reply: " + stopped);
        assertEquals(stopped, run("end", true));
        assertEquals(stopped, run("END", true), "read as stop is, whatever its case");

        List<String> none = run("stop", false);
        assertEquals(java.util.Collections.singletonList("[DevToolkit] No active session."), none);
        assertEquals(none, run("end", false));
    }

    @Test
    @DisplayName("the usage and the unknown-action message list end beside stop")
    void named() {
        assertTrue(new SessionSubCommand().getUsage().contains("|stop|end|"));
        CommandException unknown = assertThrows(CommandException.class,
                () -> new SessionSubCommand().execute(null, new Console(), new String[] {"finish"}));
        assertTrue(unknown.getMessage().contains("Expected start, stop, end, status or operator."), unknown.getMessage());
    }

    @Test
    @DisplayName("a step needing a session writes an ERROR whose message names devtool session start, the step as detail; key and text unchanged")
    void needsSessionError() {
        CommandException refused = assertThrows(CommandException.class,
                () -> SessionSubCommand.requireTestSession("ride mount"));
        assertEquals(SessionSubCommand.KEY_NONE, refused.getMessage());
        assertEquals("ride mount runs only in a test session; start one with devtool session start <name>",
                refused.getErrorObjects()[0]);
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals(1, records.size());
        assertEquals("[DevToolkit][ERROR] side=SERVER message=\"A test session is needed; start one with devtool"
                + " session start <name>\" detail=\"ride mount\"", records.get(0));
    }
}
