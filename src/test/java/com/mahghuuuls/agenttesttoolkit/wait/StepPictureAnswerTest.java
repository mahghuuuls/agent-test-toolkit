package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A client step's picture kept in a run is settled as failed by the step's own answer when that
 * answer says no picture was taken: refused, failed, a hover cut short before its picture, or a
 * picture that failed. So {@code await screenshot} fails at once rather than timing out. And a
 * second picture of one player, label and request tick is seen as asked already.
 */
class StepPictureAnswerTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000031");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000032");
    private static final String KEY = "click@100#0123456789abcdef";

    @BeforeEach
    void reset() {
        ClientReports.resetForTesting();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
        ClientReports.resetForTesting();
    }

    private static BundleExecution run() {
        return new BundleExecution(new BundleDefinition("pictures", null, true,
                Collections.singletonList(new BundleCommand("say hi", 0))),
                command -> CommandOutcome.success(), () -> RecordContext.Snapshot.NONE);
    }

    private static Map<String, String> fields(String... pairs) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            out.put(pairs[i], pairs[i + 1]);
        }
        return out;
    }

    /** A wait on a step's picture labelled {@code s1}, asked in a fresh run under {@link #KEY}. */
    private static ScreenshotWait stepPicture() {
        BundleExecution run = run();
        ClientReports.requestedStepPicture(run, PLAYER, "Steve", false, KEY, "s1", 100L);
        return ScreenshotWait.forLatest(run, "s1");
    }

    @Test
    @DisplayName("which answers say no picture was taken")
    void decision() {
        assertTrue(ClientReports.tookNoPicture(fields("picture", "notAsked")), "answered before its picture was asked");
        assertTrue(ClientReports.tookNoPicture(fields("picture", "failed")), "its picture failed");
        assertFalse(ClientReports.tookNoPicture(fields()), "a refused or failed answer alone says nothing of the picture");
        assertFalse(ClientReports.tookNoPicture(fields("picture", "saved")),
                "a hover judged failed after its picture was saved");
        assertFalse(ClientReports.tookNoPicture(null));
    }

    @Test
    @DisplayName("a step answered refused before its picture, saying picture=notAsked, fails the wait at once, naming the step's result and reason")
    void refusedStepFailsWait() {
        ScreenshotWait wait = stepPicture();
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        ClientReports.reported(PLAYER, KEY, "refused", "noButton", fields("picture", "notAsked"));
        WaitCondition.Poll poll = wait.poll(2);
        assertEquals(WaitCondition.Status.FAILED, poll.getStatus());
        assertEquals(ScreenshotWait.KEY_FAILED, poll.getKey());
        assertTrue(poll.getDetail().contains("step-refused:noButton"), poll.getDetail());
    }

    @Test
    @DisplayName("a hover cut short before its picture fails the wait")
    void hoverCutShort() {
        ScreenshotWait wait = stepPicture();
        ClientReports.reported(PLAYER, KEY, "failed", "replaced", fields("picture", "notAsked"));
        assertEquals(WaitCondition.Status.FAILED, wait.poll(1).getStatus());
    }

    @Test
    @DisplayName("a key press whose picture was already queued, answered failed notCounted, leaves the wait to the picture's report")
    void queuedKeyPressNotSettled() {
        ScreenshotWait wait = stepPicture();
        // The client hands a key press's picture over before the game counts the press, so the
        // answer says nothing of the picture, and the delayed picture comes after it.
        ClientReports.reported(PLAYER, KEY, "failed", "notCounted", fields("screenshot", "s1"));
        ClientReports.reported(PLAYER, KEY, "refused", "noFocus", fields("screenshot", "s1"));
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        ClientReports.pictureReported(PLAYER, "s1", 100L, true, "screenshots/s1-100.png", 4L, null);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus(), "the file exists, the wait passes");
    }

    @Test
    @DisplayName("a done answer, a saved hover's failed judgement, another step's or player's answer leave the wait to the picture's report")
    void otherAnswersLeaveIt() {
        ScreenshotWait wait = stepPicture();
        ClientReports.reported(PLAYER, KEY, "done", null, fields());
        ClientReports.reported(PLAYER, KEY, "failed", "noItem", fields("picture", "saved"));
        ClientReports.reported(PLAYER, "click@100#ffff", "refused", "noButton", fields("picture", "notAsked"));
        ClientReports.reported(OTHER, KEY, "refused", "noButton", fields("picture", "notAsked"));
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        ClientReports.pictureReported(PLAYER, "s1", 100L, true, "screenshots/s1-100.png", 4L, null);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus());
        ClientReports.reported(PLAYER, KEY, "failed", "replaced", fields("picture", "notAsked"));
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(3).getStatus(), "a settled picture stays settled");
    }

    @Test
    @DisplayName("a devtool screenshot picture is never settled by a step's answer")
    void commandPictureUntouched() {
        BundleExecution run = run();
        ClientReports.requestedPicture(run, PLAYER, "Steve", false, "s1", 100L);
        ScreenshotWait wait = ScreenshotWait.forLatest(run, "s1");
        ClientReports.reported(PLAYER, KEY, "refused", "noButton", fields("picture", "notAsked"));
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
    }

    @Test
    @DisplayName("a picture of one player, label and request tick kept by any run is asked already; any other is not")
    void askedAlready() {
        BundleExecution run = run();
        ClientReports.requestedPicture(run, PLAYER, "Steve", false, "s1", 100L);
        assertTrue(ClientReports.pictureAsked(PLAYER, "s1", 100L));
        assertFalse(ClientReports.pictureAsked(PLAYER, "s1", 101L), "a later tick");
        assertFalse(ClientReports.pictureAsked(PLAYER, "s2", 100L), "another label");
        assertFalse(ClientReports.pictureAsked(OTHER, "s1", 100L), "another player");
        ClientReports.requestedStepPicture(run(), OTHER, "Alex", false, KEY, "s3", 7L);
        assertTrue(ClientReports.pictureAsked(OTHER, "s3", 7L), "a step's picture in another run");
    }
}
