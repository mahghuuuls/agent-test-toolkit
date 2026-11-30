package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.TestPlayers;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleCommand;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.CommandOutcome;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code wait=server}: the comparison of the server's rotation or held slot with what the client
 * reported ({@link ServerSeenDecision}), and the wait that makes it after the client's answer
 * ({@link ServerSeenWait}), driven with a kept step, a plain report and a player whose rotation and
 * slot the test sets.
 */
class ServerSeenTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final String TOKEN = "00112233445566778899aabbccddeeff";

    private EntityPlayerMP player;
    private Function<UUID, EntityPlayerMP> players;
    private boolean online;

    @BeforeEach
    void setUp() {
        ClientReports.resetForTesting();
        player = TestPlayers.player("Alex", PLAYER);
        online = true;
        players = new Function<UUID, EntityPlayerMP>() {
            @Override
            public EntityPlayerMP apply(UUID id) {
                return online && PLAYER.equals(id) ? player : null;
            }
        };
    }

    @AfterEach
    void tearDown() {
        ClientReports.resetForTesting();
    }

    private static BundleExecution run() {
        return new BundleExecution(new BundleDefinition("server_seen", null, true,
                Collections.singletonList(new BundleCommand("say hi", 0))),
                command -> CommandOutcome.success(), () -> RecordContext.Snapshot.NONE);
    }

    private static Map<String, String> fields(String... pairs) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            out.put(pairs[i], pairs[i + 1]);
        }
        return out;
    }

    private void lookDone(String endYaw, String endPitch) {
        ClientReports.sent(run(), PLAYER, "Alex", false, TOKEN, "look", 10L, null, null);
        ClientReports.reported(PLAYER, TOKEN, "done", null, fields("startYaw", "0.00", "startPitch", "0.00",
                "endYaw", endYaw, "endPitch", endPitch, "turnTicks", "0"));
    }

    private void slot(int slot) {
        try {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field field = unsafeType.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
            InventoryPlayer inventory = (InventoryPlayer) allocate.invoke(field.get(null), InventoryPlayer.class);
            inventory.currentItem = slot;
            player.inventory = inventory;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("a yaw is compared modulo 360 and both angles within half a degree")
    void decision() {
        assertTrue(ServerSeenDecision.rotationSeen(90.0, 0.0, 90.0, 0.0));
        assertTrue(ServerSeenDecision.rotationSeen(90.0, 0.0, 450.0, 0.0), "the same direction, another number");
        assertTrue(ServerSeenDecision.rotationSeen(-90.0, 0.0, 270.0, 0.0));
        assertTrue(ServerSeenDecision.rotationSeen(0.0, 0.0, 359.6, 0.0), "across the wrap, 0.4 apart");
        assertTrue(ServerSeenDecision.rotationSeen(180.0, -90.0, -179.5, -89.5), "exactly half a degree");
        assertFalse(ServerSeenDecision.rotationSeen(0.0, 0.0, 359.4, 0.0), "0.6 apart across the wrap");
        assertFalse(ServerSeenDecision.rotationSeen(0.0, -90.0, 0.0, 0.0), "the server kept its pitch after a pending teleport");
        assertFalse(ServerSeenDecision.rotationSeen(0.0, 10.0, 0.0, 10.6));
        assertEquals(0.0, ServerSeenDecision.yawDifference(720.0, 0.0), 1e-9);
        assertEquals(-1.0, ServerSeenDecision.yawDifference(359.0, 0.0), 1e-9);
        assertEquals(1.0, ServerSeenDecision.yawDifference(-359.0, 0.0), 1e-9);
        assertTrue(ServerSeenDecision.slotSeen(3, 3));
        assertFalse(ServerSeenDecision.slotSeen(3, 0));
        assertNull(ServerSeenDecision.angle(null));
        assertNull(ServerSeenDecision.angle("north"));
        assertEquals("clientYaw=0.00 clientPitch=-90.00 serverYaw=0.00 serverPitch=0.00",
                ServerSeenDecision.rotationDetail(0.0, -90.0, 0.0, 0.0));
        assertEquals("slot=3 serverSlot=0", ServerSeenDecision.slotDetail(3, 0));
    }

    @Test
    @DisplayName("a server that keeps another rotation fails the step serverMismatch at its time limit, with both values")
    void rotationNotSeen() {
        lookDone("0.00", "-90.00");
        ServerSeenWait wait = ServerSeenWait.forRotation(PLAYER, TOKEN, players);
        wait.parked(5);
        player.rotationYaw = 0.0F;
        player.rotationPitch = 0.0F;
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus(), "the server may still catch up");
        WaitCondition.Poll last = wait.poll(5);
        assertEquals(WaitCondition.Status.FAILED, last.getStatus());
        assertEquals(ServerSeenDecision.KEY_SERVER_MISMATCH, last.getKey());
        assertEquals("clientYaw=0.00 clientPitch=-90.00 serverYaw=0.00 serverPitch=0.00", last.getDetail());
        LogRecord record = LogRecord.of(EventType.AWAIT);
        wait.describe(record);
        assertEquals("server", record.getFields().get("mode"));
        assertEquals("-90.00", record.getFields().get("clientPitch"));
        assertEquals("0.00", record.getFields().get("serverPitch"));
        assertEquals("false", record.getFields().get("serverSeen"));
        assertEquals("Alex", record.getFields().get("player"));
    }

    @Test
    @DisplayName("the step passes once the server's rotation reaches the client's, the yaw wrapped")
    void rotationSeen() {
        lookDone("90.00", "-90.00");
        ServerSeenWait wait = ServerSeenWait.forRotation(PLAYER, TOKEN, players);
        wait.parked(200);
        player.rotationYaw = 0.0F;
        player.rotationPitch = 0.0F;
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        player.rotationYaw = 450.0F;
        player.rotationPitch = -90.0F;
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(2).getStatus());
    }

    @Test
    @DisplayName("before the client's answer it waits; a refusal fails as wait=done fails")
    void answerFirst() {
        ClientReports.sent(run(), PLAYER, "Alex", false, TOKEN, "look", 10L, null, null);
        ServerSeenWait wait = ServerSeenWait.forRotation(PLAYER, TOKEN, players);
        wait.parked(3);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(3).getStatus(), "no answer is a timeout, not a mismatch");
        ClientReports.reported(PLAYER, TOKEN, "refused", "screenOpen", fields());
        WaitCondition.Poll refused = wait.poll(3);
        assertEquals(ClientWaitDecision.KEY_ACTION_FAILED, refused.getKey());
    }

    @Test
    @DisplayName("a selection passes when the server holds the slot, and fails with serverSlot beside the slot otherwise")
    void slotCompared() {
        ClientReports.sent(run(), PLAYER, "Alex", false, TOKEN, "select", 10L, null, null);
        ClientReports.reported(PLAYER, TOKEN, "done", null, fields("slot", "3"));
        ServerSeenWait wait = ServerSeenWait.forSlot(PLAYER, TOKEN, 3, players);
        wait.parked(4);
        slot(0);
        assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus());
        WaitCondition.Poll failed = wait.poll(4);
        assertEquals(ServerSeenDecision.KEY_SERVER_MISMATCH, failed.getKey());
        assertEquals("slot=3 serverSlot=0", failed.getDetail());
        slot(3);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(4).getStatus());
    }

    @Test
    @DisplayName("the player gone after the answer cancels the wait")
    void playerGone() {
        lookDone("0.00", "0.00");
        ServerSeenWait wait = ServerSeenWait.forRotation(PLAYER, TOKEN, players);
        wait.parked(10);
        online = false;
        WaitCondition.Poll gone = wait.poll(1);
        assertEquals(WaitCondition.Status.CANCELLED, gone.getStatus());
        assertEquals(ClientActionWait.REASON_SENDER_LOST, gone.getReason());
    }
}
