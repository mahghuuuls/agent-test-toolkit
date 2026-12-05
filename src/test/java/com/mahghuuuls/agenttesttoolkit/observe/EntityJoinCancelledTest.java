package com.mahghuuuls.agenttesttoolkit.observe;

import com.mahghuuuls.agenttesttoolkit.GameObjects;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfig;
import com.mahghuuuls.agenttesttoolkit.logging.LoggingCategory;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A cancelled join, handed straight to the observer's listener method with the event already
 * cancelled, as another listener would leave it: the record names the entity, its UUID, place
 * and kind, a dropped item's or orb's fields after the position, and says {@code forced=true}
 * only for a new spawn marked to force its way in. No cancelling listener is added anywhere.
 *
 * <p>The event is not posted on Forge's bus: outside the game's loader Forge's events do not
 * say they are cancelable, so a bus would not deliver a cancelled one. What makes the bus deliver
 * it in the game, the method's {@code @SubscribeEvent} settings, is checked by reading them.
 */
class EntityJoinCancelledTest {

    private static final UUID PIG = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @BeforeEach
    void setUp() {
        ToolkitState.resetForTesting();
        ToolkitState.enable(LoggingCategory.ENTITY_JOIN_CANCELLED);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        GameObjects.useConfig(ToolkitConfig.DEFAULTS);
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
    }

    private static List<String> post(Entity entity, boolean cancelled) {
        WorldServer world = GameObjects.world(0, 1234L, entity);
        EntityJoinWorldEvent event = new EntityJoinWorldEvent(entity, world);
        // As a cancelling listener leaves it. Forge's setCanceled works only on event classes
        // its loader has rewritten to say they are cancelable, which a unit test's are not, so
        // the flag it sets is set directly.
        GameObjects.set(Event.class, "isCanceled", event, cancelled);
        assertEquals(cancelled, event.isCanceled());
        return post(event);
    }

    private static List<String> post(EntityJoinWorldEvent event) {
        new EntitySpawnObserver().onEntityJoinCancelled(event);
        return ToolkitLog.capturedForTesting();
    }

    private static String only(List<String> records) {
        assertEquals(1, records.size(), records.toString());
        String record = records.get(0);
        assertTrue(record.contains("[ENTITY_JOIN_CANCELLED]"), record);
        return record;
    }

    @Test
    @DisplayName("a forced new spawn: the pig's type, UUID, dimension, place, kind=newSpawn and forced=true")
    void forcedNewSpawn() {
        EntityPig pig = GameObjects.pig(PIG, 10.5, 64.0, -3.5);
        pig.forceSpawn = true;
        String record = only(post(pig, true));
        assertTrue(record.contains("side=SERVER worldTick=1234"), record);
        assertTrue(record.contains("entity=minecraft:pig entityId=0 entityUuid=" + PIG
                + " dimension=0 posX=10.50 posY=64.00 posZ=-3.50 kind=newSpawn forced=true"), record);
    }

    @Test
    @DisplayName("a new spawn that is not forced has no forced field: the cancel holds")
    void unforcedNewSpawn() {
        String record = only(post(GameObjects.pig(PIG, 0, 70, 0), true));
        assertTrue(record.contains("kind=newSpawn"), record);
        assertFalse(record.contains("forced"), record);
    }

    @Test
    @DisplayName("a chunk load always obeys the cancel: kind=chunkLoad and no forced, even for a forcing entity")
    void chunkLoad() {
        EntityPig pig = GameObjects.pig(PIG, 0, 70, 0);
        pig.addedToChunk = true;
        pig.forceSpawn = true;
        String record = only(post(pig, true));
        assertTrue(record.contains("kind=chunkLoad"), record);
        assertFalse(record.contains("forced"), record);
    }

    @Test
    @DisplayName("a custom name is written after the UUID")
    void named() {
        String record = only(post(GameObjects.pig(PIG, "Bacon", 0, 70, 0), true));
        assertTrue(record.contains("entityUuid=" + PIG + " name=Bacon dimension=0"), record);
    }

    @Test
    @DisplayName("a cancelled item join: the item fields come after the position, then kind")
    void item() {
        GameObjects.useConfig(ToolkitConfig.builder().spawnIncludingItems(true).build());
        String record = only(post(GameObjects.item(PIG, new ItemStack(Items.SADDLE), 1.0, 70.0, 2.0), true));
        assertTrue(record.contains("entity=minecraft:item entityId=0 entityUuid=" + PIG
                + " dimension=0 posX=1.00 posY=70.00 posZ=2.00 item=minecraft:saddle itemCount=1 itemMeta=0"
                + " kind=newSpawn"), record);
    }

    @Test
    @DisplayName("a cancelled experience orb join: xp comes after the position, then kind")
    void orb() {
        GameObjects.useConfig(ToolkitConfig.builder().spawnIncludingItems(true).build());
        String record = only(post(GameObjects.orb(PIG, 7, 1.0, 70.0, 2.0), true));
        assertTrue(record.contains("entity=minecraft:xp_orb entityId=0 entityUuid=" + PIG
                + " dimension=0 posX=1.00 posY=70.00 posZ=2.00 xp=7 kind=newSpawn"), record);
    }

    @Test
    @DisplayName("with dropped items left out, as by default, a cancelled item join writes nothing")
    void itemLeftOut() {
        assertTrue(post(GameObjects.item(PIG, new ItemStack(Items.SADDLE), 1.0, 70.0, 2.0), true).isEmpty());
    }

    @Test
    @DisplayName("the listener asks Forge's bus for cancelled joins, and runs after every other listener")
    void subscription() throws NoSuchMethodException {
        Method method = EntitySpawnObserver.class.getMethod("onEntityJoinCancelled", EntityJoinWorldEvent.class);
        SubscribeEvent subscription = method.getAnnotation(SubscribeEvent.class);
        assertNotNull(subscription, "the method is a listener");
        assertTrue(subscription.receiveCanceled(), "without it the bus never delivers a cancelled join");
        assertEquals(EventPriority.LOWEST, subscription.priority(), "it must see the cancels of every other listener");
    }

    @Test
    @DisplayName("a join nobody cancelled writes nothing here")
    void notCancelled() {
        assertTrue(post(GameObjects.pig(PIG, 0, 70, 0), false).isEmpty());
    }

    @Test
    @DisplayName("with the category off, a cancelled join writes nothing")
    void categoryOff() {
        ToolkitState.disable(LoggingCategory.ENTITY_JOIN_CANCELLED);
        assertTrue(post(GameObjects.pig(PIG, 0, 70, 0), true).isEmpty());
    }
}
