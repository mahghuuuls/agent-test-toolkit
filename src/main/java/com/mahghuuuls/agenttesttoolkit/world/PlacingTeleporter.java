package com.mahghuuuls.agenttesttoolkit.world;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ITeleporter;

/**
 * Places an entity arriving in another dimension at one position and view, and does nothing else.
 *
 * <p>The game's own teleporter looks for a nether portal near the arrival point and builds one when
 * there is none, builds the End's obsidian platform, and from the End plays the credits. A test
 * that moves a player must change none of that, so this one only sets the position and view. Forge
 * calls it only for its {@link #placeEntity}; being another class than the game's teleporter is
 * what tells Forge not to use the game's End and credits handling.
 *
 * <p>Without a position it uses the world spawn, raised to the first block a player can stand on so
 * they do not arrive inside the ground. Only the Overworld is moved to without a position: another
 * dimension's spawn can be over nothing, such as the End's, which is safe only with the platform the
 * game's portal builds and this teleporter does not.
 */
public final class PlacingTeleporter implements ITeleporter {

    /** How the place was chosen, for the record. */
    public static final String ASKED_POSITION = "position";
    public static final String ASKED_SPAWN = "spawn";

    private final double[] position;
    private final float[] view;

    /**
     * @param position x, y, z; null for the world spawn's top block
     * @param view     yaw and pitch; null to keep the entity's own
     */
    public PlacingTeleporter(double[] position, float[] view) {
        this.position = position == null ? null : position.clone();
        this.view = view == null ? null : view.clone();
    }

    /** What the place is: {@link #ASKED_POSITION}, or {@link #ASKED_SPAWN} without a position. */
    public static String askedFor(boolean hasPosition) {
        return hasPosition ? ASKED_POSITION : ASKED_SPAWN;
    }

    @Override
    public void placeEntity(World world, Entity entity, float yaw) {
        double x;
        double y;
        double z;
        if (position != null) {
            x = position[0];
            y = position[1];
            z = position[2];
        } else {
            BlockPos spawn = world.getTopSolidOrLiquidBlock(world.getSpawnPoint());
            x = spawn.getX() + 0.5D;
            y = spawn.getY();
            z = spawn.getZ() + 0.5D;
        }
        float newYaw = view == null ? entity.rotationYaw : view[0];
        float newPitch = view == null ? entity.rotationPitch : view[1];
        entity.setLocationAndAngles(x, y, z, newYaw, newPitch);
        // Momentum from the old world would carry the entity off the place at once.
        entity.motionX = 0.0D;
        entity.motionY = 0.0D;
        entity.motionZ = 0.0D;
    }
}
