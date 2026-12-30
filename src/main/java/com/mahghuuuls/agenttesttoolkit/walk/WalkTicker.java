package com.mahghuuuls.agenttesttoolkit.walk;

import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Looks after the owners' tours once a tick, and brings a leaving owner back before the server saves them. */
public final class WalkTicker {

    /** Before the bundles, which wait for the tour. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && Walks.any()) {
            Walks.tick();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player != null) {
            Walks.end(event.player.getUniqueID(), WalkRun.LEFT);
        }
    }
}
