package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleRecorder;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The screen each player's client last said is open. One word per player, forgotten when they
 * leave; a client older than 1.15.0 never says one, so its screen is {@link #UNKNOWN}.
 */
public final class OpenScreens {

    /** The client has not said which screen is open: it is older, or it left. */
    public static final String UNKNOWN = BundleRecorder.UNKNOWN_SCREEN;

    private static final Map<UUID, String> SCREENS = new HashMap<UUID, String>();

    private OpenScreens() {
    }

    /** Listens to the clients and answers a run's end record. Called once at mod start. */
    public static void install() {
        ToolkitChannel.setOpenScreenReceiver(OpenScreens::said);
        BundleRecorder.setOpenScreens(OpenScreens::of);
    }

    static synchronized void said(UUID player, String screen) {
        SCREENS.put(player, screen);
    }

    /** The class of the player's open screen, {@code none}, or {@link #UNKNOWN}. */
    public static synchronized String of(UUID player) {
        String screen = SCREENS.get(player);
        return screen == null ? UNKNOWN : screen;
    }

    static synchronized void loggedOut(UUID player) {
        SCREENS.remove(player);
    }

    /** Registered on the event bus at mod start. */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null) {
                loggedOut(event.player.getUniqueID());
            }
        }
    }
}
