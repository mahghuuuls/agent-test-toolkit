package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;

/**
 * The identity fields of a spawn, a removal and a cancelled join: who the entity is and where,
 * its UUID, a dropped item's stack, an orb's experience. Built from plain values the observers
 * read, so the shapes are tested without a game.
 *
 * <p>The stack fields have the shape an inspection gives a held item ({@code item},
 * {@code itemCount}, {@code itemMeta}, {@code itemHasNbt} only when true), so one parser reads
 * both. Never the stack's NBT itself: a spawn burst would carry every tag of every drop.
 */
public final class SpawnFields {

    /** What {@code item} says for an item entity whose stack is empty. */
    public static final String EMPTY = "empty";

    private SpawnFields() {
    }

    /**
     * The identity block of a removal and of a cancelled join, in one order for both:
     * {@code entity} (left out when null), {@code entityId}, {@code entityUuid}, {@code name}
     * (only for a custom name), {@code dimension} and the position. A spawn keeps its own older
     * order, which parsers already read.
     *
     * @param entity the registry id, or null for an entity with none
     * @param name   the custom name, or null when there is none
     */
    public static void addSubject(LogRecord record, String entity, int entityId, String uuid, String name,
                                  int dimension, double x, double y, double z) {
        record.add("entity", entity);
        record.add("entityId", entityId);
        addUuid(record, uuid);
        record.add("name", name);
        record.add("dimension", dimension);
        record.addEntityPos("pos", x, y, z);
    }

    public static void addUuid(LogRecord record, String uuid) {
        record.add("entityUuid", uuid);
    }

    /**
     * A dropped item's stack.
     *
     * @param itemId the item's registry id, or null for an empty stack, which writes
     *               {@code item=empty} and nothing else
     */
    public static void addItem(LogRecord record, String itemId, int count, int meta, boolean hasNbt) {
        if (itemId == null) {
            record.add("item", EMPTY);
            return;
        }
        record.add("item", itemId);
        record.add("itemCount", count);
        record.add("itemMeta", meta);
        if (hasNbt) {
            record.add("itemHasNbt", true);
        }
    }

    /** An experience orb's value. */
    public static void addXp(LogRecord record, int xp) {
        record.add("xp", xp);
    }
}
