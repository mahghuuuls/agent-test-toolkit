package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventBus;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.IEventListener;
import net.minecraftforge.fml.common.eventhandler.ListenerList;
import net.minecraftforge.fml.common.gameevent.InputEvent;

import java.lang.reflect.Field;

/** Listens to Forge's key event on its own bus while something runs, as a mod does. */
final class KeyEvents {

    private KeyEvents() {
    }

    /** Put in directly: the bus's own register asks the running loader which mod is calling. */
    static void listen(IEventListener listener, Runnable during) throws ReflectiveOperationException {
        Field id = EventBus.class.getDeclaredField("busID");
        id.setAccessible(true);
        int bus = id.getInt(MinecraftForge.EVENT_BUS);
        ListenerList events = new InputEvent.KeyInputEvent().getListenerList();
        events.register(bus, EventPriority.NORMAL, listener);
        try {
            during.run();
        } finally {
            events.unregister(bus, listener);
        }
    }
}
