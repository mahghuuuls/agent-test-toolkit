package com.mahghuuuls.agenttesttoolkit.command.sub;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The words of {@code client for <player> <step>}: which player is named, which words are the
 * step, and how the records name who forwarded it. The player lookup itself needs a server and
 * is checked in the game.
 */
class ClientStepTargetTest {

    private static String[] words(String line) {
        return line.split(" ");
    }

    @Test
    @DisplayName("for names the player, and the words after it are the step, as the step parser reads them")
    void forwardedWords() {
        assertEquals("Bob", ClientStepTarget.forwardedName(words("for Bob look 90 0 wait=done")));
        assertEquals("Bob", ClientStepTarget.forwardedName(words("FOR Bob close")), "the word in any case");
        assertArrayEquals(words("look 90 0 wait=done"), ClientStepTarget.stepWords(words("for Bob look 90 0 wait=done")));
        assertArrayEquals(words("await key.sneak"), ClientStepTarget.stepWords(words("for Bob await key.sneak")));
        ClientStepRoute route = ClientStepRoute.of(ClientStepTarget.stepWords(words("for Bob key key.sneak hold 200 wait=done")));
        assertEquals("key", route.step);
        assertEquals("key.sneak", route.heldInput());
    }

    @Test
    @DisplayName("without for, the words are the sender's own step; for without a player or a step is no step")
    void ownAndIncomplete() {
        assertNull(ClientStepTarget.forwardedName(words("look 90 0")));
        assertNull(ClientStepTarget.forwardedName(new String[0]));
        assertEquals("", ClientStepTarget.forwardedName(words("for")));
        assertNull(ClientStepTarget.stepWords(words("for Bob")), "a player and no step");
        assertNull(ClientStepTarget.stepWords(words("for")));
    }

    @Test
    @DisplayName("the console and a sender without a name forward as server; anything else by its name")
    void forwarderName() {
        assertEquals("server", ClientStepTarget.forwarderName(null));
        assertFalse(ClientStepTarget.SERVER.isEmpty());
        assertEquals("Alex", ClientStepTarget.forwarderName(named("Alex")));
        assertEquals("server", ClientStepTarget.forwarderName(named("")));
        String long80 = new String(new char[80]).replace((char) 0, (char) 97);
        String fitted = ClientStepTarget.forwarderName(named(long80));
        assertEquals(com.mahghuuuls.agenttesttoolkit.net.ForwardedBy.MAX_LENGTH, fitted.length(),
                "cut to what a client accepts, so the step is not dropped and its wait does not only time out");
        assertEquals("a_b", ClientStepTarget.forwarderName(named("a" + (char) 10 + "b")), "a control character replaced");
    }

    private static net.minecraft.command.ICommandSender named(final String name) {
        return new net.minecraft.command.ICommandSender() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public boolean canUseCommand(int permLevel, String commandName) {
                return true;
            }

            @Override
            public net.minecraft.world.World getEntityWorld() {
                return null;
            }

            @Override
            public net.minecraft.server.MinecraftServer getServer() {
                return null;
            }
        };
    }

    @Test
    @DisplayName("a second respawn or close while the first waits for its answer is refused busy")
    void secondLifecycleStepRefused() {
        ClientRequestGate.Facts pending = new ClientRequestGate.Facts(true, false, true, Boolean.TRUE, "1.11.0", true);
        ClientRequestGate.Facts clear = new ClientRequestGate.Facts(true, false, true, Boolean.TRUE, "1.11.0", false);
        for (String step : new String[] {"respawn", "close"}) {
            ClientRequestGate.Refusal refusal = ClientRequestGate.refusal(ClientRequestGate.Step.lifecycle(step, false),
                    pending);
            assertEquals(ClientRequestGate.Refusal.STEP_PENDING, refusal, step);
            assertEquals(ClientSubCommand.KEY_BUSY, refusal.key, step);
            assertNull(ClientRequestGate.refusal(ClientRequestGate.Step.lifecycle(step, false), clear), step);
        }
    }
}
