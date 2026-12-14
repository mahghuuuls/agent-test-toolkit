package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code focus gained force=true}: only on {@code focus gained}, only {@code true}, and sent as written. */
class ForcedFocusOptionsTest {

    @Test
    @DisplayName("focus gained force=true parses and goes back the same")
    void forced() {
        InputOptions options = InputOptions.parse("focus gained force=true".split(" "));
        assertNotNull(options);
        assertTrue(options.isForce());
        assertEquals(Arrays.asList("focus", "gained", "force=true"), options.toWords());
        assertTrue(InputOptions.parse(options.toWords().toArray(new String[0])).isForce());
    }

    @Test
    @DisplayName("focus gained without force keeps its words")
    void plain() {
        InputOptions options = InputOptions.parse("focus gained".split(" "));
        assertFalse(options.isForce());
        assertEquals(Arrays.asList("focus", "gained"), options.toWords());
    }

    @Test
    @DisplayName("force is refused on focus lost, with any other value, and on other steps")
    void refused() {
        assertNull(InputOptions.parse("focus lost force=true".split(" ")));
        assertNull(InputOptions.parse("focus gained force=false".split(" ")));
        assertNull(InputOptions.parse("focus gained force=yes".split(" ")));
        assertNull(InputOptions.parse("look 10 10 force=true".split(" ")));
        assertNull(InputOptions.parse("focus gained force=true force=true".split(" ")));
    }
}
