package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.logging.LoggingCategory;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.logging.filter.RadiusFilter;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.projectile.EntityTippedArrow;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The removal listener called as the world calls it: a dimension trip is recorded, and filtered,
 * where the pig left from, although the game moves the old entity to its arrival coordinates
 * before removing it; an arrow names its shooter as owner.
 */
class RemovalListenerTest {

    private static final UUID PIG = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID ARROW = UUID.fromString("55555555-5555-5555-5555-555555555555");

    private final RemovalListener listener = new RemovalListener();

    @BeforeEach
    void setUp() {
        ToolkitState.resetForTesting();
        ToolkitState.enable(LoggingCategory.ENTITY_REMOVE);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
    }

    private static String only(List<String> records) {
        assertEquals(1, records.size(), records.toString());
        String record = records.get(0);
        assertTrue(record.contains("[ENTITY_REMOVE]"), record);
        return record;
    }

    /**
     * A pig leaves dimension 0 from (10.5, 64, -3.5) for -1, and the game moves the old entity to
     * the arrival place (1.3, 70, -0.4), about 11 blocks away, before removing it.
     */
    private void travel() {
        EntityPig pig = GameObjects.pig(PIG, 10.5, 64.0, -3.5);
        GameObjects.world(0, 500L, pig);
        listener.onTravel(new EntityTravelToDimensionEvent(pig, -1));
        // What changeDimension does next: the target dimension, the arrival place, then dead.
        pig.dimension = -1;
        pig.posX = 1.3;
        pig.posY = 70.0;
        pig.posZ = -0.4;
        pig.isDead = true;
        listener.onEntityRemoved(pig);
    }

    @Test
    @DisplayName("a dimension trip: the record names the dimension and place the pig left from, not its arrival")
    void tripRecordsDeparture() {
        travel();
        String record = only(ToolkitLog.capturedForTesting());
        assertTrue(record.contains("entity=minecraft:pig entityId=0 entityUuid=" + PIG
                + " dimension=0 posX=10.50 posY=64.00 posZ=-3.50 ticksExisted=0 reason=dimension"), record);
    }

    @Test
    @DisplayName("a filter around the departure admits the trip, although the arrival place is outside it")
    void filterAtDepartureAdmits() {
        ToolkitState.setFilter(LoggingCategory.ENTITY_REMOVE, new RadiusFilter(0, 10.5, 64.0, -3.5, 5.0));
        travel();
        assertTrue(only(ToolkitLog.capturedForTesting()).contains("reason=dimension"));
    }

    @Test
    @DisplayName("a filter around the arrival place, in the dimension left, does not admit the trip")
    void filterAtArrivalRefuses() {
        ToolkitState.setFilter(LoggingCategory.ENTITY_REMOVE, new RadiusFilter(0, 1.3, 70.0, -0.4, 5.0));
        travel();
        assertTrue(ToolkitLog.capturedForTesting().isEmpty());
    }

    @Test
    @DisplayName("an arrow removed with its shooter known names the shooter as owner")
    void arrowOwner() {
        EntityPig shooter = GameObjects.pig(PIG, 0.0, 64.0, 0.0);
        EntityTippedArrow arrow = GameObjects.arrow(ARROW, shooter, 3.0, 65.0, 4.0);
        GameObjects.world(0, 500L, shooter, arrow);
        arrow.isDead = true;
        listener.onEntityRemoved(arrow);
        String record = only(ToolkitLog.capturedForTesting());
        assertTrue(record.contains("entity=minecraft:arrow entityId=0 entityUuid=" + ARROW
                + " dimension=0 posX=3.00 posY=65.00 posZ=4.00 ticksExisted=0 reason=removed"
                + " owner=minecraft:pig ownerUuid=" + PIG), record);
    }

    @Test
    @DisplayName("an arrow whose shooter the game no longer knows has no owner field")
    void arrowWithoutOwner() {
        EntityTippedArrow arrow = GameObjects.arrow(ARROW, null, 3.0, 65.0, 4.0);
        GameObjects.world(0, 500L, arrow);
        arrow.isDead = true;
        listener.onEntityRemoved(arrow);
        String record = only(ToolkitLog.capturedForTesting());
        assertTrue(record.contains("reason=removed"), record);
        assertFalse(record.contains("owner"), record);
    }

    @Test
    @DisplayName("a removal without a trip is recorded where the entity is")
    void removalWithoutTrip() {
        EntityPig pig = GameObjects.pig(PIG, 2.0, 65.0, 3.0);
        GameObjects.world(0, 500L, pig);
        pig.isDead = true;
        listener.onEntityRemoved(pig);
        String record = only(ToolkitLog.capturedForTesting());
        assertTrue(record.contains("dimension=0 posX=2.00 posY=65.00 posZ=3.00 ticksExisted=0 reason=removedAlive"),
                record);
    }

    @Test
    @DisplayName("an unload is dropped while removeIncludeUnloads is off")
    void unloadDropped() {
        EntityPig pig = GameObjects.pig(PIG, 2.0, 65.0, 3.0);
        GameObjects.world(0, 500L, pig);
        listener.onEntityRemoved(pig);
        assertTrue(ToolkitLog.capturedForTesting().isEmpty());
    }
}
