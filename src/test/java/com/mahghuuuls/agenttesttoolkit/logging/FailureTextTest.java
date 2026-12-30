package com.mahghuuuls.agenttesttoolkit.logging;

import net.minecraft.command.CommandException;
import net.minecraft.command.WrongUsageException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FailureTextTest {

    @Test
    @DisplayName("Both values of a failure are in its text")
    void values() {
        assertEquals("The number you have entered (99) is too big, it must be at most 64",
                FailureText.of(new CommandException("commands.generic.num.tooBig", 99, 64)));
    }

    @Test
    @DisplayName("A wrong usage reads as the chat shows it")
    void usage() {
        String text = FailureText.of(new WrongUsageException("commands.kill.usage"));
        assertTrue(text.startsWith("Usage: "), text);
    }

    @Test
    @DisplayName("A literal message, as many mods give, is its own text")
    void literal() {
        assertEquals("No arena named x", FailureText.of(new CommandException("No arena named x")));
    }

    @Test
    @DisplayName("One line, no colours, at most 500 characters")
    void oneLine() {
        assertEquals("red then plain", FailureText.line("\u00a7cred\u00a7r\r\n  then\tplain "));
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            text.append('x');
        }
        String cut = FailureText.line(text.toString());
        assertEquals(500, cut.length());
        assertTrue(cut.endsWith("..."));
        assertEquals(text.substring(0, 500), FailureText.line(text.substring(0, 500)));
        assertNull(FailureText.line(" \n"));
    }

    @Test
    @DisplayName("A value that cannot be read leaves no text instead of a second failure")
    void brokenValue() {
        assertNull(FailureText.of("commands.generic.num.tooBig", new Object[] {new Object() {
            @Override
            public String toString() {
                throw new IllegalStateException("broken");
            }
        }, 1}));
        assertEquals("the detail", FailureText.orDetail(null, "the detail"));
    }
}
