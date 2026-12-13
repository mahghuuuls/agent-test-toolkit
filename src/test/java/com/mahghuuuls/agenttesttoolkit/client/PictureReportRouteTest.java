package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which server a client tells how a picture went: a {@code devtool screenshot} picture to a 1.10.0
 * server or later, a client step's picture only to a 1.13.0 server or later, since an older server
 * never asked for it, and a picture taken at a menu to none. And when a step's answer says its
 * picture will never come ({@code picture=notAsked}), and to which servers that is said.
 */
class PictureReportRouteTest {

    @Test
    @DisplayName("a client step's picture goes only to a 1.13.0 server")
    void stepPictures() {
        assertTrue(ScreenshotTaker.Report.STEP.goesTo("1.13.0"));
        assertTrue(ScreenshotTaker.Report.STEP.goesTo("1.13.4"));
        assertFalse(ScreenshotTaker.Report.STEP.goesTo("1.12.0"), "a 1.12.0 server gets nothing new");
        assertFalse(ScreenshotTaker.Report.STEP.goesTo("1.10.0"));
        assertFalse(ScreenshotTaker.Report.STEP.goesTo(null), "no hello, no report");
    }

    @Test
    @DisplayName("a devtool screenshot picture keeps going to a 1.10.0 server; a menu's picture goes nowhere")
    void otherPictures() {
        assertTrue(ScreenshotTaker.Report.COMMAND.goesTo("1.10.0"));
        assertTrue(ScreenshotTaker.Report.COMMAND.goesTo("1.13.0"));
        assertFalse(ScreenshotTaker.Report.COMMAND.goesTo("1.9.0"));
        assertFalse(ScreenshotTaker.Report.COMMAND.goesTo(null));
        assertFalse(ScreenshotTaker.Report.NONE.goesTo("1.13.0"));
    }

    @Test
    @DisplayName("each way of asking a picture is routed: the server's request, a step's after-picture, a hover's, a menu's")
    void eachEntryRouted() {
        ScreenshotTaker taker = new ScreenshotTaker(null, null);
        ScreenshotRequest request = new ScreenshotRequest("s1", 0, 5L);
        ScreenshotTaker.Taken ignored = (saved, file, reason) -> { };
        taker.receive(request);
        taker.takeAfterStep(request);
        taker.takeForStep(request, ignored);
        taker.takeLocal(request, ignored);
        assertEquals(Arrays.asList(ScreenshotTaker.Report.COMMAND, ScreenshotTaker.Report.STEP,
                ScreenshotTaker.Report.STEP, ScreenshotTaker.Report.NONE), taker.routesArriving());
    }

    @Test
    @DisplayName("an answer says picture=notAsked only for a step refused or failed before its picture was handed over")
    void noPictureComing() {
        assertTrue(Asked.noPictureComing("s1", false, "refused", false), "a click refused noButton");
        assertTrue(Asked.noPictureComing("s1", false, "failed", false), "a type that failed");
        assertFalse(Asked.noPictureComing("s1", true, "failed", false), "a key press failed notCounted after its picture was queued");
        assertFalse(Asked.noPictureComing("s1", true, "refused", false), "a queued press refused noFocus after its picture was queued");
        assertFalse(Asked.noPictureComing("s1", false, "failed", true), "a hover says how its own picture went");
        assertFalse(Asked.noPictureComing("s1", false, "done", false));
        assertFalse(Asked.noPictureComing("s1", false, "started", false));
        assertFalse(Asked.noPictureComing("", false, "refused", false), "no picture asked");
    }

    @Test
    @DisplayName("the added picture=notAsked goes only to a 1.13.0 server; a hover's own picture field keeps going to 1.11.0 and later")
    void notAskedOnlyToNewServers() {
        java.util.Map<String, String> fields = new java.util.LinkedHashMap<String, String>();
        fields.put("screenshot", "s1");
        fields.put("picture", "notAsked");
        assertEquals("notAsked", PlayerInput.reportedFields(fields, true, "1.13.0").get("picture"));
        assertFalse(PlayerInput.reportedFields(fields, true, "1.12.0").containsKey("picture"), "a 1.12.0 server");
        assertFalse(PlayerInput.reportedFields(fields, true, "1.11.0").containsKey("picture"));
        assertEquals("notAsked", fields.get("picture"), "the client's own record keeps it");
        assertEquals("notAsked", PlayerInput.reportedFields(fields, false, "1.12.0").get("picture"),
                "a hover's own field, as before");
        assertFalse(PlayerInput.reportedFields(fields, false, "1.10.0").containsKey("picture"), "older than 1.11.0");
    }
}
