package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraft.client.settings.KeyBinding;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bindings without a key, pressed one at a time on the game's own class; the key stays unset. */
class KeyBindingsTest {

    private final KeyBinding one = new KeyBinding("key.test.one", 0, "key.categories.misc");
    private final KeyBinding two = new KeyBinding("key.test.two", 0, "key.categories.misc");

    /** The game's own names, which its loader translates in a game and nothing does in a unit test. */
    @BeforeEach
    void fields() throws ReflectiveOperationException {
        KeyBindings.missingForUnbound();
        for (String name : new String[] {"pressTime", "pressed"}) {
            Field ofGame = KeyBinding.class.getDeclaredField(name);
            ofGame.setAccessible(true);
            Field kept = KeyBindings.class.getDeclaredField(name);
            kept.setAccessible(true);
            kept.set(null, ofGame);
        }
    }

    @Test
    @DisplayName("a press and a hold reach the named binding only, and give it no key")
    void apart() {
        assertNull(KeyBindings.missingForUnbound());
        KeyBindings.addPress(one);
        KeyBindings.setHeld(one, true);
        assertTrue(one.isPressed());
        assertFalse(one.isPressed(), "one press");
        assertFalse(two.isPressed());
        assertTrue(one.isKeyDown());
        assertFalse(two.isKeyDown());
        KeyBindings.setHeld(one, false);
        assertFalse(one.isKeyDown());
        assertEquals(0, one.getKeyCode());
    }

    @Test
    @DisplayName("a press let go while a hold runs leaves the binding held in Forge's key event; without a hold it is up")
    void letGoUnderAHold() throws ReflectiveOperationException {
        java.util.List<Boolean> heard = new java.util.ArrayList<Boolean>();
        KeyEvents.listen(event -> heard.add(one.isKeyDown()), () -> {
            KeyBindings.setHeld(one, true);
            HeldInputs.goUpWithoutKey(one, false, true);
            HeldInputs.goUpWithoutKey(one, true, true);
            HeldInputs.goUpWithoutKey(one, true, false);
        });
        assertEquals(java.util.Arrays.asList(true, false), heard);
    }

    @Test
    @DisplayName("the event is sent as the game sends it: in a world, with a player, no screen open")
    void whenTheGameReadsKeys() {
        assertTrue(HeldInputs.gameReadsKeys(true, true, false));
        assertFalse(HeldInputs.gameReadsKeys(false, true, false));
        assertFalse(HeldInputs.gameReadsKeys(true, false, false));
        assertFalse(HeldInputs.gameReadsKeys(true, true, true));
    }

    @Test
    @DisplayName("a binding with a key is known by the key, one without by itself")
    void ids() {
        KeyBinding keyed = new KeyBinding("key.test.three", 44, "key.categories.misc");
        KeyBinding sameKey = new KeyBinding("key.test.four", 44, "key.categories.misc");
        assertEquals(KeyBindings.idOf(keyed), KeyBindings.idOf(sameKey));
        assertNotEquals(KeyBindings.idOf(one), KeyBindings.idOf(two));
        assertEquals(KeyBindings.idOf(one), KeyBindings.idOf(one));
    }
}
