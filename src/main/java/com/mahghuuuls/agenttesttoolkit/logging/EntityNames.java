package com.mahghuuuls.agenttesttoolkit.logging;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * The one form every record and reply uses to name an entity: its type and UUID, or {@code none}.
 *
 * <p>An operator's death, a hit, a removal, an inspection's last damage and a ride all name an
 * entity this way, so a parser written for one reads the others. It lives in the logging package
 * because both the inspections and the observers write it.
 */
public final class EntityNames {

    /** What a field naming an entity says when there is none. */
    public static final String NONE = "none";

    private EntityNames() {
    }

    /** {@code entity} as its type in {@code field} and its UUID in {@code <field>Uuid}; {@code none} and no UUID when null. */
    public static void add(LogRecord record, String field, Entity entity) {
        add(record, field, entity == null ? null : typeOf(entity),
                entity == null ? null : entity.getUniqueID().toString());
    }

    /**
     * The same form from values read earlier, for a record written after the entity may have
     * left the world.
     *
     * @param type the entity's type, or null when there was no entity
     */
    public static void add(LogRecord record, String field, String type, String uuid) {
        if (type == null) {
            record.add(field, NONE);
            return;
        }
        record.add(field, type);
        record.add(field + "Uuid", uuid);
    }

    /**
     * An entity's registry id, or null for one with none (a player, an unregistered entity), so
     * a record leaves its {@code entity} field out rather than writing "null".
     */
    public static String registryName(Entity entity) {
        ResourceLocation id = EntityList.getKey(entity);
        return id == null ? null : id.toString();
    }

    /**
     * An entity's registry id; a player has none, so {@code minecraft:player}; an unregistered
     * entity, its class's simple name.
     */
    public static String typeOf(Entity entity) {
        if (entity instanceof EntityPlayer) {
            return "minecraft:player";
        }
        ResourceLocation id = EntityList.getKey(entity);
        return id == null ? entity.getClass().getSimpleName() : id.toString();
    }
}
