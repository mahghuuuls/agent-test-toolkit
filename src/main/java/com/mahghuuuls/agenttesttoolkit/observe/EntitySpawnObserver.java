package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.LoggingCategory;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Records entities entering the world, excluding those that were merely loaded with a chunk.
 *
 * <p>The chunk-load distinction is what makes this category usable at all. {@code
 * EntityJoinWorldEvent} fires from four call sites and only {@code World#spawnEntity}
 * represents a new spawn; without the discriminator, walking into fresh terrain would produce
 * hundreds of records and bury the one the operator asked about. See
 * {@link SpawnClassification#isNewSpawn(boolean)} for the source reasoning.
 *
 * <p>Checks are ordered cheapest-first and all of them precede record construction, so an
 * excluded spawn costs a flag read and two {@code instanceof} tests.
 *
 * <p>A second listener sees the joins another listener cancelled, in their own category. It
 * learns that a join was cancelled, never by whom: Forge's event does not carry it, and a cancel
 * can come from any listener that ran before this one.
 */
public final class EntitySpawnObserver {

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEntityJoin(EntityJoinWorldEvent event) {
        Entity entity = event.getEntity();
        World world = event.getWorld();
        if (entity == null || world == null || event.isCanceled()) {
            return;
        }

        // Cheapest discriminator first, and the one that removes the most volume by far.
        if (!SpawnClassification.isNewSpawn(entity.addedToChunk)) {
            return;
        }

        boolean includeAll = ToolkitConfigLoader.get().isSpawnIncludingItems();
        if (!SpawnClassification.shouldRecordType(
                entity instanceof EntityItem, entity instanceof EntityXPOrb, includeAll)) {
            return;
        }

        if (!ObserverGate.shouldRecord(LoggingCategory.ENTITY_SPAWN, world.isRemote,
                world.provider.getDimension(), entity.posX, entity.posY, entity.posZ)) {
            return;
        }

        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.ENTITY_SPAWN), RecordContext.snapshot(world));
        SessionStamp.apply(record);

        ResourceLocation id = EntityList.getKey(entity);
        // A player has no entity registry key, so the field is omitted rather than rendered as
        // "null". Players do join through this event, and a login is a real thing to record.
        record.add("entity", id == null ? null : id.toString());
        record.add("entityId", entity.getEntityId());
        if (entity.hasCustomName()) {
            record.add("name", entity.getCustomNameTag());
        }
        record.addEntityPos("pos", entity.posX, entity.posY, entity.posZ);

        // REQ: recorded fields must be readable and correct, not empty or default-valued. The
        // event fires before the entity is added to a chunk but after its constructor has run,
        // so position and health are populated.
        if (entity instanceof EntityLivingBase) {
            EntityLivingBase living = (EntityLivingBase) entity;
            record.addDecimal("health", living.getHealth());
            record.addDecimal("maxHealth", living.getMaxHealth());
        }
        // After the fields earlier versions wrote, so their order is kept for older parsers.
        addIdentity(record, entity);
        ToolkitLog.write(record);
    }

    /**
     * A join another listener cancelled: a non-player entity that was to enter the world, as a
     * new spawn or with its chunk, and did not, unless the world ignored the cancel.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onEntityJoinCancelled(EntityJoinWorldEvent event) {
        Entity entity = event.getEntity();
        World world = event.getWorld();
        if (!event.isCanceled() || entity == null || world == null || entity instanceof EntityPlayer) {
            return;
        }
        if (!SpawnClassification.shouldRecordType(entity instanceof EntityItem, entity instanceof EntityXPOrb,
                ToolkitConfigLoader.get().isSpawnIncludingItems())) {
            return;
        }
        int dimension = world.provider.getDimension();
        if (!ObserverGate.shouldRecord(LoggingCategory.ENTITY_JOIN_CANCELLED, world.isRemote,
                dimension, entity.posX, entity.posY, entity.posZ)) {
            return;
        }
        boolean newSpawn = SpawnClassification.isNewSpawn(entity.addedToChunk);

        LogRecord record = RecordContext.stamp(
                LogRecord.of(EventType.ENTITY_JOIN_CANCELLED), RecordContext.snapshot(world));
        SessionStamp.apply(record);
        SpawnFields.addSubject(record, EntityNames.registryName(entity), entity.getEntityId(),
                entity.getUniqueID().toString(),
                entity.hasCustomName() ? entity.getCustomNameTag() : null,
                dimension, entity.posX, entity.posY, entity.posZ);
        addStack(record, entity);
        record.add("kind", newSpawn ? "newSpawn" : "chunkLoad");
        // A new spawn marked to force its way in enters anyway: the world reads the cancel only
        // for entities that are not forced. A chunk load always obeys it.
        if (newSpawn && entity.forceSpawn) {
            record.add("forced", true);
        }
        ToolkitLog.write(record);
    }

    /** The UUID, and a dropped item's stack or an orb's experience. */
    private static void addIdentity(LogRecord record, Entity entity) {
        SpawnFields.addUuid(record, entity.getUniqueID().toString());
        addStack(record, entity);
    }

    /** A dropped item's stack or an orb's experience; nothing for any other entity. */
    private static void addStack(LogRecord record, Entity entity) {
        if (entity instanceof EntityItem) {
            // Set in the item entity's constructor, before it joins, so it is read here; a mod
            // that sets the stack only after spawning shows item=empty.
            ItemStack stack = ((EntityItem) entity).getItem();
            ResourceLocation item = stack.isEmpty() ? null : Item.REGISTRY.getNameForObject(stack.getItem());
            SpawnFields.addItem(record, stack.isEmpty() ? null : (item == null ? "unknown" : item.toString()),
                    stack.getCount(), stack.getMetadata(), stack.hasTagCompound());
        } else if (entity instanceof EntityXPOrb) {
            SpawnFields.addXp(record, ((EntityXPOrb) entity).xpValue);
        }
    }
}
