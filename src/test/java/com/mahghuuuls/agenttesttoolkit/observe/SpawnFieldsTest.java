package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The identity fields a spawn record carries, as the record renders them: the UUID, a dropped
 * item's stack in the inspection's shape, {@code item=empty} for an empty stack, and an orb's
 * experience.
 */
class SpawnFieldsTest {

    private static final String UUID = "00000000-0000-0000-0000-0000000000b1";

    private static String fields(LogRecord record) {
        return fields(record, "[ENTITY_SPAWN");
    }

    private static String fields(LogRecord record, String tag) {
        String rendered = record.render();
        return rendered.substring(rendered.indexOf(']', rendered.indexOf(tag)) + 1).trim();
    }

    @Test
    @DisplayName("a removal's identity block: type, id, UUID, custom name, dimension and position, in that order")
    void subject() {
        LogRecord record = LogRecord.of(EventType.ENTITY_REMOVE);
        SpawnFields.addSubject(record, "minecraft:pig", 42, UUID, "Bacon", -1, 1.5, 64.0, -2.25);
        assertEquals("entity=minecraft:pig entityId=42 entityUuid=" + UUID
                + " name=Bacon dimension=-1 posX=1.50 posY=64.00 posZ=-2.25", fields(record, "[ENTITY_REMOVE"));
    }

    @Test
    @DisplayName("a cancelled join with no registry id and no custom name leaves both fields out")
    void subjectWithoutNames() {
        LogRecord record = LogRecord.of(EventType.ENTITY_JOIN_CANCELLED);
        SpawnFields.addSubject(record, null, 7, UUID, null, 0, 0.0, 0.0, 0.0);
        assertEquals("entityId=7 entityUuid=" + UUID + " dimension=0 posX=0.00 posY=0.00 posZ=0.00",
                fields(record, "[ENTITY_JOIN_CANCELLED"));
    }

    @Test
    @DisplayName("a saddle dropped by a pig: its UUID, item id, count and meta, and no NBT flag without a tag")
    void item() {
        LogRecord record = LogRecord.of(EventType.ENTITY_SPAWN);
        SpawnFields.addUuid(record, UUID);
        SpawnFields.addItem(record, "minecraft:saddle", 1, 0, false);
        assertEquals("entityUuid=" + UUID + " item=minecraft:saddle itemCount=1 itemMeta=0", fields(record));
    }

    @Test
    @DisplayName("a stack with a tag says itemHasNbt=true, and never the tag itself")
    void itemWithNbt() {
        LogRecord record = LogRecord.of(EventType.ENTITY_SPAWN);
        SpawnFields.addItem(record, "minecraft:diamond_sword", 1, 12, true);
        assertEquals("item=minecraft:diamond_sword itemCount=1 itemMeta=12 itemHasNbt=true", fields(record));
    }

    @Test
    @DisplayName("an empty stack is item=empty rather than no item field")
    void emptyStack() {
        LogRecord record = LogRecord.of(EventType.ENTITY_SPAWN);
        SpawnFields.addItem(record, null, 0, 0, false);
        assertEquals("item=empty", fields(record));
    }

    @Test
    @DisplayName("an experience orb carries xp")
    void orb() {
        LogRecord record = LogRecord.of(EventType.ENTITY_SPAWN);
        SpawnFields.addUuid(record, UUID);
        SpawnFields.addXp(record, 7);
        assertEquals("entityUuid=" + UUID + " xp=7", fields(record));
    }
}
