package com.mahghuuuls.agenttesttoolkit.proxy;

/**
 * The server side of the sided proxy, and the reason the split exists.
 *
 * <p>Client only classes must never be reachable from common code, because a
 * dedicated server does not have them: touching one throws {@code NoClassDefFoundError} at
 * <b>load time</b>, before anything can catch it, and the server simply fails to start. It is
 * the most common way a Forge 1.12.2 mod breaks a dedicated server.
 *
 * <p>This class does nothing on purpose. Everything client specific lives in
 * {@code ClientProxy}, which Forge instantiates only on a physical client, and which is named
 * as a string in the {@code @SidedProxy} annotation rather than referenced as a type. That
 * string is the boundary: nothing on the server path ever mentions the client class.
 *
 * <p>This project's dedicated server surface is its least verified, since external multiplayer
 * testing is under an accepted waiver. The split is therefore structural rather than something
 * to be careful about.
 */
public class CommonProxy {

    /** Called while the mod is constructed, before most other mods. Does nothing on a server. */
    public void constructed() {
    }

    /** Every mod has loaded and registered its listeners. */
    public void loaded() {
    }

    /** Called from mod initialization. Does nothing on a server; on a client, also installs the screenshot taker. */
    public void applyClientDefaults() {
    }

    /**
     * Whether a single-player world is open to LAN. Asked through the proxy because only a client
     * has the integrated server's class; a dedicated server has no such state.
     */
    public boolean isOpenToLan(net.minecraft.server.MinecraftServer server) {
        return false;
    }
}
