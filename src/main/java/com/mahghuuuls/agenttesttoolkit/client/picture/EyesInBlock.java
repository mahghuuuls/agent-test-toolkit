package com.mahghuuuls.agenttesttoolkit.client.picture;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.RenderBlockOverlayEvent;

/**
 * Where the camera of the frame being drawn stands: in which block, and whether the game covered the
 * view with that block, as it does for a head inside a solid one.
 */
public final class EyesInBlock {

    /** What {@link Seen#getBlock} says in the open. */
    public static final String NONE = "none";

    /** One frame's answer. */
    public static final class Seen {
        private final String block;
        private final boolean covered;
        private final boolean hidden;

        Seen(String block, boolean covered, boolean hides) {
            this.block = block;
            this.covered = covered;
            this.hidden = covered || hides;
        }

        /** The id of the block with the camera's point in it, or {@code none} for air. */
        public String getBlock() {
            return block;
        }

        /** Whether the game drew the block over the whole view. */
        public boolean isCovered() {
            return covered;
        }

        /** Whether the block hides what a picture is of, covered or not: a spectator's view is never covered. */
        public boolean isHidden() {
            return hidden;
        }
    }

    private boolean covered;

    /** At a frame's start. */
    public void frameStarts() {
        covered = false;
    }

    /** To be called for an overlay that no mod cancelled: the game draws it next. */
    public void overlay(RenderBlockOverlayEvent event) {
        covered |= event.getOverlayType() == RenderBlockOverlayEvent.OverlayType.BLOCK;
    }

    /** At the frame's end; null when no world is drawn. */
    public Seen read(Minecraft mc, float partialTick) {
        Entity viewer = mc.getRenderViewEntity();
        if (mc.world == null || viewer == null) {
            return null;
        }
        // The point the frame was drawn from, also behind the player and for a picture's own camera.
        Vec3d camera = ActiveRenderInfo.projectViewFromEntity(viewer, partialTick);
        BlockPos at = new BlockPos(camera);
        IBlockState state = mc.world.getBlockState(at);
        if (state.getBlock().isAir(state, mc.world, at)) {
            return new Seen(NONE, covered, false);
        }
        return new Seen(String.valueOf(state.getBlock().getRegistryName()), covered, hides(state));
    }

    /**
     * Whether nothing can be seen from inside this block. Leaves call themselves solid when the player
     * chose fast graphics, and a barrier is solid but never drawn: both hide nothing.
     */
    static boolean hides(IBlockState state) {
        return state.getRenderType() != EnumBlockRenderType.INVISIBLE && state.getMaterial() != Material.LEAVES
                && (state.causesSuffocation() || state.isOpaqueCube());
    }
}
