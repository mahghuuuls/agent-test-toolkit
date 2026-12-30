package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A button click refused at a menu carries the same button state as in a world. */
class MenuButtonStateTest {

    @Test
    @DisplayName("only the button state is kept from a screen step's fields, in its order")
    void state() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
                fields.put("matches", "1");
        fields.put("present", "true");
        fields.put("visible", "false");
        fields.put("enabled", "false");
        fields.put("showing", "x");
        Map<String, String> state = MenuChannel.refusedState("noButton", fields);
        assertEquals("{present=true, visible=false, enabled=false, matches=1}", state.toString());
        assertTrue(MenuChannel.refusedState("noButton", new LinkedHashMap<String, String>()).isEmpty());
        assertTrue(MenuChannel.refusedState("buttonDisabled", fields).isEmpty(), "only a noButton refusal carries the state");
    }

    @Test
    @DisplayName("the refusal's answer file carries present, visible, enabled and matches")
    void answer(@TempDir File dir) throws IOException {
        Map<String, String> state = new LinkedHashMap<String, String>();
        state.put("present", "true");
        state.put("visible", "false");
        state.put("enabled", "true");
        state.put("matches", "2");
        MenuRequest request = MenuRequest.parse("b1", "click button 15");
        MenuChannel.refusedResult(request, "noButton", null, false, state).writeTo(dir);
        String text = new String(Files.readAllBytes(new File(dir, "b1" + MenuResult.SUFFIX).toPath()),
                Charset.forName("UTF-8"));
        assertTrue(text.contains("\"present\": \"true\""), text);
        assertTrue(text.contains("\"visible\": \"false\""), text);
        assertTrue(text.contains("\"enabled\": \"true\""), text);
        assertTrue(text.contains("\"matches\": \"2\""), text);
        assertTrue(text.contains("\"reason\": \"noButton\""), text);
        MenuRequest other = MenuRequest.parse("b2", "click button 99");
        MenuChannel.refusedResult(other, "noButton", null, false).writeTo(dir);
        String plain = new String(Files.readAllBytes(new File(dir, "b2" + MenuResult.SUFFIX).toPath()),
                Charset.forName("UTF-8"));
        assertFalse(plain.contains("present"), plain);
    }

    @Test
    @DisplayName("a slot by its item says how many there were, which its list of the first ones does not")
    void slots() {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("matches", "20");
        fields.put("detail", "slots:1,2");
        assertEquals("{matches=20}", MenuChannel.refusedState("severalSlots", fields).toString());
        assertEquals("{matches=20}", MenuChannel.refusedState("itemNotFound", fields).toString());
        assertTrue(MenuChannel.refusedState("noSlot", fields).isEmpty());
    }
}
