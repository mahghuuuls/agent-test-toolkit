package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.LoggingCategory;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Records a non-player entity leaving a server world, in the {@code entity_remove} category.
 *
 * <p>Forge 1.12.2 has no event for an entity leaving a world. Every way out (a death, a
 * {@code setDead}, a dimension trip, a chunk unload) ends in the world calling its listeners'
 * {@code onEntityRemoved}, so one listener is added to each server world as it loads. Everything
 * else a world listener hears is ignored.
 *
 * <p>Players are left out: one player's removal can reach the listener twice, and a player's
 * leaving has its own records. Chunk unloads are left out unless
 * {@code diagnostics.removeIncludeUnloads} is on, because walking into new terrain unloads
 * chunks by the dozen. With the category off, a removal costs one set lookup.
 */
public final class RemovalListener implements IWorldEventListener {

    /** How many dimension departures are remembered while their removal is awaited. */
    private static final int TRAVEL_MEMORY = 256;

    /**
     * Entities seen leaving for another dimension whose removal from the old world has not come
     * yet, with where they left from: the trip moves the old entity to its arrival coordinates
     * before the old world removes it.
     */
    private final TravelMemory travelling = new TravelMemory(TRAVEL_MEMORY);

    /** The worlds this listener was added to, so a world loaded event seen twice adds it once. */
    private final Set<World> worlds = Collections.newSetFromMap(new WeakHashMap<World, Boolean>());

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        World world = event.getWorld();
        if (world != null && !world.isRemote && worlds.add(world)) {
            world.addEventListener(this);
        }
    }

    /**
     * Lowest priority and not for cancelled events, so only a departure that goes ahead is
     * remembered, with the dimension and position it leaves from. The old entity is removed after
     * this, the same tick or the next.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onTravel(EntityTravelToDimensionEvent event) {
        Entity entity = event.getEntity();
        if (entity == null || entity instanceof EntityPlayer || entity.world == null || entity.world.isRemote
                || !ToolkitState.isEnabled(LoggingCategory.ENTITY_REMOVE)) {
            return;
        }
        travelling.departed(entity.getUniqueID().toString(), entity.world.provider.getDimension(),
                entity.posX, entity.posY, entity.posZ);
    }

    @Override
    public void onEntityRemoved(Entity entity) {
        if (entity == null || entity instanceof EntityPlayer || entity.world == null || entity.world.isRemote
                || !ToolkitState.isEnabled(LoggingCategory.ENTITY_REMOVE)) {
            return;
        }
        // An unload is the common case and is dropped first, before anything is read or built.
        boolean dead = entity.isDead;
        if (!dead && !ToolkitConfigLoader.get().isRemoveIncludeUnloads()) {
            return;
        }
        if (!SpawnClassification.shouldRecordType(entity instanceof EntityItem, entity instanceof EntityXPOrb,
                ToolkitConfigLoader.get().isSpawnIncludingItems())) {
            return;
        }
        String uuid = entity.getUniqueID().toString();
        TravelMemory.Departure departure = dead ? travelling.take(uuid) : null;
        boolean living = entity instanceof EntityLivingBase;
        String reason = RemovalReason.of(dead, departure != null, living,
                living ? ((EntityLivingBase) entity).getHealth() : 0.0F);
        // Where it left from. A travelling entity was moved to its arrival coordinates before
        // this removal, so its departure, read when the trip started, is used instead.
        World world = entity.world;
        int dimension = departure == null ? world.provider.getDimension() : departure.getDimension();
        double x = departure == null ? entity.posX : departure.getX();
        double y = departure == null ? entity.posY : departure.getY();
        double z = departure == null ? entity.posZ : departure.getZ();
        if (!ObserverGate.shouldRecord(LoggingCategory.ENTITY_REMOVE, false, dimension, x, y, z)) {
            return;
        }

        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.ENTITY_REMOVE), RecordContext.snapshot(world));
        SessionStamp.apply(record);
        SpawnFields.addSubject(record, EntityNames.registryName(entity), entity.getEntityId(), uuid,
                entity.hasCustomName() ? entity.getCustomNameTag() : null, dimension, x, y, z);
        record.add("ticksExisted", entity.ticksExisted);
        record.add("reason", reason);
        Entity shooter = Projectiles.shooterOf(entity);
        if (shooter != null) {
            EntityNames.add(record, "owner", shooter);
        }
        ToolkitLog.write(record);
    }

    // Everything else a world tells its listeners is not this listener's concern.

    @Override
    public void notifyBlockUpdate(World world, BlockPos pos, IBlockState oldState, IBlockState newState, int flags) {
    }

    @Override
    public void notifyLightSet(BlockPos pos) {
    }

    @Override
    public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {
    }

    @Override
    public void playSoundToAllNearExcept(EntityPlayer player, SoundEvent sound, SoundCategory category,
                                         double x, double y, double z, float volume, float pitch) {
    }

    @Override
    public void playRecord(SoundEvent sound, BlockPos pos) {
    }

    @Override
    public void spawnParticle(int particleId, boolean ignoreRange, double x, double y, double z,
                              double xSpeed, double ySpeed, double zSpeed, int... parameters) {
    }

    @Override
    public void spawnParticle(int id, boolean ignoreRange, boolean minimiseParticleLevel, double x, double y,
                              double z, double xSpeed, double ySpeed, double zSpeed, int... parameters) {
    }

    @Override
    public void onEntityAdded(Entity entity) {
    }

    @Override
    public void broadcastSound(int soundId, BlockPos pos, int data) {
    }

    @Override
    public void playEvent(EntityPlayer player, int type, BlockPos pos, int data) {
    }

    @Override
    public void sendBlockBreakProgress(int breakerId, BlockPos pos, int progress) {
    }
}
