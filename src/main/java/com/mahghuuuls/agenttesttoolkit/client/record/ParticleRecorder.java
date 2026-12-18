package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;

/**
 * Writes one {@code PARTICLES} line for each tick with new particles, from two places that see
 * different ones. The world is asked for particles by type; some of those are never drawn, for
 * their distance or the video setting. The particle manager's lists hold what was really added,
 * also what a mod or a breaking potion adds without asking the world. Both are only read.
 */
final class ParticleRecorder implements Recorder, IWorldEventListener {

    /** {@code ParticleManager.fxLayers}. */
    private static final String LAYERS = "field_78876_b";

    private final TopCounts asked = new TopCounts();
    private final TopCounts added = new TopCounts();
    private Lines lines;
    /** The lists of the running game's manager; null when they cannot be read. */
    private Collection<?>[][] layers;
    private Set<Object> before = emptySet();
    private double minX;
    private double minY;
    private double minZ;
    private double maxX;
    private double maxY;
    private double maxZ;

    private static Set<Object> emptySet() {
        return Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
    }

    @Override
    public String refusal(Minecraft mc) {
        return null;
    }

    @Override
    public int linesPerTick() {
        return 1;
    }

    @Override
    public void begin(Minecraft mc, Lines recording) {
        lines = recording;
        try {
            layers = (Collection<?>[][]) ObfuscationReflectionHelper.findField(ParticleManager.class, LAYERS)
                    .get(mc.effectRenderer);
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            layers = null;
        }
        readLists();
        added.clear();
    }

    /** Another mod may have changed the lists into something this cannot read; the line then says so. */
    private void readLists() {
        if (layers == null) {
            return;
        }
        try {
            readAdded();
        } catch (RuntimeException unreadable) {
            layers = null;
            added.clear();
        }
    }

    /** What the lists hold now that they did not hold at the last tick's end. */
    private void readAdded() {
        Set<Object> now = emptySet();
        for (Collection<?>[] layer : layers) {
            for (Collection<?> list : layer) {
                for (Object particle : list) {
                    if (now.add(particle) && !before.contains(particle)) {
                        added.add(className(particle));
                    }
                }
            }
        }
        before = now;
    }

    /** The game's own classes by their short name, a mod's in full. */
    private static String className(Object particle) {
        String name = particle.getClass().getName();
        // Not through the class's Package, which is null for a class the game's own loader made.
        String base = Particle.class.getName();
        String own = base.substring(0, base.lastIndexOf('.') + 1);
        return name.startsWith(own) ? name.substring(own.length()) : name;
    }

    private void ask(int id, double x, double y, double z) {
        if (asked.isEmpty()) {
            minX = maxX = x;
            minY = maxY = y;
            minZ = maxZ = z;
        }
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
        EnumParticleTypes type = EnumParticleTypes.getParticleFromId(id);
        asked.add(type == null ? "id" + id : type.getParticleName());
    }

    @Override
    public void tickEnd(Minecraft mc) {
        readLists();
        if (asked.isEmpty() && added.isEmpty()) {
            return;
        }
        LogRecord record = lines.next(EventType.PARTICLES);
        if (record != null) {
            if (!asked.isEmpty()) {
                record.add("asked", asked.text()).add("box", String.format(Locale.ROOT,
                        "%.2f,%.2f,%.2f,%.2f,%.2f,%.2f", minX, minY, minZ, maxX, maxY, maxZ));
            }
            record.add("added", layers == null ? "unavailable" : added.isEmpty() ? "none" : added.text());
            ToolkitLog.write(record);
        }
        asked.clear();
        added.clear();
    }

    @Override
    public void finish(Minecraft mc) {
        // No summary.
    }

    @Override
    public void spawnParticle(int particleID, boolean ignoreRange, double xCoord, double yCoord, double zCoord,
                              double xSpeed, double ySpeed, double zSpeed, int... parameters) {
        ask(particleID, xCoord, yCoord, zCoord);
    }

    @Override
    public void spawnParticle(int id, boolean ignoreRange, boolean minimiseParticleLevel, double x, double y, double z,
                              double xSpeed, double ySpeed, double zSpeed, int... parameters) {
        ask(id, x, y, z);
    }

    // The rest of what a world tells its listeners is no particle.

    @Override
    public void notifyBlockUpdate(World worldIn, BlockPos pos, IBlockState oldState, IBlockState newState, int flags) {
    }

    @Override
    public void notifyLightSet(BlockPos pos) {
    }

    @Override
    public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {
    }

    @Override
    public void playSoundToAllNearExcept(EntityPlayer player, SoundEvent soundIn, SoundCategory category, double x,
                                         double y, double z, float volume, float pitch) {
    }

    @Override
    public void playRecord(SoundEvent soundIn, BlockPos pos) {
    }

    @Override
    public void onEntityAdded(Entity entityIn) {
    }

    @Override
    public void onEntityRemoved(Entity entityIn) {
    }

    @Override
    public void broadcastSound(int soundID, BlockPos pos, int data) {
    }

    @Override
    public void playEvent(EntityPlayer player, int type, BlockPos blockPosIn, int data) {
    }

    @Override
    public void sendBlockBreakProgress(int breakerId, BlockPos pos, int progress) {
    }
}
