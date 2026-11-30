package com.mahghuuuls.agenttesttoolkit.bundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bundle file's {@code operatorMayDie}: off unless the file says true, strict about its type,
 * kept through the registry's copy, and part of the hash only when set, so every bundle written
 * before the option keeps the hash it had.
 */
class OperatorMayDieParseTest {

    private static BundleDefinition only(String json) throws BundleParseException {
        Map<String, BundleDefinition> parsed = BundleParser.parse(json);
        return parsed.values().iterator().next();
    }

    @Test
    @DisplayName("off by default, on when the file says true, kept by the registry's copy")
    void readsTheOption() throws Exception {
        assertFalse(only("{\"a\": {\"commands\": [\"say a\"]}}").isOperatorMayDie());
        assertFalse(only("{\"a\": {\"operatorMayDie\": false, \"commands\": [\"say a\"]}}").isOperatorMayDie());
        BundleDefinition allowed = only("{\"a\": {\"operatorMayDie\": true, \"commands\": [\"say a\"]}}");
        assertTrue(allowed.isOperatorMayDie());
        assertTrue(allowed.withSource("a.json", "00").isOperatorMayDie());
        assertTrue(new BundleExecution(allowed, command -> CommandOutcome.success(),
                () -> com.mahghuuuls.agenttesttoolkit.logging.RecordContext.Snapshot.NONE).isOperatorMayDie());
    }

    @Test
    @DisplayName("a value that is not true or false is refused with the bundle's name")
    void refusesOtherTypes() {
        BundleParseException e = assertThrows(BundleParseException.class,
                () -> BundleParser.parse("{\"a\": {\"operatorMayDie\": \"yes\", \"commands\": [\"say a\"]}}"));
        assertTrue(e.getMessage().contains("operatorMayDie"), e.getMessage());
        assertTrue(e.getMessage().contains("'a'"), e.getMessage());
    }

    @Test
    @DisplayName("the hash is unchanged by false and changed by true")
    void hash() throws Exception {
        String plain = only("{\"a\": {\"commands\": [\"say a\"]}}").getHash();
        assertEquals(plain, only("{\"a\": {\"operatorMayDie\": false, \"commands\": [\"say a\"]}}").getHash());
        assertNotEquals(plain, only("{\"a\": {\"operatorMayDie\": true, \"commands\": [\"say a\"]}}").getHash());
    }
}
