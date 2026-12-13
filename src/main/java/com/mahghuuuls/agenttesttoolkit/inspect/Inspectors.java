package com.mahghuuuls.agenttesttoolkit.inspect;

import com.mahghuuuls.agenttesttoolkit.logging.EntityNames;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.DamageSource;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;

/**
 * Builds inspection records from current generic game state.
 *
 * <p>Answers "what is true now", as opposed to event logging which answers "what happened".
 *
 * <p>Reports only what Minecraft and Forge expose. A modded block's tile entity class is
 * reported; its contents are not interpreted, because interpreting them would require knowing
 * how that mod works, which is the boundary this project does not cross. Per concept identity
 * decision 2, that information belongs in the mod under test, not here.
 *
 * <p>Fields that do not apply to a given target are omitted rather than reported as zero or
 * empty. An inspection must not fail merely because a target has no health.
 */
public final class Inspectors {

    /**
     * {@code EntityLivingBase.lastDamage}: the highest damage of the current invulnerability
     * window. Protected with no getter.
     */
    private static final GameField LAST_DAMAGE = new GameField(EntityLivingBase.class, "field_110153_bc",
            "An entity's lastDamage cannot be read; entity inspections leave it out");

    /**
     * {@code EntityPlayerMP.respawnInvulnerabilityTicks}: the game's protection after a login or a
     * respawn. While it is above zero the player refuses every damage source but {@code outOfWorld},
     * and also lets {@code fall} through on a dedicated server with PvP on. Private with no getter.
     */
    private static final GameField SPAWN_PROTECTION = new GameField(EntityPlayerMP.class, "field_147101_bU",
            "A player's spawn protection cannot be read; player inspections and hurt records leave"
                    + " spawnProtectionTicks out");

    private Inspectors() {
    }

    public static LogRecord player(EntityPlayer player) {
        LogRecord record = LogRecord.of(EventType.PLAYER_INSPECT)
                .add("name", player.getName())
                .add("uuid", player.getUniqueID().toString())
                .add("dimension", player.world.provider.getDimension());

        addPosition(record, player);
        addLivingState(record, player);

        record.add("hunger", player.getFoodStats().getFoodLevel());
        record.addDecimal("saturation", player.getFoodStats().getSaturationLevel());
        // "Experience" is ambiguous, and level alone answers the narrower question, so the
        // cumulative total is reported alongside it.
        record.add("experienceLevel", player.experienceLevel);
        record.add("experienceTotal", player.experienceTotal);
        // What the server has open for this player: the own inventory, or another container.
        record.add("openContainer", player.openContainer == null || player.openContainer == player.inventoryContainer
                ? "inventory" : player.openContainer.getClass().getName());

        if (player instanceof EntityPlayerMP) {
            record.add("gameMode", ((EntityPlayerMP) player).interactionManager.getGameType().getName());
        }

        addStack(record, "mainHand", player.getHeldItemMainhand());
        addStack(record, "offHand", player.getHeldItemOffhand());
        addPotionEffects(record, player);
        Riding.addTo(record, player);
        if (player instanceof EntityPlayerMP) {
            Integer protection = spawnProtectionTicks((EntityPlayerMP) player);
            if (protection != null) {
                record.add("spawnProtectionTicks", protection);
            }
        }
        return record;
    }

    /**
     * The ticks left of the game's protection after a login or respawn, read before anything acts
     * on the player; null when the field cannot be read, and the first failure of a launch writes
     * one {@code ERROR}.
     */
    public static Integer spawnProtectionTicks(EntityPlayerMP player) {
        Integer counter = SPAWN_PROTECTION.readInt(player);
        return counter == null ? null : ticksLeft(counter);
    }

    /**
     * The protection's ticks left from the game's counter. The game counts it down every tick past
     * zero and keeps going, so a value below zero means the protection is over and is given as 0.
     */
    static int ticksLeft(int counter) {
        return Math.max(0, counter);
    }

    public static LogRecord entity(Entity entity) {
        ResourceLocation id = EntityList.getKey(entity);
        LogRecord record = LogRecord.of(EventType.ENTITY_INSPECT)
                // A player has no entity registry key, so the field is omitted rather than
                // rendered as "null", and the entity is still fully inspectable.
                .add("entity", id == null ? null : id.toString())
                .add("entityId", entity.getEntityId())
                .add("uuid", entity.getUniqueID().toString())
                .add("dimension", entity.world.provider.getDimension());

        if (entity.hasCustomName()) {
            record.add("name", entity.getCustomNameTag());
        }

        addPosition(record, entity);
        record.addEntityPos("motion", entity.motionX, entity.motionY, entity.motionZ);

        // The remaining fire tick count would be the more useful field, but Minecraft 1.12.2
        // keeps it in a protected field with no public accessor; reaching it would need an
        // access transformer, which this project deliberately does without and should not
        // introduce for one optional field. Burning state is reported instead,
        // and only when true, so the field is absent rather than misleading.
        if (entity.isBurning()) {
            record.add("burning", true);
        }

        if (entity instanceof EntityLivingBase) {
            addLivingState(record, (EntityLivingBase) entity);
            addPotionEffects(record, (EntityLivingBase) entity);
            addHurtState(record, (EntityLivingBase) entity);
        }
        Riding.addTo(record, entity);
        return record;
    }

    /**
     * The game's own memory of being hurt: the red flash, the invulnerability window, the amount
     * that window resists, and the last source while the game keeps it (40 ticks, and only for
     * damage that got through).
     */
    private static void addHurtState(LogRecord record, EntityLivingBase living) {
        record.add("hurtTime", living.hurtTime);
        record.add("maxHurtTime", living.maxHurtTime);
        record.add("hurtResistantTime", living.hurtResistantTime);
        // Left out rather than guessed when it cannot be read.
        Float lastDamage = LAST_DAMAGE.readFloat(living);
        if (lastDamage != null) {
            record.addDecimal("lastDamage", lastDamage);
        }
        DamageSource last = living.getLastDamageSource();
        if (last != null) {
            record.add("lastDamageType", last.getDamageType());
            EntityNames.add(record, "lastDamageTrueSource", last.getTrueSource());
        }
    }

    /** Refuses an unloaded position, as {@link LoadedPositions#require} does, before reading. */
    public static LogRecord block(World world, BlockPos pos) throws CommandException {
        LoadedPositions.require(world, pos);
        IBlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        ResourceLocation id = Block.REGISTRY.getNameForObject(block);

        LogRecord record = LogRecord.of(EventType.BLOCK_INSPECT)
                .add("block", id == null ? null : id.toString())
                .add("meta", block.getMetaFromState(state))
                .add("dimension", world.provider.getDimension());
        record.addBlockPos("pos", pos.getX(), pos.getY(), pos.getZ());
        record.add("blockState", state.toString());
        // The stored light values, as the F3 screen shows them: a solid block stores 0, so the
        // light on a face is read from the air beside it. The sky light is before the time of
        // day dims it. Reading them loads nothing; the position was checked above.
        record.add("blockLight", world.getLightFor(EnumSkyBlock.BLOCK, pos));
        record.add("skyLight", world.getLightFor(EnumSkyBlock.SKY, pos));

        TileEntity tile = world.getTileEntity(pos);
        if (tile != null) {
            // The class name only. Interpreting a modded tile entity's contents would require
            // knowing that mod's internals, which is out of scope by design.
            record.add("tileEntityClass", tile.getClass().getName());
        }
        return record;
    }

    /**
     * A chunk's game flags, read through the server's own map of loaded chunks: nothing is
     * loaded, generated or kept loaded. Not loaded is a plain answer, not a failure.
     */
    public static LogRecord chunk(net.minecraft.world.WorldServer world, int blockX, int blockZ) {
        int chunkX = blockX >> 4;
        int chunkZ = blockZ >> 4;
        net.minecraft.world.chunk.Chunk chunk = com.mahghuuuls.agenttesttoolkit.wait.LoadedChunks.get(
                world.getChunkProvider(), chunkX, chunkZ);
        LogRecord record = LogRecord.of(EventType.CHUNK_INSPECT)
                .add("dimension", world.provider.getDimension())
                .add("chunkX", chunkX)
                .add("chunkZ", chunkZ)
                .add("loaded", chunk != null);
        if (chunk != null) {
            // The generator decorates a chunk only once its +X, +Z and +X+Z neighbours are
            // loaded; populated also needs it ticked and lit.
            record.add("terrainPopulated", chunk.isTerrainPopulated());
            record.add("lightPopulated", chunk.isLightPopulated());
            record.add("populated", chunk.isPopulated());
        }
        return record;
    }

    private static void addPosition(LogRecord record, Entity entity) {
        record.addEntityPos("pos", entity.posX, entity.posY, entity.posZ);
    }

    private static void addLivingState(LogRecord record, EntityLivingBase living) {
        record.addDecimal("health", living.getHealth());
        record.addDecimal("maxHealth", living.getMaxHealth());
    }

    /**
     * Renders active effects as {@code id:amplifier:duration}, comma separated.
     *
     * <p>Relies on registry ids containing no whitespace, which keeps the whole value a
     * single unquoted field. Were that to change, {@link LogRecord} would quote and escape
     * the entire value, which stays parseable but shifts where the delimiters sit. Noted so a
     * future change to the separator choice is made deliberately.
     */
    private static void addPotionEffects(LogRecord record, EntityLivingBase living) {
        StringBuilder effects = new StringBuilder();
        for (PotionEffect effect : living.getActivePotionEffects()) {
            ResourceLocation id = Potion.REGISTRY.getNameForObject(effect.getPotion());
            if (effects.length() > 0) {
                effects.append(',');
            }
            effects.append(id == null ? "unknown" : id.toString())
                    .append(':').append(effect.getAmplifier())
                    .append(':').append(effect.getDuration());
        }
        // Omitted entirely when there are none, rather than reported as an empty list.
        record.add("potionEffects", effects.toString());
    }

    private static void addStack(LogRecord record, String prefix, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        ResourceLocation id = Item.REGISTRY.getNameForObject(stack.getItem());
        record.add(prefix, id == null ? null : id.toString())
                .add(prefix + "Count", stack.getCount())
                .add(prefix + "Meta", stack.getMetadata());
        if (stack.hasTagCompound()) {
            record.add(prefix + "HasNbt", true);
        }
    }
}
