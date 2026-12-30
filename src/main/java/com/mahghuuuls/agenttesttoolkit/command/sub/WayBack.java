package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.world.PlacingTeleporter;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.GameType;

/** Where and how a player was before a tour took them, and the way back there. */
final class WayBack {

    private final int dimension;
    private final double[] position;
    private final float[] view;
    private final GameType mode;
    private final boolean mightFly;
    private final boolean flew;

    WayBack(EntityPlayerMP player) {
        dimension = player.dimension;
        position = new double[] {player.posX, player.posY, player.posZ};
        view = new float[] {player.rotationYaw, player.rotationPitch};
        mode = player.interactionManager.getGameType();
        mightFly = player.capabilities.allowFlying;
        flew = player.capabilities.isFlying;
    }

    int getDimension() {
        return dimension;
    }

    /**
     * Puts a player there who may be riding, far away or in another dimension.
     *
     * @return whether they are there; a mod can forbid the travel
     */
    static boolean put(EntityPlayerMP player, int dimension, double[] position, float[] view) {
        if (player.isRiding()) {
            player.dismountRidingEntity();
        }
        if (player.dimension != dimension) {
            player.changeDimension(dimension, new PlacingTeleporter(position, view));
        }
        // The numbers mean somewhere else in another dimension.
        if (player.dimension == dimension) {
            if (player.connection != null) {
                player.connection.setPlayerLocation(position[0], position[1], position[2], view[0], view[1]);
            } else {
                player.setLocationAndAngles(position[0], position[1], position[2], view[0], view[1]);
            }
        }
        // A mount that did not let go takes its rider along again.
        return player.dimension == dimension && !player.isRiding()
                && player.getDistanceSq(position[0], position[1], position[2]) < 0.0001D;
    }

    /** @param back the player as they are now; null when they are gone. @return whether they are back */
    boolean go(EntityPlayerMP back) {
        if (back == null || back.isDead || back.getHealth() <= 0.0F) {
            return false;
        }
        boolean there = put(back, dimension, position, view);
        if (back.interactionManager.getGameType() == mode) {
            back.capabilities.allowFlying = mightFly;
            back.capabilities.isFlying = flew;
        } else {
            // Somebody changed the game mode during the tour: that mode says who may fly, not the old one.
            back.interactionManager.getGameType().configurePlayerCapabilities(back.capabilities);
        }
        back.sendPlayerAbilities();
        back.fallDistance = 0.0F;
        return there;
    }
}
