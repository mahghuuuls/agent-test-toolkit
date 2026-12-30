package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.InputRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The players whose view distance a test set and did not reset, so the end of the test session can ask
 * their clients to put it back. A client that leaves does so by itself; asking one that has nothing to
 * put back changes nothing. Server thread only.
 */
public final class TestDistances {

    private static final Set<UUID> SET = new LinkedHashSet<UUID>();

    private TestDistances() {
    }

    static void asked(UUID player, InputOptions options) {
        if (InputOptions.RESET.equals(options.getMode())) {
            SET.remove(player);
        } else {
            SET.add(player);
        }
    }

    /** A client that leaves puts its own value back. */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null) {
                SET.remove(event.player.getUniqueID());
            }
        }
    }

    /** The test session is over. */
    public static void endAll() {
        List<UUID> players = new ArrayList<UUID>(SET);
        SET.clear();
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        for (UUID id : players) {
            EntityPlayerMP player = server == null ? null : server.getPlayerList().getPlayerByUUID(id);
            if (player != null) {
                reset(player);
            }
        }
    }

    private static void reset(EntityPlayerMP player) {
        String token = ClientSubCommand.newToken();
        long tick = player.world.getTotalWorldTime();
        InputOptions reset = InputOptions.parse(new String[] {InputOptions.DISTANCE, InputOptions.RESET});
        if (!ToolkitChannel.send(new InputRequest(reset, token, tick), player)) {
            return;
        }
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.CLIENT_ACTION), player)
                .add("action", "requested").add("player", player.getName());
        ClientCapabilities.addIdentity(record, player);
        ToolkitLog.write(record.add("step", InputOptions.DISTANCE).add("options", InputOptions.RESET)
                .add("reason", "sessionStopped").add("requestTick", tick));
        ClientCapabilities.expectAction(player, InputOptions.DISTANCE, tick, token, "");
    }
}
