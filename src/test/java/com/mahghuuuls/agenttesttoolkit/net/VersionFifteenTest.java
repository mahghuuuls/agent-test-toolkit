package com.mahghuuuls.agenttesttoolkit.net;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a 1.15.0 client reports, by the version the server said hello with. */
class VersionFifteenTest {

    private static Map<String, String> look() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("focus", "false");
        fields.put("gameFocus", "true");
        fields.put("mouseHeld", "false");
        fields.put("endedHold", "key.sneak");
        return fields;
    }

    @Test
    @DisplayName("mouseHeld and endedHold go to a 1.15.0 server only, and such a server reads the report")
    void mouseHeld() {
        assertEquals("1.15.0", ToolkitChannel.versionText(ToolkitChannel.VERSION_1_15_0));
        assertEquals(look(), ClientActionReport.fieldsFor("1.15.0", look()));
        for (String older : new String[] {"1.14.0", "1.13.0", null}) {
            Map<String, String> sent = ClientActionReport.fieldsFor(older, look());
            assertFalse(sent.containsKey("mouseHeld"), String.valueOf(older));
            assertFalse(sent.containsKey("endedHold"), String.valueOf(older));
            assertEquals("false", sent.get("focus"), "the rest is sent to " + older);
        }
        ClientActionReport report = new ClientActionReport("look", "done", "", "", "",
                "0123456789abcdef0123456789abcdef", 5L).withFields(look());
        assertTrue(report.isValid());
    }

    @Test
    @DisplayName("a hover may answer twice, so its start is taken; a click may not")
    void hoverAnswersTwice() {
        assertTrue(ClientCapabilities.answersTwice("hover"));
        assertFalse(ClientCapabilities.answersTwice("click"));
    }
}
