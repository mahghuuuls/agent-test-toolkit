package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The words and the record of {@code heldslot}; the packet and the client's side need a game. */
class HeldSlotSubCommandTest {

    @Test
    @DisplayName("slots 0 to 8; 9, -1 and a word are refused, and so is a missing or an extra word")
    void words() throws Exception {
        assertEquals(0, HeldSlotSubCommand.parseSlot("0"));
        assertEquals(8, HeldSlotSubCommand.parseSlot("8"));
        assertThrows(CommandException.class, () -> HeldSlotSubCommand.parseSlot("9"));
        assertThrows(CommandException.class, () -> HeldSlotSubCommand.parseSlot("-1"));
        assertThrows(CommandException.class, () -> HeldSlotSubCommand.parseSlot("three"));
        HeldSlotSubCommand command = new HeldSlotSubCommand();
        assertThrows(WrongUsageException.class, () -> command.execute(null, null, new String[] {"Alex"}));
        assertThrows(WrongUsageException.class, () -> command.execute(null, null, new String[] {"Alex", "1", "2"}));
    }

    @Test
    @DisplayName("HELD_SLOT names the player, both slots and the item now held")
    void record() {
        LogRecord record = HeldSlotSubCommand.record(RecordContext.Snapshot.NONE, "Alex", 2, 3, "minecraft:bow");
        assertEquals("Alex", record.getFields().get("player"));
        assertEquals("2", record.getFields().get("from"));
        assertEquals("3", record.getFields().get("to"));
        assertEquals("minecraft:bow", record.getFields().get("item"));
    }
}
