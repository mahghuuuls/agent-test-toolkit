package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Lets the server note, in the same tick, where a teleport at the tick's end put a player.
 *
 * <p>The server notes each player's last good place once a tick, in its network step, and moves the
 * player from there to where the client says it is. Bundles, holds, tours and the inbox act after
 * that step. When the client's answer to such a teleport is handled at the start of the next tick,
 * the noted place is still the one from before the teleport, so the server moves the player over the
 * whole way and looks for blocks in all of it. For the owner of a single-player world nothing limits
 * that move, and a very far teleport stops the server thread for good; any other player's move over
 * 10 blocks is refused as too quick and the position is sent a second time.
 *
 * <p>The game's own method is called, the one its next network step calls first, and only for a
 * player whose teleport is still unconfirmed. Who made the teleport cannot be told, so one that
 * another mod made at the tick's end is covered too, and a test with the toolkit does not show that
 * mod's own far teleport stopping the game; the guide says so. When the method cannot be called, the
 * game goes on as it does without this, and the log says so once.
 */
public final class TeleportArrival {

    /** {@code NetHandlerPlayServer.captureCurrentPosition()}, by the name it has in the released game. */
    private static final String CAPTURE = "func_184342_d";

    /** What is asked of the game, apart from it so the choice of players is tested without one. */
    interface Game<P> {
        TeleportPending.State teleport(P player);

        /** Notes where the player is now, or throws when the game does not allow it. */
        void note(P player) throws ReflectiveOperationException;
    }

    /** Which players are noted, and the end of it at the first refusal. */
    static final class Notes<P> {
        private final Game<P> game;
        private boolean refused;

        Notes(Game<P> game) {
            this.game = game;
        }

        /** One tick's end. The game's refusal is returned the one time it happens, else null. */
        Exception tick(List<P> players) {
            if (refused) {
                return null;
            }
            for (P player : players) {
                if (game.teleport(player) != TeleportPending.State.PENDING) {
                    continue;
                }
                try {
                    game.note(player);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    refused = true;
                    return e;
                }
            }
            return null;
        }
    }

    private final Notes<EntityPlayerMP> notes = new Notes<>(new Game<EntityPlayerMP>() {
        private Method capture;

        @Override
        public TeleportPending.State teleport(EntityPlayerMP player) {
            return TeleportPending.of(player);
        }

        @Override
        public void note(EntityPlayerMP player) throws ReflectiveOperationException {
            if (capture == null) {
                capture = ObfuscationReflectionHelper.findMethod(NetHandlerPlayServer.class, CAPTURE, void.class);
            }
            capture.invoke(player.connection);
        }
    });

    /** Last of the tick's end, so every teleport of the toolkit's own steps in this tick is seen. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onServerTick(TickEvent.ServerTickEvent event) {
        MinecraftServer server = event.phase != TickEvent.Phase.END ? null
                : FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        Exception refusal = notes.tick(server.getPlayerList().getPlayers());
        if (refusal != null) {
            ToolkitLog.error("A teleported player's place cannot be noted; a very far teleport in single player"
                    + " can stop the game", String.valueOf(refusal.getCause() == null ? refusal : refusal.getCause()));
        }
    }
}
