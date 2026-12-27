package com.mahghuuuls.agenttesttoolkit.hold;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.UUID;

/**
 * Runs the holds at each server tick's end, against the server's own players.
 *
 * <p>At the tick's end, after the players' moves of that tick were applied, so a drift is put back
 * before the next tick. Subscribed with a high priority so it runs before the bundles advance in
 * the same phase: a bundle waiting for a hold sees it end in the tick it ended, whatever order the
 * handlers were registered in.
 */
public final class HoldTicker {

    /** The server's online players, as the holds read and move them. */
    public static final Holds.PlayerSource GAME = new Holds.PlayerSource() {
        @Override
        public Holds.HeldPlayer find(UUID player) {
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            EntityPlayerMP found = server == null || server.getPlayerList() == null ? null
                    : server.getPlayerList().getPlayerByUUID(player);
            return found == null ? null : new GamePlayer(found);
        }
    };

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && Holds.any()) {
            Holds.tick(GAME);
        }
    }

    /** One server player, read and moved through the game's public calls. */
    private static final class GamePlayer implements Holds.HeldPlayer {
        private final EntityPlayerMP player;

        GamePlayer(EntityPlayerMP player) {
            this.player = player;
        }

        @Override
        public boolean isDead() {
            // On the death screen the player is still listed, at zero health; a respawn makes a new one.
            return player.isDead || player.getHealth() <= 0.0F;
        }

        @Override
        public int dimension() {
            return player.dimension;
        }

        @Override
        public boolean isRiding() {
            return player.isRiding();
        }

        @Override
        public double[] place() {
            return new double[] {player.posX, player.posY, player.posZ, player.rotationYaw, player.rotationPitch};
        }

        @Override
        public void teleport(Hold hold) {
            if (player.connection != null) {
                // The public teleport, which also tells the client; the server then ignores the
                // client's moves until it confirms, which is why a hold teleports only on a drift.
                player.connection.setPlayerLocation(hold.getX(), hold.getY(), hold.getZ(), hold.getYaw(),
                        hold.getPitch());
            } else {
                // A player with no connection, such as a mod's fake player, has no client to tell.
                player.setLocationAndAngles(hold.getX(), hold.getY(), hold.getZ(), hold.getYaw(), hold.getPitch());
            }
        }

        @Override
        public int teleportCount() {
            return TeleportCount.of(player);
        }

        @Override
        public double fallen() {
            return player.fallDistance;
        }

        @Override
        public void clearFall() {
            player.fallDistance = 0.0F;
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.snapshot(player.world);
        }
    }

    /** The player as a hold reads them, for the command that starts a hold. */
    public static Holds.HeldPlayer of(EntityPlayerMP player) {
        return new GamePlayer(player);
    }
}
