package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The screenshot command's version check: the client's hello against what its {@code hide}
 * needs, by the same rule the client steps' {@code screenshotHide} follows.
 */
class ScreenshotVersionTest {

    private static final PictureOptions NONE = PictureOptions.parseText("");

    @Test
    @DisplayName("toasts or a list needs 1.9.0, chat or hud alone 1.8.0, nothing left out any toolkit")
    void versionByHide() {
        Object[] toasts = ScreenshotSubCommand.tooOld("Dev", "1.8.0", "toasts", NONE);
        assertEquals("Dev (client toolkit 1.8.0, this screenshot needs 1.9.0)", toasts[0]);
        assertEquals("1.9.0", ScreenshotSubCommand.tooOld("Dev", "1.8.0", "chat,hud", NONE)[2],
                "a list a 1.8.0 client cannot read");
        assertNull(ScreenshotSubCommand.tooOld("Dev", "1.8.0", "chat", NONE), "1.8.0 values stay");
        assertNull(ScreenshotSubCommand.tooOld("Dev", "1.9.0", "chat,toasts", NONE));
        assertEquals("1.8.0", ScreenshotSubCommand.tooOld("Dev", "1.7.0", "hud", NONE)[2]);
        assertEquals("Dev (client toolkit none, this screenshot needs 1.8.0)",
                ScreenshotSubCommand.tooOld("Dev", null, "chat", NONE)[0], "no hello yet");
        assertNull(ScreenshotSubCommand.tooOld("Dev", null, "", NONE), "nothing left out: the 1.7.0 bytes");
    }

    private static CommandException refusal(String line) {
        ToolkitLog.startCaptureForTesting();
        try {
            return assertThrows(CommandException.class,
                    () -> new ScreenshotSubCommand().execute(null, null, line.split(" ")), line);
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
    }

    @Test
    @DisplayName("a refused label is written as an ERROR; a wrong option beside it is only the usage")
    void labelRefusal() {
        ToolkitLog.startCaptureForTesting();
        try {
            assertThrows(CommandException.class, () -> new ScreenshotSubCommand().execute(null, null, new String[] {"a.b"}));
            assertEquals(1, ToolkitLog.capturedForTesting().size());
            assertTrue(ToolkitLog.capturedForTesting().get(0).contains("message=\"Screenshot label refused\" detail=a.b"),
                    ToolkitLog.capturedForTesting().get(0));
            assertThrows(WrongUsageException.class,
                    () -> new ScreenshotSubCommand().execute(null, null, new String[] {"a.b", "hide=nope"}));
            assertEquals(1, ToolkitLog.capturedForTesting().size());
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
    }

    @Test
    @DisplayName("hide and the options are read in any order, each once, after the positional words")
    void words() {
        // A label that is refused shows that every word after it was read.
        for (String line : new String[] {"a! hide=hud find=#FF0000 region=0,0,1,1", "a! region=0,0,1,1 hide=hud find=#FF0000",
                "a! 5 Steve find=#FF0000 tolerance=3 hide=chat"}) {
            CommandException stopped = refusal(line);
            assertFalse(stopped instanceof WrongUsageException, line);
            assertTrue(stopped.getMessage().contains("label"), line);
        }
        for (String line : new String[] {"a hide=hud hide=hud", "a hide=", "a region=0,0,1", "a tolerance=3",
                "a other=1", "a 5 Steve 6 region=0,0,1,1"}) {
            assertTrue(refusal(line) instanceof WrongUsageException, line);
        }
    }

    @Test
    @DisplayName("a measurement needs a 1.14.0 client, whatever is left out")
    void versionByMeasurement() {
        PictureOptions region = PictureOptions.parseText("region=0,0,1,1");
        assertEquals("1.14.0", ScreenshotSubCommand.tooOld("Dev", "1.13.0", "", region)[2]);
        assertEquals("1.14.0", ScreenshotSubCommand.tooOld("Dev", "1.8.0", "toasts", region)[2]);
        assertNull(ScreenshotSubCommand.tooOld("Dev", "1.14.0", "toasts", region));
    }
}
