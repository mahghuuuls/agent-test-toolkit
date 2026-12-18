package com.mahghuuuls.agenttesttoolkit.command;

import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A refusal given through Forge's command event keeps the key of the error the mod gave. */
class EventRefusalTest {

    @Test
    @DisplayName("a command error has its key, a wrong usage the game's own, and any other error none")
    void keys() {
        CommandOutcome plain = CommandRunner.refusedByEvent(new CommandException("Vanilla XP is disabled."));
        assertFalse(plain.succeeded());
        assertEquals("Vanilla XP is disabled.", plain.getFailureKey());
        assertEquals("CommandException: Vanilla XP is disabled.", plain.getDetail());
        assertEquals("commands.generic.usage",
                CommandRunner.refusedByEvent(new WrongUsageException("mod.command.usage")).getFailureKey());
        CommandOutcome other = CommandRunner.refusedByEvent(new IllegalStateException("broken"));
        assertNull(other.getFailureKey());
        assertEquals("IllegalStateException: broken", other.getDetail());
    }
}
