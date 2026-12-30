package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.IEventListener;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent.RenderTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keys held across ticks: written before anyone reads, counted after everyone did. */
class RawHoldTest {

    private final ByteBuffer buffer = ByteBuffer.allocate(256);
    private final RawKeys keys = new RawKeys.Lwjgl2(buffer);

    @AfterEach
    void noCount() {
        RawHold.listenersBefore(() -> null);
    }

    private void tick(Runnable otherMod) {
        buffer.put(Keyboard.KEY_J, (byte) 0); // the library reads the real keyboard again
        RawHold.writeAll();
        otherMod.run();
        RawHold.readAll();
    }

    @Test
    @DisplayName("a mod that reads at a tick's start sees the key for the whole hold, and the record counts those ticks")
    void seenEveryTick() {
        RawHold.listenersBefore(() -> "2");
        int[] seen = new int[1];
        RawHold hold = RawHold.start(new int[] {Keyboard.KEY_J}, keys);
        assertTrue(keys.isDown(Keyboard.KEY_J), "down at once");
        for (int i = 0; i < 20; i++) {
            tick(() -> seen[0] += keys.isDown(Keyboard.KEY_J) ? 1 : 0);
        }
        tick(() -> keys.setDown(Keyboard.KEY_J, false));
        assertEquals(20, seen[0]);
        assertTrue(hold.end());
        assertFalse(hold.end());
        tick(() -> assertFalse(keys.isDown(Keyboard.KEY_J)));
        Map<String, String> fields = new LinkedHashMap<String, String>();
        hold.putFields(fields);
        assertEquals("{downTicks=20, listenersBefore=2}", fields.toString());
    }

    @Test
    @DisplayName("modifier keys count as down only together")
    void severalKeys() {
        RawHold hold = RawHold.start(new int[] {Keyboard.KEY_LCONTROL, Keyboard.KEY_LMETA}, keys);
        tick(() -> { });
        tick(() -> keys.setDown(Keyboard.KEY_LMETA, false));
        hold.end();
        Map<String, String> fields = new LinkedHashMap<String, String>();
        hold.putFields(fields);
        assertEquals("{downTicks=1}", fields.toString());
    }

    private static IEventListener listener(String text) {
        return new IEventListener() {
            @Override
            public void invoke(Event event) {
            }

            @Override
            public String toString() {
                return text;
            }
        };
    }

    @Test
    @DisplayName("held keys are written at the highest priority of a tick and a frame, and read at the lowest")
    void priorities() throws Exception {
        assertEquals(EventPriority.HIGHEST, priority(HeldKeyListener.class, "writeAtTickStart", ClientTickEvent.class));
        assertEquals(EventPriority.HIGHEST, priority(HeldKeyListener.class, "writeAtFrameStart", RenderTickEvent.class));
        assertEquals(EventPriority.LOWEST, priority(HeldKeyListener.Reader.class, "readAtTickStart", ClientTickEvent.class));
    }

    private static EventPriority priority(Class<?> owner, String method, Class<?> event) throws Exception {
        return owner.getMethod(method, event).getAnnotation(SubscribeEvent.class).priority();
    }

    @Test
    @DisplayName("the listeners before ours are counted without Forge's marks of a priority")
    void place() {
        IEventListener[] listeners = {EventPriority.HIGHEST, listener("ASM: a.Mod@1 tick(X)V"),
                listener("ASM: ours@2 write(X)V"), EventPriority.NORMAL, listener("ASM: b.Mod@3 tick(X)V")};
        assertEquals(1, HeldKeyListener.placeOf(listeners, "ours@2 write"));
        assertEquals(-1, HeldKeyListener.placeOf(listeners, "gone"));
    }
}
