package com.mahghuuuls.agenttesttoolkit.tour;

import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Moves the tours on, and brings a leaving player back before the server saves them. */
public final class TourTicker {

    /**
     * At the priority of the holds, and registered after them, so a hold that ended in this tick ends
     * its tour in this tick; before the bundles, which wait for the tour.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && Tours.any()) {
            Tours.tick();
        }
    }

    /** The server tells of the leave before it saves the player, so the first place is what is saved. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player != null) {
            Tours.end(event.player.getUniqueID(), TourRun.LEFT);
        }
    }
}
