package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import com.mahghuuuls.agenttesttoolkit.inspect.ItemSnapshots;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an inbox takes of the phase and item steps, and when an expectation is met. */
class PhaseAndItemStepsTest {

    @Test
    @DisplayName("an inbox runs both steps, and shows the form for wrong words")
    void inbox() {
        for (String line : new String[] {"phase start load", "phase stop load", "item snapshot a", "item snapshot a Steve",
                "item compare a Steve expect=same"}) {
            InboxRequest request = InboxRequest.parse("r", line);
            assertTrue(request.isAccepted(), line);
            assertEquals("devtool " + line, request.getCommandLine());
            assertFalse(request.isWaited());
        }
        for (String line : new String[] {"phase", "phase begin load", "phase start", "phase start a b", "item", "item drop a",
                "item compare", "item compare a b c d"}) {
            InboxRequest wrong = InboxRequest.parse("r", line);
            assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, wrong.getRefusal(), line);
            assertTrue(wrong.getDetail().startsWith("use: " + line.split(" ")[0] + " "), wrong.getDetail());
        }
    }

    @Test
    @DisplayName("expect=same needs both hands the same, expect=changed one changed, and neither takes an unreadable item")
    void expectations() {
        String same = ItemSubCommand.SAME;
        String changed = ItemSubCommand.CHANGED;
        String unreadable = ItemSubCommand.UNREADABLE;
        assertTrue(ItemSubCommand.meets(same, new String[] {same, same}));
        assertFalse(ItemSubCommand.meets(same, new String[] {same, changed}));
        assertFalse(ItemSubCommand.meets(same, new String[] {unreadable, same}));
        assertTrue(ItemSubCommand.meets(changed, new String[] {same, changed}));
        assertFalse(ItemSubCommand.meets(changed, new String[] {same, same}));
        assertFalse(ItemSubCommand.meets(changed, new String[] {changed, unreadable}));
    }

    @Test
    @DisplayName("an item that could not be read, then or now, is never the same")
    void unreadableItem() {
        ItemSnapshots.Form broken = ItemSnapshots.read("mod:bad", () -> {
            throw new AssertionError("no owner");
        });
        ItemSnapshots.Form fine = ItemSnapshots.read("mod:bad", NBTTagCompound::new);
        ToolkitLog.startCaptureForTesting();
        try {
            assertEquals("unreadable", ItemSubCommand.write(LogRecord.of(EventType.ITEM_COMPARE), broken, fine, null));
            assertEquals("unreadable", ItemSubCommand.write(LogRecord.of(EventType.ITEM_COMPARE), fine, broken, null));
            assertEquals("same", ItemSubCommand.write(LogRecord.of(EventType.ITEM_COMPARE), fine, fine, null));
            java.util.List<String> lines = ToolkitLog.capturedForTesting();
            assertTrue(lines.get(0).contains("outcome=unreadable unreadable=snapshot"), lines.get(0));
            assertTrue(lines.get(1).contains("outcome=unreadable unreadable=now"), lines.get(1));
            assertTrue(lines.get(1).contains("no owner"), lines.get(1));
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
    }
}
