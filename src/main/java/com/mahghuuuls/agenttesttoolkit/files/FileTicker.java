package com.mahghuuuls.agenttesttoolkit.files;

import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Drives the tries of {@link FileKeeper}: from the server's ticks on a dedicated server, and from
 * the client's on a client, whose ticks go on in the menus and while single player is paused.
 */
public final class FileTicker {

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            FileKeeper.tickGame();
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            FileKeeper.tickGame();
        }
    }
}
