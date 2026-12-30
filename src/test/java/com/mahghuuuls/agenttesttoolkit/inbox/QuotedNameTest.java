package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A key's registered name with spaces or other characters, written in quotes. */
class QuotedNameTest {

    private static String[] join(String line) {
        return QuotedName.join(line.split(" "));
    }

    @Test
    @DisplayName("the words of a quoted name become one word, before and after for <player>, and only a key's name")
    void joined() {
        assertArrayEquals(new String[] {"key", "\"Open Skill GUI\"", "hold", "20", "raw=true"},
                join("key \"Open Skill GUI\" hold 20 raw=true"));
        assertArrayEquals(new String[] {"for", "Bob", "KEY", "\"Open Skill GUI\"", "press"},
                join("for Bob KEY \"Open Skill GUI\" press"));
        assertArrayEquals(new String[] {"await", "\"Two  spaces\"", "40"}, join("await \"Two  spaces\" 40"));
        assertArrayEquals(new String[] {"keys", "\"Open S\""}, join("keys \"Open S\""));
        assertArrayEquals(new String[] {"key", "\"One\"", "press"}, join("key \"One\" press"));
        assertEquals(3, join("type \"a b\"").length, "typed text keeps its own quotes");
        assertEquals(3, join("key \"never closed").length);
        assertEquals(0, QuotedName.join(new String[0]).length);
        assertEquals(1, join("for").length);
    }

    @Test
    @DisplayName("a name is read and written back the same, whatever its characters")
    void readAndWritten() {
        for (String name : Arrays.asList("key.jump", "Open Skill GUI", "Fähigkeiten öffnen", "Say \"hi\"", "back\\slash",
                "ends with \\", "x=y", "Two  spaces")) {
            String word = QuotedName.write(name);
            assertEquals(name, QuotedName.read(word));
            assertArrayEquals(new String[] {"key", word, "press"}, join("key " + word + " press"));
            InputOptions options = InputOptions.parse(join("key " + word + " press"));
            assertNotNull(options, name);
            assertEquals(name, options.getName());
            assertEquals(Arrays.asList("key", word, "press"), options.toWords());
            assertEquals(!"key.jump".equals(name), options.isNameQuoted());
        }
        assertNull(QuotedName.read("Open Skill"));
        assertNull(QuotedName.read("\"\""));
        assertNull(QuotedName.read("\"a\"b\""));
        assertNull(QuotedName.read("\"line\nbreak\""));
        assertNull(QuotedName.read('"' + new String(new char[129]).replace('\0', 'a') + '"'));
        assertEquals("Open Skill GUI", ClientWaitOptions.parseAwait(join("await \"Open Skill GUI\" 40")).getInput());
    }

    @Test
    @DisplayName("an inbox request may name such a key, also in another language, and keeps the line as it was written")
    void inInbox() {
        InboxRequest request = InboxRequest.parse("k1", "client  key \"Open  Skill GUI\" press");
        assertNull(request.getRefusal());
        assertEquals("devtool client key \"Open  Skill GUI\" press", request.getCommandLine());
        assertNull(InboxRequest.parse("k2", "client for Bob key \"F\u00e4higkeit \u00f6ffnen\" press").getRefusal());
        assertNotNull(InboxRequest.parse("k3", "client type \u00e4").getRefusal());
        assertNotNull(InboxRequest.parse("k4", "note \"\u00e4\"").getRefusal());
        assertNotNull(InboxRequest.parse("k5", "client key \"never closed press").getRefusal());
    }

    @Test
    @DisplayName("a plain name is no quoted one")
    void plain() {
        assertTrue(QuotedName.isPlain("waila.keybind.wailaconfig"));
        assertFalse(QuotedName.isPlain("Open Skill GUI"));
        assertFalse(InputOptions.parse(new String[] {"keys"}).isNameQuoted());
    }
}
