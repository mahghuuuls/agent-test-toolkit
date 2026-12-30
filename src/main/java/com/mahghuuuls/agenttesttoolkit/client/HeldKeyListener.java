package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.IEventListener;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Writes every held key before other mods read the keyboard; its {@link Reader} reads after them
 * what is left.
 *
 * <p>Registered while the mod is constructed and at the highest priority, so only a listener that
 * asks for the same priority and was registered earlier runs before it. How many do is counted
 * from Forge's own list, since such a mod reads a held key as up and a record must not hide it.
 */
public final class HeldKeyListener {

    /** Forge numbers its event buses; there are few, and the game's own is among the first. */
    private static final int MAX_BUSES = 16;

    private HeldKeyListener() {
    }

    public static void register() {
        HeldKeyListener listener = new HeldKeyListener();
        MinecraftForge.EVENT_BUS.register(listener);
        RawHold.listenersBefore(listener::before);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void writeAtTickStart(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            RawHold.writeAll();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void writeAtFrameStart(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            RawHold.writeAll();
        }
    }

    /**
     * Registered when every mod has loaded, at the lowest priority: listeners of one priority run in
     * the order they were registered, so this one runs after those of the other mods.
     */
    public static final class Reader {

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void readAtTickStart(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.START) {
                RawHold.readAll();
            }
        }
    }

    private String before() {
        TickEvent.ClientTickEvent event = new TickEvent.ClientTickEvent(TickEvent.Phase.START);
        for (int bus = 0; bus < MAX_BUSES; bus++) {
            IEventListener[] listeners;
            try {
                listeners = event.getListenerList().getListeners(bus);
            } catch (RuntimeException noSuchBus) {
                break;
            }
            int place = placeOf(listeners, this + " writeAtTickStart");
            if (place >= 0) {
                return String.valueOf(place);
            }
        }
        return "unknown";
    }

    /** How many listeners stand before the one whose text names this method; -1 without it. Forge's marks of a priority are no listeners. */
    static int placeOf(IEventListener[] listeners, String method) {
        int before = 0;
        for (IEventListener listener : listeners) {
            if (listener instanceof EventPriority) {
                continue;
            }
            if (String.valueOf(listener).contains(method)) {
                return before;
            }
            before++;
        }
        return -1;
    }
}
