package com.mahghuuuls.agenttesttoolkit.client.look;

import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** The block a player looks at, far beyond their reach, by the same outline as the crosshair's. */
public final class FarLook {

    public static final double RANGE = 128.0D;
    /** The game's own ray gives up after 200 blocks crossed, which a slanted one reaches before 128 blocks. */
    private static final int PARTS = 2;

    private FarLook() {
    }

    /** The first block on the way, or null. */
    public static RayTraceResult from(World world, Vec3d eyes, Vec3d look) {
        for (int part = 0; part < PARTS; part++) {
            RayTraceResult hit = world.rayTraceBlocks(eyes.add(look.scale(RANGE * part / PARTS)),
                    eyes.add(look.scale(RANGE * (part + 1) / PARTS)), false, false, false);
            if (hit != null && hit.typeOfHit == RayTraceResult.Type.BLOCK) {
                return hit;
            }
        }
        return null;
    }
}
