package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

/**
 * Waits until a named player is online with a toolkit client that has said hello, the moment
 * that client can be sent a step: a test of two clients starts with it, so its first forwarded
 * step is never refused only because the second client is still joining.
 *
 * <p>The player is looked up by name at every poll, never held, so a player who joins, leaves and
 * joins again is judged as they are now. A hello is forgotten at logout, so a client that left is
 * waited for again.
 */
public final class ClientPresentWait implements WaitCondition {

    public static final String KIND = "client";

    private final MinecraftServer server;
    private final String playerName;
    /** Whether the player was online at the last poll, for the record of a timeout. */
    private boolean online;
    /** The version the client said hello with, once it has. */
    private String helloVersion;

    public ClientPresentWait(MinecraftServer server, String playerName) {
        this.server = server;
        this.playerName = playerName;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        EntityPlayerMP player = server == null || server.getPlayerList() == null
                ? null : server.getPlayerList().getPlayerByUsername(playerName);
        online = player != null;
        helloVersion = player == null ? null : ClientCapabilities.helloVersion(player);
        return decide(online, helloVersion) ? Poll.satisfied() : Poll.pending();
    }

    /** Ready: online, and the client said hello with any toolkit version. */
    static boolean decide(boolean online, String helloVersion) {
        return online && helloVersion != null;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public String subject() {
        return "player=" + playerName;
    }

    @Override
    public void describe(LogRecord record) {
        record.add("player", playerName);
        record.add("online", online);
        if (helloVersion != null) {
            record.add("clientVersion", helloVersion);
        }
    }
}
