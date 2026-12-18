package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.client.CameraFields;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The fields a camera read reports: their names and formats, that the fullest report is one a
 * server takes, and that a server older than 1.12.0 gets none of the new names, as it would drop
 * the whole report for one it does not know. The same goes for a hover's probe fields.
 */
class CameraReportTest {

    private static final double[] EYE = {10.5, 65.62, -3.25};

    /** The most a read can report: a spectated entity, an entity under the crosshair, its hit, the focus. */
    private static Map<String, String> fullest() {
        Map<String, String> fields = CameraFields.view(-1, 2, "minecraft:pig", "00000000-0000-0000-0000-000000000002",
                EYE, new double[] {10.5, 66.0, 0.75}, 181.25F, -12.5F, 70.0F, true);
        fields.put("target", "entity");
        fields.put("entityId", "42");
        fields.put("entityType", "minecraft:zombie");
        fields.put("entityUuid", "00000000-0000-0000-0000-000000000001");
        fields.put("alive", "true");
        fields.put("health", "20.00");
        CameraFields.hit(fields, EYE, new double[] {13.5, 65.62, 0.75});
        fields.put("focus", "true");
        return fields;
    }

    @Test
    @DisplayName("the view's fields, their order and their formats, whatever the machine's language")
    void viewFields() {
        Map<String, String> fields = CameraFields.view(0, 0, CameraFields.SELF, null, EYE,
                new double[] {10.5, 65.62, -3.25}, -90.0F, 45.5F, 70.0F, false);
        assertEquals(Arrays.asList("dimension", "view", "viewEntity", "eyeX", "eyeY", "eyeZ", "cameraX", "cameraY",
                "cameraZ", "yaw", "pitch", "fov", "guiHidden"), Arrays.asList(fields.keySet().toArray()));
        assertEquals("0", fields.get("dimension"));
        assertEquals("first", fields.get("view"));
        assertEquals("self", fields.get("viewEntity"));
        assertEquals("10.500", fields.get("eyeX"));
        assertEquals("65.620", fields.get("eyeY"));
        assertEquals("-3.250", fields.get("eyeZ"));
        assertEquals("-90.00", fields.get("yaw"));
        assertEquals("45.50", fields.get("pitch"));
        assertEquals("70.00", fields.get("fov"));
        assertEquals("false", fields.get("guiHidden"));
        assertEquals("back", CameraFields.view(0, 1, "self", null, EYE, EYE, 0F, 0F, 70F, false).get("view"));
        assertEquals("front", CameraFields.view(0, 2, "self", null, EYE, EYE, 0F, 0F, 70F, false).get("view"));
        Map<String, String> hit = new LinkedHashMap<String, String>();
        CameraFields.hit(hit, EYE, new double[] {13.5, 69.62, -3.25});
        assertEquals("13.500", hit.get("hitX"));
        assertEquals("5.000", hit.get("distance"), "three across and four up");
    }

    @Test
    @DisplayName("the fullest camera report is valid: every name allowed, within the field limit")
    void fullestReportValid() {
        Map<String, String> fields = fullest();
        assertTrue(fields.size() <= ClientActionReport.MAX_FIELDS, "fields: " + fields.size());
        ClientActionReport report = new ClientActionReport("camera", "done", "", "", "", "t1", 7L).withFields(fields);
        assertTrue(report.isValid());
        assertTrue(ClientCapabilities.isTokenStep("camera"));
        assertTrue(ClientCapabilities.isTokenStep("hud"));
        Map<String, String> hud = new LinkedHashMap<String, String>();
        hud.put("hudWas", "off");
        hud.put("hud", "on");
        hud.put("focus", "true");
        assertTrue(new ClientActionReport("hud", "done", "", "", "", "t2", 7L).withFields(hud).isValid());
        Map<String, String> record = new LinkedHashMap<String, String>();
        record.put("kind", "sounds");
        record.put("seconds", "5");
        record.put("stopped", "0");
        assertTrue(new ClientActionReport("record", "done", "", "", "", "t3", 7L).withFields(record).isValid());
        assertTrue(ClientCapabilities.isTokenStep("record"));
    }

    @Test
    @DisplayName("a server older than 1.12.0 gets no camera, hud or probe field; a 1.12.0 one gets them all")
    void olderServerStripped() {
        Map<String, String> fields = fullest();
        fields.put("probe", "true");
        fields.put("matched", "false");
        fields.put("watched", "forgeTooltipEvent");
        fields.put("hud", "on");
        fields.put("hudWas", "off");
        Map<String, String> old = ClientActionReport.fieldsFor("1.11.0", fields);
        for (String name : ClientActionReport.FIELDS_FROM_1_12_0) {
            assertFalse(old.containsKey(name), name);
        }
        assertEquals("entity", old.get("target"), "what a 1.11.0 server reads stays");
        assertEquals("20.00", old.get("health"));
        assertEquals(fields, ClientActionReport.fieldsFor("1.12.0", fields));
        assertFalse(ClientActionReport.fieldsFor(null, fields).containsKey("watched"), "nothing new before a hello");
        assertTrue(ClientActionReport.FIELD_NAMES.containsAll(ClientActionReport.FIELDS_FROM_1_12_0));
    }
}
