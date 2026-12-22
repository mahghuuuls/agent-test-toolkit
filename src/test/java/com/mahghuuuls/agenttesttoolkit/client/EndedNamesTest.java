package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EndedNamesTest {

    @Test
    @DisplayName("ended holds are named with commas, none is null, and a long list stays within a report's value")
    void names() {
        assertNull(HoldRelease.endedNames(Collections.<String>emptyList()));
        assertEquals("key.forward", HoldRelease.endedNames(Collections.singletonList("key.forward")));
        assertEquals("key.forward,look", HoldRelease.endedNames(Arrays.asList("key.forward", "look")));
        String[] many = new String[40];
        Arrays.fill(many, "key.some.mod.binding");
        String text = HoldRelease.endedNames(Arrays.asList(many));
        assertTrue(text.length() <= 256 && text.endsWith(",+" + (40 - text.split(",").length + 1)), text);
    }
}
