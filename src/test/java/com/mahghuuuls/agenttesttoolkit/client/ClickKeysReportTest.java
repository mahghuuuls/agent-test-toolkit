package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The report a button or point click sends: its {@code keys} and {@code keysSeen} only to a
 * 1.13.0 server, the first whose clicks take modifier keys; a slot click's {@code keys=shift}
 * goes to every server as before, and the client's own record is not touched.
 */
class ClickKeysReportTest {

    private static Map<String, String> click(String target, String keys, String keysSeen) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("target", target);
        fields.put("keys", keys);
        if (keysSeen != null) {
            fields.put("keysSeen", keysSeen);
        }
        fields.put("route", "queue");
        return fields;
    }

    @Test
    @DisplayName("a button or point click's keys and keysSeen reach a 1.13.0 server and are left out for an older one")
    void buttonOrPointKeys() {
        for (String target : new String[] {"button", "at"}) {
            Map<String, String> fields = click(target, "shift", "shift");
            Map<String, String> newer = PlayerInput.reportedFields("click", fields, false, "1.13.0");
            assertEquals("shift", newer.get("keys"), target);
            assertEquals("shift", newer.get("keysSeen"), target);
            Map<String, String> older = PlayerInput.reportedFields("click", fields, false, "1.12.0");
            assertFalse(older.containsKey("keys"), target);
            assertFalse(older.containsKey("keysSeen"), target);
            assertEquals("queue", older.get("route"), "the other fields stay");
            assertEquals("shift", fields.get("keys"), "the client's own record keeps them");
        }
    }

    @Test
    @DisplayName("a slot click's keys=shift still reaches every server, and another step's keys are untouched")
    void slotAndOtherSteps() {
        Map<String, String> slot = click("slot", "shift", null);
        assertEquals("shift", PlayerInput.reportedFields("click", slot, false, "1.12.0").get("keys"));
        Map<String, String> tooltip = new LinkedHashMap<String, String>();
        tooltip.put("keys", "shift");
        tooltip.put("keysSeen", "shift");
        assertEquals("shift", PlayerInput.reportedFields("tooltip", tooltip, false, "1.12.0").get("keysSeen"));
        assertEquals("shift", PlayerInput.reportedFields(tooltip, false, "1.12.0").get("keys"));
    }
}
