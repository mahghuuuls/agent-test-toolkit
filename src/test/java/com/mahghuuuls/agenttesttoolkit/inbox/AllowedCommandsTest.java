package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllowedCommandsTest {

    private final Map<String, String> registered = new HashMap<String, String>();

    AllowedCommandsTest() {
        registered.put("op", "net.minecraft.command.server.CommandOp");
        registered.put("stop", "net.minecraft.command.server.CommandStop");
        registered.put("newer", "net.minecraft.command.CommandNewer");
        registered.put("forge", "net.minecraftforge.server.command.ForgeCommand");
        registered.put("tps", "net.minecraftforge.server.command.CommandTps");
        // A mod's own command in the place of the game's.
        registered.put("give", "org.example.BetterGive");
        registered.put("ast", "org.example.StructureCommand");
        registered.put("Mixed", "org.example.MixedCommand");
        registered.put("mark", "org.example.MarkCommand");
        registered.put("fill", "net.minecraft.command.CommandFill");
        registered.put("/fill", "org.example.BigFill");
        registered.put("/wand", "org.example.Wand");
        registered.put("att", "com.mahghuuuls.agenttesttoolkit.command.DevToolCommand");
        registered.put("devtool", "com.mahghuuuls.agenttesttoolkit.command.DevToolCommand");
    }

    private String refusal(String word, String... list) {
        return AllowedCommands.of(Arrays.asList(list)).judge(word, registered).getRefusal();
    }

    @Test
    @DisplayName("only what is on the list runs, in any case and with or without a slash")
    void listed() {
        assertEquals("verbNotAllowed", refusal("ast"));
        assertEquals("verbNotAllowed", refusal("ast", "mixed"));
        for (String entry : new String[] {"ast", "AST", "/ast", " ast "}) {
            assertNull(refusal("ast", entry), entry);
        }
        assertEquals("Mixed", AllowedCommands.of(Collections.singletonList("mixed")).judge("mixed", registered).getCommand());
        assertEquals("unknownCommand", refusal("nothing", "nothing"));
        assertEquals("unknownCommand", refusal("ast", "ast", "ast build") == null ? refusal("ast build", "ast build") : "");
    }

    @Test
    @DisplayName("a command of the game or of Forge never runs, whoever answers to its name")
    void gameCommands() {
        for (String word : new String[] {"op", "stop", "give", "forge", "tps", "newer", "OP", "minecraft:op",
                "minecraft:give", "tp", "?", "w"}) {
            assertEquals("gameCommand", refusal(word, word), word);
        }
    }

    @Test
    @DisplayName("the toolkit's own root never runs this way, by neither of its names")
    void toolkit() {
        assertEquals("verbNotAllowed", refusal("devtool", "devtool"));
        assertEquals("verbNotAllowed", refusal("att", "att"));
    }

    @Test
    @DisplayName("the entries that never run are named with the reason, the others are what can be used")
    void useless() {
        AllowedCommands list = AllowedCommands.of(Arrays.asList("op", "ast", "stop", "give", "forge", "devtool", "gone",
                "mark", "reload", "Mixed", ""));
        assertEquals(Arrays.asList("op (gameCommand)", "stop (gameCommand)", "give (gameCommand)", "forge (gameCommand)",
                "devtool (toolkitCommand)", "gone (unknownCommand)", "mark (inboxWord)",
                "reload (inboxWord)"), list.useless(registered));
        assertEquals(Arrays.asList("ast", "Mixed"), list.usable(registered));
        assertTrue(AllowedCommands.of(Arrays.asList("", " ", "/")).isEmpty());
        assertFalse(list.isEmpty());
    }

    @Test
    @DisplayName("an allowed line keeps its words as written, under the registered name")
    void request() {
        InboxRequest asked = InboxRequest.parse("a", "/MIXED Say  {a: \"B  c\"}\n");
        assertEquals("verbNotAllowed", asked.getRefusal());
        InboxRequest judged = asked.listed(AllowedCommands.of(Collections.singletonList("mixed")).judge(asked.getVerb(), registered));
        assertTrue(judged.isAccepted());
        assertTrue(judged.isListed());
        assertFalse(judged.isWaited());
        assertEquals("/Mixed Say  {a: \"B  c\"}", judged.getCommandLine());

        InboxRequest refused = asked.listed(AllowedCommands.of(Collections.<String>emptyList()).judge(asked.getVerb(), registered));
        assertEquals("verbNotAllowed", refused.getRefusal());
        assertFalse(refused.isListed());
        assertNull(refused.getCommandLine());
    }

    private String line(String request, String... list) {
        InboxRequest asked = InboxRequest.parse("a", request);
        return asked.listed(AllowedCommands.of(Arrays.asList(list)).judge(asked.getVerb(), registered)).getCommandLine();
    }

    @Test
    @DisplayName("a name with a slash of its own is another command, and is run with all its slashes")
    void namesWithASlash() {
        // The runner takes off the first slash and looks up the rest.
        assertEquals("//wand on", line("//wand on", "//wand"));
        assertEquals("//fill stone 5", line("//fill stone 5", "//fill"));
        assertEquals("//fill stone 5", line("//FILL stone 5", "//Fill"));
        for (String request : new String[] {"///fill stone 5", "/fill stone 5", "fill stone 5"}) {
            assertNull(line(request, "//fill", "/fill", "fill"), request);
        }
        assertNull(line("/wand on", "//wand"));
        AllowedCommands list = AllowedCommands.of(Arrays.asList("//fill", "//Wand", "//gone"));
        // Both lists write a name as a request must, so it can be copied from them.
        assertEquals(Arrays.asList("//fill", "//wand"), list.usable(registered));
        assertEquals(Collections.singletonList("//gone (unknownCommand)"), list.useless(registered));
    }

    @Test
    @DisplayName("the inbox's own words, and those it only explains, stay its own")
    void ownWords() {
        for (String word : new String[] {"mark", "run", "reload", "land", "devtool", "tour", "blocks"}) {
            assertTrue(InboxRequest.isOwnWord(word), word);
        }
        assertFalse(InboxRequest.isOwnWord("ast"));
    }

    @Test
    @DisplayName("200 lines of 500 characters are kept, the rest is counted, and nothing after the end")
    void replies() {
        ReplyLines lines = new ReplyLines();
        lines.add("one\ntwo");
        lines.add(String.join("", Collections.nCopies(600, "x")));
        for (int i = 0; i < 200; i++) {
            lines.add("line " + i);
        }
        lines.close();
        lines.add("late");
        assertEquals(200, lines.getLines().size());
        assertEquals("two", lines.getLines().get(1));
        assertEquals(500, lines.getLines().get(2).length());
        assertEquals(3, lines.getLeftOut());
    }
}
