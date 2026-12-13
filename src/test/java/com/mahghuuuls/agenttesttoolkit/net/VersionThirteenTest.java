package com.mahghuuuls.agenttesttoolkit.net;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.13.0 version and its report fields: a refused button's state and the game's own and forced
 * focus go only to a server that said hello with 1.13.0 or later, since an older one drops a whole
 * report carrying a field name it does not know.
 */
class VersionThirteenTest {

    private static Map<String, String> clickAndFocus() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("target", "button");
        fields.put("button", "15");
        fields.put("present", "true");
        fields.put("visible", "false");
        fields.put("enabled", "true");
        fields.put("matches", "1");
        fields.put("focus", "false");
        fields.put("gameFocus", "true");
        fields.put("forcedFocus", "true");
        fields.put("probe", "true");
        return fields;
    }

    @Test
    @DisplayName("the version text and comparison of 1.13.0")
    void versionConstant() {
        assertEquals("1.13.0", ToolkitChannel.versionText(ToolkitChannel.VERSION_1_13_0));
        assertTrue(ToolkitChannel.saidAtLeast("1.13.0", ToolkitChannel.VERSION_1_13_0));
        assertTrue(ToolkitChannel.saidAtLeast("1.13.2", ToolkitChannel.VERSION_1_13_0));
        assertTrue(ToolkitChannel.saidAtLeast("1.13.0", ToolkitChannel.VERSION_1_12_0), "1.13.0 has what 1.12.0 has");
        assertFalse(ToolkitChannel.saidAtLeast("1.12.0", ToolkitChannel.VERSION_1_13_0));
        assertFalse(ToolkitChannel.saidAtLeast("1.12.9", ToolkitChannel.VERSION_1_13_0));
        assertFalse(ToolkitChannel.saidAtLeast(null, ToolkitChannel.VERSION_1_13_0));
    }

    @Test
    @DisplayName("the 1.13.0 field list names exactly the button and focus fields")
    void fieldList() {
        assertEquals(Arrays.asList("present", "visible", "enabled", "matches", "gameFocus", "forcedFocus"),
                ClientActionReport.FIELDS_FROM_1_13_0);
        for (String name : ClientActionReport.FIELDS_FROM_1_13_0) {
            assertTrue(ClientActionReport.FIELD_NAMES.contains(name), name);
        }
    }

    @Test
    @DisplayName("a 1.13.0 server gets every field; a 1.12.0 server, an older one or none gets them without the 1.13.0 ones")
    void newFieldsOnlyToNewServers() {
        assertEquals(clickAndFocus(), ClientActionReport.fieldsFor("1.13.0", clickAndFocus()));
        Map<String, String> to12 = ClientActionReport.fieldsFor("1.12.0", clickAndFocus());
        for (String name : ClientActionReport.FIELDS_FROM_1_13_0) {
            assertFalse(to12.containsKey(name), name);
        }
        assertEquals(Arrays.asList("target", "button", "focus", "probe"), Arrays.asList(to12.keySet().toArray()),
                "the rest keep their order, and a 1.12.0 field stays for a 1.12.0 server");
        for (String older : new String[] {"1.11.0", null}) {
            Map<String, String> sent = ClientActionReport.fieldsFor(older, clickAndFocus());
            assertFalse(sent.containsKey("gameFocus"), String.valueOf(older));
            assertFalse(sent.containsKey("probe"), String.valueOf(older));
        }
    }

    @Test
    @DisplayName("a 1.13.0 server accepts a report with the new fields")
    void newServerAcceptsThem() {
        ClientActionReport report = new ClientActionReport("click", "refused", "noButton", "net.minecraft.client.gui.GuiScreen",
                "", "0123456789abcdef0123456789abcdef", 5L).withFields(clickAndFocus());
        assertTrue(report.isValid());
    }
}
