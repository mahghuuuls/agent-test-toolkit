package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.ClientWaitOptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** {@code client await screen} is read before the hold form, so {@code screen} is never a binding's name. */
class ScreenAwaitOrderTest {

    private static String[] words(String line) {
        return line.split(" ");
    }

    @Test
    @DisplayName("await screen is the screen wait, though the hold form alone would take screen for a binding")
    void screenBeforeHold() {
        assertNotNull(ClientWaitOptions.parseAwait(words("await screen")),
                "the hold form by itself accepts the words, so the order is what decides");
        assertEquals(ClientSubCommand.AwaitForm.SCREEN, ClientSubCommand.awaitForm(words("await screen")));
        assertEquals(ClientSubCommand.AwaitForm.SCREEN, ClientSubCommand.awaitForm(words("Await screen 40")));
        assertEquals(ClientSubCommand.AwaitForm.SCREEN,
                ClientSubCommand.awaitForm(words("await screen net.minecraft.client.gui.GuiChat 40")));
        assertEquals(ClientSubCommand.AwaitForm.SCREEN, ClientSubCommand.awaitForm(words("await screen 99999")),
                "wrong screen-wait words stay the screen wait's, refused with its own usage");
    }

    @Test
    @DisplayName("the hold awaits and every other step keep their reading")
    void otherForms() {
        assertEquals(ClientSubCommand.AwaitForm.HOLD, ClientSubCommand.awaitForm(words("await use")));
        assertEquals(ClientSubCommand.AwaitForm.HOLD, ClientSubCommand.awaitForm(words("await key.jump 40")));
        assertEquals(ClientSubCommand.AwaitForm.NONE, ClientSubCommand.awaitForm(words("screen")));
        assertEquals(ClientSubCommand.AwaitForm.NONE, ClientSubCommand.awaitForm(words("use wait=done")));
    }
}
