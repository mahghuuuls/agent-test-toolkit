package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.inspect.Assertions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import com.mahghuuuls.agenttesttoolkit.wait.ClientReports;
import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What {@code assert picture} compares, and when it has nothing to compare. */
class PictureAssertsTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private BundleExecution run;

    @BeforeEach
    void start() {
        ToolkitLog.startCaptureForTesting();
        run = new BundleExecution(new BundleDefinition("pictures", null, true,
                Collections.singletonList(new BundleCommand("say hi", 0))),
                command -> CommandOutcome.success(), () -> RecordContext.Snapshot.NONE);
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static PictureReport measured(String label, long tick, int red, String hash) {
        PictureReport report = new PictureReport(label, tick, 3);
        report.addColor(0xFF0000, red, red == 0 ? "" : "1,2,3,4");
        report.setHash(hash);
        return report;
    }

    private void picture(String label, long tick, int red, String hash) {
        ClientReports.requestedPicture(run, PLAYER, "Steve", false, label, tick);
        ClientReports.pictureMeasured(PLAYER, measured(label, tick, red, hash));
        ClientReports.pictureReported(PLAYER, label, tick, true, label + ".png", 5L, null);
    }

    private static LogRecord record() {
        return LogRecord.of(EventType.ASSERT);
    }

    private Assertions.Result check(String line) throws CommandException {
        return PictureAsserts.check(run, line.split(" "), record());
    }

    private void refused(String line) {
        CommandException stopped = assertThrows(CommandException.class, () -> check(line), line);
        assertEquals(PictureAsserts.KEY_NOT_MEASURED, stopped.getMessage(), line);
    }

    @Test
    @DisplayName("a count passes from min to max, both included; an absent colour counts 0")
    void color() throws CommandException {
        picture("bar", 1L, 400, HASH);
        assertTrue(check("picture bar color #FF0000 min 400 max 400").passed());
        assertTrue(check("picture bar color #ff0000 min 1").passed(), "small letters are the same colour");
        assertFalse(check("picture bar color #FF0000 min 401").passed());
        assertFalse(check("picture bar color #FF0000 min 0 max 399").passed());
        picture("empty", 2L, 0, HASH);
        assertTrue(check("picture empty color #FF0000 min 0 max 0").passed());

        LogRecord record = record();
        PictureAsserts.check(run, "picture bar color #FF0000 min 1".split(" "), record);
        String line = record.render();
        assertTrue(line.contains("predicate=picture.color label=bar color=#FF0000 tolerance=3 boxGui=1,2,3,4"), line);
    }

    @Test
    @DisplayName("two regions are the same by their hash alone")
    void same() throws CommandException {
        picture("a", 1L, 1, HASH);
        picture("b", 2L, 2, HASH);
        picture("c", 3L, 1, HASH.replace('0', '1'));
        assertTrue(check("picture a same b").passed());
        assertFalse(check("picture a same c").passed());
    }

    @Test
    @DisplayName("no picture, no report yet, no such colour, no region, or outside a bundle: not measured")
    void notMeasured() {
        refused("picture none color #FF0000 min 1");
        picture("a", 1L, 1, "");
        refused("picture a color #00FF00 min 0");
        refused("picture a same a");
        ClientReports.requestedPicture(run, PLAYER, "Steve", false, "late", 2L);
        ClientReports.pictureMeasured(PLAYER, measured("late", 2L, 1, HASH));
        refused("picture late color #FF0000 min 1");
        assertThrows(CommandException.class,
                () -> PictureAsserts.check(null, "picture a color #FF0000 min 1".split(" "), record()));
    }

    @Test
    @DisplayName("a measurement counts only from the asked player, for the latest picture under the label")
    void whose() throws CommandException {
        ClientReports.requestedPicture(run, PLAYER, "Steve", false, "a", 1L);
        ClientReports.pictureMeasured(OTHER, measured("a", 1L, 9, HASH));
        ClientReports.pictureMeasured(PLAYER, measured("a", 7L, 9, HASH));
        ClientReports.pictureReported(PLAYER, "a", 1L, true, "a.png", 5L, null);
        refused("picture a color #FF0000 min 0");
        ClientReports.pictureMeasured(PLAYER, measured("a", 1L, 9, HASH));
        refused("picture a color #FF0000 min 0");
        picture("a", 8L, 4, HASH);
        assertEquals("4", check("picture a color #FF0000 min 4").getObserved());
        ClientReports.requestedPicture(run, PLAYER, "Steve", false, "a", 9L);
        refused("picture a color #FF0000 min 4");
    }

    @Test
    @DisplayName("other forms are wrong usage, before any picture is looked for")
    void forms() {
        for (String line : new String[] {"picture", "picture a", "picture a color", "picture a color #FF0000",
                "picture a color red min 1", "picture a color #FF0000 max 1", "picture a color #FF0000 min 1 max",
                "picture a color #FF0000 min 1 min 2", "picture a same", "picture a same b c",
                "picture a colour #FF0000 min 1"}) {
            assertThrows(WrongUsageException.class, () -> check(line), line);
        }
        assertThrows(CommandException.class, () -> check("picture a color #FF0000 min 5 max 4"));
        assertThrows(CommandException.class, () -> check("picture a color #FF0000 min -1"));
    }
}
