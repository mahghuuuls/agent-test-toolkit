package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;

/**
 * The land this client has for a picture, and the wait for the land one asks. What the client
 * received is counted from its own chunks; whether land in view still waits to be drawn is the
 * game's own answer, which a render mod may give for itself or leave empty.
 */
public final class LandInView {

    private final int[] chunks;
    private final QuietFrames frames = new QuietFrames();
    private int ticksLeft;
    private boolean ready;
    private int missing;
    private String firstMissing;

    /** @param chunks the lowest x and z and the highest, both included */
    public LandInView(int[] chunks, int ticks) {
        this.chunks = chunks;
        this.ticksLeft = ticks;
    }

    /** One client tick of the wait; false when its time is over. */
    public boolean tick() {
        return ready || ticksLeft-- > 0;
    }

    /** Whether the land was there and drawn once; from then on the picture waits no more. */
    public boolean isReady() {
        return ready;
    }

    /** Whether the client has every chunk now: before that, no frame needs to be drawn as the picture. */
    public boolean isThere(Minecraft mc) {
        missing = 0;
        firstMissing = null;
        for (int x = chunks[0]; x <= chunks[2]; x++) {
            for (int z = chunks[1]; z <= chunks[3]; z++) {
                if (mc.world.getChunkProvider().getLoadedChunk(x, z) == null) {
                    if (missing++ == 0) {
                        firstMissing = x + "," + z;
                    }
                }
            }
        }
        return missing == 0;
    }

    /** The end of a frame in which this picture was the next one due; whether that frame can be it. */
    public boolean frame(Minecraft mc) {
        ready |= frames.frame(isThere(mc), isPending(mc), System.nanoTime());
        return ready;
    }

    /** Why the land did not come, on the failed picture's record. */
    public void describeMissing(Minecraft mc, LogRecord record) {
        isThere(mc);
        record.add("missingChunks", missing).add("firstMissingChunk", firstMissing)
                .add("viewDistance", mc.gameSettings.renderDistanceChunks).add("landPending", isPending(mc))
                // With no chunk missing these two say why: a slow game, or land that never stopped changing.
                .add("framesDrawn", frames.getDrawn()).add("quietFramesMost", frames.getLongest());
    }

    private static boolean isPending(Minecraft mc) {
        return !mc.renderGlobal.hasNoChunkUpdates();
    }

    /** What every picture taken in a world says of its land; nothing at a menu. */
    public static void describe(Minecraft mc, LogRecord record) {
        Entity viewer = mc.getRenderViewEntity();
        if (mc.world == null || viewer == null) {
            return;
        }
        int distance = mc.gameSettings.renderDistanceChunks;
        int side = 2 * distance + 1;
        // From the position itself: after a teleport the entity's own chunk is still the old one until its next tick.
        int centreX = MathHelper.floor(viewer.posX) >> 4;
        int centreZ = MathHelper.floor(viewer.posZ) >> 4;
        int there = 0;
        for (int x = centreX - distance; x <= centreX + distance; x++) {
            for (int z = centreZ - distance; z <= centreZ + distance; z++) {
                if (mc.world.getChunkProvider().getLoadedChunk(x, z) != null) {
                    there++;
                }
            }
        }
        record.add("viewDistance", distance).add("landChunks", there).add("landExpected", side * side)
                .add("landPending", isPending(mc));
    }
}
