package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.Map;

/**
 * Waits until a named player is online with a toolkit client that has said hello, the moment
 * that client can be sent a step: a test of two clients starts with it, so its first forwarded
 * step is never refused only because the second client is still joining.
 *
 * <p>The player is looked up by name at every poll, never held, so a player who joins, leaves and
 * joins again is judged as they are now. A hello is forgotten at logout, so a client that left is
 * waited for again. Each poll keeps what it found ({@link ClientReadiness}): the record and a
 * timeout's message say whether the player was online, whether the client has the toolkit, whether
 * it said hello, with which version, and whether it allows actions. The wait passes on a hello
 * whatever it says about actions; the record then says {@code allowActions=false}.
 *
 * <p>While a reconnect the toolkit asked of that player is not finished, the wait stays pending,
 * also while the connection it is about to leave is still open. A leave the client makes through
 * its own request channel is not known here before the logout.
 */
public final class ClientPresentWait implements WaitCondition {

    public static final String KIND = "client";

    private final MinecraftServer server;
    private final String playerName;
    /** What the last poll found; before any poll, an offline player. */
    private ClientReadiness readiness;

    public ClientPresentWait(MinecraftServer server, String playerName) {
        this.server = server;
        this.playerName = playerName;
        this.readiness = offline(false);
    }

    @Override
    public Poll poll(int elapsedTicks) {
        EntityPlayerMP player = server == null || server.getPlayerList() == null
                ? null : server.getPlayerList().getPlayerByUsername(playerName);
        // By name, so a player who is away is still known to be on the way back.
        boolean reconnecting = ClientCapabilities.isReconnecting(playerName,
                ToolkitConfigLoader.get().getInboxRejoinWindowSeconds() * 1000L);
        readiness = player == null ? offline(reconnecting)
                : new ClientReadiness(playerName, true, ToolkitChannel.clientSpeaksActions(player),
                ClientCapabilities.helloVersion(player), ClientCapabilities.allowsActions(player),
                reconnecting);
        return readiness.ready() ? Poll.satisfied() : Poll.pending();
    }

    private ClientReadiness offline(boolean reconnecting) {
        return new ClientReadiness(playerName, false, false, null, null, reconnecting);
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** The readiness fields, after a timeout's or a cancellation's key, so the failure says why. */
    @Override
    public String subject() {
        return readiness.text();
    }

    @Override
    public void describe(LogRecord record) {
        for (Map.Entry<String, String> field : readiness.fields().entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
    }
}
