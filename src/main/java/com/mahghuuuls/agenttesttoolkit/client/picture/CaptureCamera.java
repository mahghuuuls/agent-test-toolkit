package com.mahghuuuls.agenttesttoolkit.client.picture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.event.EntityViewRenderEvent;

/**
 * The camera of one pictured frame, turned around the player's eyes. It changes how that frame is
 * drawn and nothing of the player: their view setting is put back at the frame's end, and their
 * place and angles are only read.
 */
public final class CaptureCamera {

    private static final int FROM_BEHIND = 1;

    private double[] asked;
    private int savedView;
    private boolean set;
    private boolean inBlock;

    /** Draws the frame that starts now from this side: yaw from where the player looks, pitch, distance. */
    public void arm(Minecraft mc, double[] camera) {
        asked = camera;
        savedView = mc.gameSettings.thirdPersonView;
        // The game then draws the own player and leaves the hand and the crosshair out.
        mc.gameSettings.thirdPersonView = FROM_BEHIND;
        lookForChunks(mc);
    }

    public void disarm(Minecraft mc) {
        set = false;
        if (asked == null) {
            return;
        }
        asked = null;
        mc.gameSettings.thirdPersonView = savedView;
        lookForChunks(mc);
    }

    /** The game looks for the chunks in view only when the player moves or turns; here only the camera does. */
    private static void lookForChunks(Minecraft mc) {
        mc.renderGlobal.setDisplayListEntitiesDirty();
    }

    /** To be called after every other listener of the event, so no mod moves this camera afterwards. */
    public void place(EntityViewRenderEvent.CameraSetup event) {
        if (asked == null) {
            return;
        }
        Entity eyes = event.getEntity();
        float partial = (float) event.getRenderPartialTicks();
        double yaw = eyes.prevRotationYaw + (eyes.rotationYaw - eyes.prevRotationYaw) * partial + asked[0];
        double pitch = asked[1];
        double distance = asked[2];
        // Drops what came before: the game's own distance with its wall check, the hurt tilt and the bobbing.
        GlStateManager.loadIdentity();
        GlStateManager.translate(0.0F, 0.0F, (float) -distance);
        event.setYaw((float) yaw + 180.0F);
        event.setPitch((float) pitch);
        event.setRoll(0.0F);

        double turn = Math.toRadians(yaw);
        double tilt = Math.toRadians(pitch);
        double x = eyes.prevPosX + (eyes.posX - eyes.prevPosX) * partial + Math.sin(turn) * Math.cos(tilt) * distance;
        double y = eyes.prevPosY + (eyes.posY - eyes.prevPosY) * partial + eyes.getEyeHeight()
                + Math.sin(tilt) * distance;
        double z = eyes.prevPosZ + (eyes.posZ - eyes.prevPosZ) * partial - Math.cos(turn) * Math.cos(tilt) * distance;
        inBlock = eyes.world.getBlockState(new BlockPos(MathHelper.floor(x), MathHelper.floor(y),
                MathHelper.floor(z))).getMaterial().isSolid();
        set = true;
    }

    /** Whether the armed frame was drawn from that side; false when no world was drawn in it. */
    public boolean isSet() {
        return set;
    }

    /** Whether the camera stood inside a solid block, which then hides the view or shows through it. */
    public boolean isInBlock() {
        return inBlock;
    }
}
