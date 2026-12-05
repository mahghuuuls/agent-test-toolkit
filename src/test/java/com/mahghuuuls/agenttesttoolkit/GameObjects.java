package com.mahghuuuls.agenttesttoolkit;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfig;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.projectile.EntityTippedArrow;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Bootstrap;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.DimensionManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Game objects for tests, made without running the game's constructors: the registries are
 * filled once by the game's own bootstrap, and a world or an entity is allocated and given only
 * the fields the code under test reads. Tests only.
 */
public final class GameObjects {

    private GameObjects() {
    }

    /** Fills the game's registries once, so a vanilla entity has its registry name. */
    public static synchronized void bootstrap() {
        Bootstrap.register();
    }

    /**
     * A pig with this UUID at this position, with no tags, no custom name and 10 health, so
     * {@code isEntityAlive} and {@code hasCustomName} answer as for a live unnamed pig.
     */
    public static EntityPig pig(UUID uuid, double x, double y, double z) {
        return pig(uuid, "", x, y, z);
    }

    /** The same, with a custom name; an empty name is none. */
    public static EntityPig pig(UUID uuid, String name, double x, double y, double z) {
        EntityPig pig = entity(EntityPig.class, uuid, name, x, y, z);
        pig.getDataManager().register(healthKey(), 10.0F);
        return pig;
    }

    /** A dropped item entity holding {@code stack}. */
    public static EntityItem item(UUID uuid, ItemStack stack, double x, double y, double z) {
        EntityItem item = entity(EntityItem.class, uuid, "", x, y, z);
        item.getDataManager().register(itemKey(), stack);
        return item;
    }

    /** An experience orb worth {@code xp}. */
    public static EntityXPOrb orb(UUID uuid, int xp, double x, double y, double z) {
        EntityXPOrb orb = entity(EntityXPOrb.class, uuid, "", x, y, z);
        orb.xpValue = xp;
        return orb;
    }

    /** An arrow shot by {@code shooter}. */
    public static EntityTippedArrow arrow(UUID uuid, Entity shooter, double x, double y, double z) {
        EntityTippedArrow arrow = entity(EntityTippedArrow.class, uuid, "", x, y, z);
        arrow.shootingEntity = shooter;
        return arrow;
    }

    /**
     * An entity of {@code type} with this UUID, no tags, this custom name (empty for none) and
     * position; the registries are filled first.
     */
    public static <T extends Entity> T entity(Class<T> type, UUID uuid, String name, double x, double y, double z) {
        bootstrap();
        T entity = allocate(type);
        set(Entity.class, "entityUniqueID", entity, uuid);
        set(Entity.class, "tags", entity, new HashSet<String>());
        EntityDataManager data = new EntityDataManager(entity);
        data.register(customNameKey(), name);
        set(Entity.class, "dataManager", entity, data);
        entity.posX = x;
        entity.posY = y;
        entity.posZ = z;
        return entity;
    }

    /** Replaces the configuration in effect; {@code ToolkitConfig.DEFAULTS} puts it back. */
    public static void useConfig(ToolkitConfig config) {
        set(ToolkitConfigLoader.class, "current", null, config);
    }

    /**
     * A server world of this dimension holding these entities, at world tick {@code worldTick},
     * with no chunk loaded.
     */
    public static WorldServer world(int dimension, long worldTick, Entity... entities) {
        WorldServer world = allocate(WorldServer.class);
        WorldProviderSurface provider = allocate(WorldProviderSurface.class);
        provider.setDimension(dimension);
        set(World.class, "provider", world, provider);
        WorldInfo info = allocate(WorldInfo.class);
        set(WorldInfo.class, "totalTime", info, worldTick);
        set(World.class, "worldInfo", world, info);
        List<Entity> loaded = new ArrayList<Entity>();
        Map<UUID, Entity> byUuid = new HashMap<UUID, Entity>();
        for (Entity entity : entities) {
            loaded.add(entity);
            byUuid.put(entity.getUniqueID(), entity);
            entity.world = world;
            entity.dimension = dimension;
        }
        set(World.class, "loadedEntityList", world, loaded);
        set(WorldServer.class, "entitiesByUuid", world, byUuid);
        ChunkProviderServer chunks = allocate(ChunkProviderServer.class);
        set(ChunkProviderServer.class, "loadedChunks", chunks, new Long2ObjectOpenHashMap<Chunk>());
        set(World.class, "chunkProvider", world, chunks);
        return world;
    }

    /**
     * Marks the chunk holding this block position as loaded in {@code world}: the server's own
     * loaded-chunk map gets an entry, which is what {@code ChunkProviderServer.chunkExists}, and
     * so {@code World.isBlockLoaded}, read. The chunk is allocated empty; nothing reads inside it.
     */
    public static void loadChunkAt(WorldServer world, int blockX, int blockZ) {
        world.getChunkProvider().loadedChunks.put(ChunkPos.asLong(blockX >> 4, blockZ >> 4), allocate(Chunk.class));
    }

    /** Lists {@code world} as its dimension's loaded world, as {@code DimensionManager.getWorld} answers. */
    public static void registerDimension(WorldServer world) {
        dimensionWorlds().put(world.provider.getDimension(), world);
    }

    /** Takes a dimension's world out of {@code DimensionManager} again. */
    public static void unregisterDimension(int dimension) {
        dimensionWorlds().remove(dimension);
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, WorldServer> dimensionWorlds() {
        return (Map<Integer, WorldServer>) get(DimensionManager.class, "worlds", null);
    }

    @SuppressWarnings("unchecked")
    private static DataParameter<String> customNameKey() {
        return (DataParameter<String>) get(Entity.class, "CUSTOM_NAME", null);
    }

    @SuppressWarnings("unchecked")
    private static DataParameter<ItemStack> itemKey() {
        return (DataParameter<ItemStack>) get(EntityItem.class, "ITEM", null);
    }

    @SuppressWarnings("unchecked")
    private static DataParameter<Float> healthKey() {
        return (DataParameter<Float>) get(EntityLivingBase.class, "HEALTH", null);
    }

    /** An instance of {@code type} with every field at its default and no constructor run. */
    @SuppressWarnings("unchecked")
    public static <T> T allocate(Class<T> type) {
        try {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field field = unsafeType.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object unsafe = field.get(null);
            Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
            return (T) allocate.invoke(unsafe, type);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sets a field declared by {@code owner}, final or not. */
    public static void set(Class<?> owner, String name, Object target, Object value) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object get(Class<?> owner, String name, Object target) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
