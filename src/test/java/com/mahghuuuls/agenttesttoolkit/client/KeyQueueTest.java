package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.client.PressStages.Act;
import com.mahghuuuls.agenttesttoolkit.client.PressStages.Stage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.input.Keyboard;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plain parts of the keyboard queue: the event layout LWJGL 2's {@code Keyboard.next()}
 * reads, the keys each library can carry, the choice of a backend in a game that has none, and
 * the life of a queued key's down and up events.
 */
class KeyQueueTest {

    /** One event read back in the order and widths the library's own reader uses. */
    private static Object[] readAsTheLibraryDoes(ByteBuffer buffer) {
        int key = buffer.getInt() & 0xFF;
        boolean state = buffer.get() != 0;
        int character = buffer.getInt();
        long nanos = buffer.getLong();
        boolean repeat = buffer.get() == 1;
        return new Object[] {key, state, character, nanos, repeat};
    }

    @Test
    @DisplayName("the event size is the running library's own")
    void eventSize() {
        assertEquals(Keyboard.EVENT_SIZE, KeyQueue.Lwjgl2.EVENT_SIZE);
    }

    @Test
    @DisplayName("a key event is written after the unread ones, in the 18 bytes the library reads: key, state, character, time, repeat")
    void lwjgl2EventLayout() {
        int size = KeyQueue.Lwjgl2.EVENT_SIZE;
        ByteBuffer buffer = ByteBuffer.allocate(size * 3);
        buffer.limit(size);
        buffer.put(0, (byte) 9);
        KeyQueue.Lwjgl2.append(buffer, Keyboard.KEY_H, true, 0, 77L);
        KeyQueue.Lwjgl2.append(buffer, Keyboard.KEY_H, false, 0, 78L);
        assertEquals(0, buffer.position(), "the unread event stays first");
        assertEquals(3 * size, buffer.limit());
        buffer.position(size);
        assertEquals(Arrays.asList((Object) Keyboard.KEY_H, true, 0, 77L, false),
                Arrays.asList(readAsTheLibraryDoes(buffer)), "down, no character, not a repeat");
        assertEquals(Arrays.asList((Object) Keyboard.KEY_H, false, 0, 78L, false),
                Arrays.asList(readAsTheLibraryDoes(buffer)), "then up");
        assertFalse(buffer.hasRemaining());
    }

    @Test
    @DisplayName("each field sits at its byte offset: key 0, state 4, character 5, time 9, repeat 17")
    void lwjgl2Offsets() {
        ByteBuffer buffer = ByteBuffer.allocate(KeyQueue.Lwjgl2.EVENT_SIZE);
        buffer.limit(0);
        KeyQueue.Lwjgl2.append(buffer, 200, true, 'h', 0x0102030405060708L);
        assertEquals(200, buffer.getInt(0));
        assertEquals(1, buffer.get(4));
        assertEquals('h', buffer.getInt(5));
        assertEquals(0x0102030405060708L, buffer.getLong(9));
        assertEquals(0, buffer.get(17), "never a repeat, which the game would skip");
    }

    @Test
    @DisplayName("a full buffer's read events are dropped to make room; one with no room left refuses")
    void lwjgl2Compacts() {
        int size = KeyQueue.Lwjgl2.EVENT_SIZE;
        ByteBuffer buffer = ByteBuffer.allocate(size * 2);
        buffer.limit(size * 2);
        buffer.position(size);
        buffer.put(size, (byte) 5);
        KeyQueue.Lwjgl2.append(buffer, Keyboard.KEY_SPACE, true, 0, 1L);
        assertEquals(0, buffer.position());
        assertEquals(2 * size, buffer.limit());
        assertEquals(5, buffer.get(0), "the unread event moved to the front");
        assertEquals(Keyboard.KEY_SPACE, buffer.getInt(size), "then the new one");
        assertThrows(IllegalStateException.class,
                () -> KeyQueue.Lwjgl2.append(buffer, Keyboard.KEY_SPACE, false, 0, 2L));
    }

    /** A stand-in for the library's static read buffer, so the backend's own write is exercised. */
    static ByteBuffer heldBuffer;

    @Test
    @DisplayName("LWJGL 2: a typed key goes down with its character and up without one; a character no key gives goes down on key 0")
    void lwjgl2Typed() throws Exception {
        int size = KeyQueue.Lwjgl2.EVENT_SIZE;
        heldBuffer = ByteBuffer.allocate(size * 4);
        heldBuffer.limit(0);
        KeyQueue queue = new KeyQueue.Lwjgl2(KeyQueueTest.class.getDeclaredField("heldBuffer"));
        queue.addTyped(Keyboard.KEY_S, 'S', true);
        queue.addTyped(Keyboard.KEY_S, (char) 0, false);
        queue.addTyped(0, 'x', true);
        assertEquals(3 * size, heldBuffer.limit());
        Object[] down = readAsTheLibraryDoes(heldBuffer);
        assertEquals(Arrays.asList((Object) Keyboard.KEY_S, true, (int) 'S', false),
                Arrays.asList(down[0], down[1], down[2], down[4]));
        Object[] up = readAsTheLibraryDoes(heldBuffer);
        assertEquals(Arrays.asList((Object) Keyboard.KEY_S, false, 0), Arrays.asList(up[0], up[1], up[2]));
        Object[] alone = readAsTheLibraryDoes(heldBuffer);
        assertEquals(Arrays.asList((Object) 0, true, (int) 'x'), Arrays.asList(alone[0], alone[1], alone[2]));
    }

    /** A stand-in for Cleanroom's input queues: each key event as its arguments. */
    public static final class FakeQueues {
        final List<String> events = new ArrayList<String>();

        void key(int scancode, int symbol, boolean down, boolean repeat, char character, long nanos) {
            events.add(scancode + "," + symbol + "," + down + "," + repeat + "," + (int) character);
        }
    }

    /** A stand-in for the queues of Cleanroom 0.7.16 and later, whose key method also takes the SDL modifiers. */
    public static final class NewerQueues {
        final List<String> events = new ArrayList<String>();

        void key(int scancode, int symbol, boolean down, boolean repeat, char character, long nanos, short mods) {
            events.add(scancode + "," + symbol + "," + down + "," + repeat + "," + (int) character + ",mods=" + mods);
        }
    }

    @Test
    @DisplayName("Cleanroom 0.7.16 and later: the key method with the modifier argument is found and called with the modifiers held; 0.7.14's form is still found")
    void cleanroomNewerKeyMethod() throws Exception {
        java.lang.reflect.Method newer = KeyQueue.Cleanroom.keyMethod(NewerQueues.class);
        assertEquals(7, newer.getParameterTypes().length);
        java.lang.reflect.Method older = KeyQueue.Cleanroom.keyMethod(FakeQueues.class);
        assertEquals(6, older.getParameterTypes().length);
        NewerQueues queues = new NewerQueues();
        java.util.Set<Integer> held = new java.util.HashSet<Integer>();
        newer.setAccessible(true);
        KeyQueue queue = new KeyQueue.Cleanroom(queues, newer, KeyQueueTest.class.getMethod("toSdl", int.class),
                held::contains);
        queue.add(Keyboard.KEY_E, true);
        queue.addTyped(Keyboard.KEY_E, 'e', false);
        assertEquals(Arrays.asList("1018,0,true,false,0,mods=0", "1018,0,false,false,101,mods=0"), queues.events);

        queues.events.clear();
        held.add(Keyboard.KEY_LSHIFT);
        queue.add(Keyboard.KEY_E, true);
        held.clear();
        held.addAll(Arrays.asList(Keyboard.KEY_LCONTROL, Keyboard.KEY_LMETA));
        queue.add(Keyboard.KEY_E, false);
        held.clear();
        held.add(Keyboard.KEY_LMETA);
        queue.add(Keyboard.KEY_E, true);
        assertEquals(Arrays.asList("1018,0,true,false,0,mods=1", "1018,0,false,false,0,mods=64",
                "1018,0,true,false,0,mods=1024"), queues.events,
                "Shift; Ctrl without the Command key the toolkit holds beside it; Command alone");
    }

    @Test
    @DisplayName("Cleanroom: a modifier key queued by the toolkit counts in its own key-down and until its key-up")
    void cleanroomQueuedModifier() throws Exception {
        NewerQueues queues = new NewerQueues();
        KeyQueue queue = new KeyQueue.Cleanroom(queues, KeyQueue.Cleanroom.keyMethod(NewerQueues.class),
                KeyQueueTest.class.getMethod("toSdl", int.class), code -> false);
        queue.add(Keyboard.KEY_LSHIFT, true);
        queue.add(Keyboard.KEY_E, true);
        queue.add(Keyboard.KEY_LSHIFT, false);
        queue.add(Keyboard.KEY_E, false);
        List<String> mods = new ArrayList<String>();
        for (String event : queues.events) {
            mods.add(event.substring(event.indexOf("mods=")));
        }
        assertEquals(Arrays.asList("mods=1", "mods=1", "mods=0", "mods=0"), mods);
    }

    @Test
    @DisplayName("Cleanroom: a queued Shift that a screen ends without its key-up is in no later event")
    void cleanroomModifierEndedByAScreen() throws Exception {
        NewerQueues queues = new NewerQueues();
        KeyQueue queue = new KeyQueue.Cleanroom(queues, KeyQueue.Cleanroom.keyMethod(NewerQueues.class),
                KeyQueueTest.class.getMethod("toSdl", int.class), code -> false);
        queue.add(Keyboard.KEY_LSHIFT, true);
        queue.add(Keyboard.KEY_RCONTROL, true);
        PressStages.Act act = PressStages.atStart(PressStages.Stage.QUEUE_UP_DUE, "screenOpen");
        assertTrue(PressStages.endsWithoutKeyUp(act), "no key-up goes into the queue: " + act);
        queue.forget(Keyboard.KEY_LSHIFT);
        queues.events.clear();
        queue.add(Keyboard.KEY_E, true);
        assertTrue(queues.events.get(0).endsWith("mods=128"), "the right Ctrl alone: " + queues.events);
    }

    /** A stand-in for Cleanroom's scan code table: the game's key code plus 1000. */
    public static int toSdl(int keyCode) {
        return keyCode == Keyboard.KEY_F15 ? 0 : 1000 + keyCode;
    }

    @Test
    @DisplayName("Cleanroom: a typed key-down carries its scan code and character, as typing with text input on becomes; the key-up none; key 0 is scan code 0")
    void cleanroomTyped() throws Exception {
        FakeQueues queues = new FakeQueues();
        java.lang.reflect.Method key = KeyQueue.Cleanroom.keyMethod(FakeQueues.class);
        KeyQueue queue = new KeyQueue.Cleanroom(queues, key, KeyQueueTest.class.getMethod("toSdl", int.class),
                code -> false);
        queue.addTyped(Keyboard.KEY_E, 'e', true);
        queue.addTyped(Keyboard.KEY_E, (char) 0, false);
        queue.addTyped(0, '\u00e9', true);
        queue.add(Keyboard.KEY_BACK, true);
        assertEquals(Arrays.asList("1018,0,true,false,101", "1018,0,false,false,0", "0,0,true,false,233",
                "1014,0,true,false,0"), queues.events);
        assertTrue(queue.reaches(Keyboard.KEY_E));
        assertFalse(queue.reaches(Keyboard.KEY_F15), "a key without a scan code");
    }

    @Test
    @DisplayName("LWJGL 2 carries the key codes 1 to 255; a character-only key or a mouse button has none")
    void lwjgl2Reaches() {
        KeyQueue queue = new KeyQueue.Lwjgl2(null);
        assertTrue(queue.reaches(Keyboard.KEY_ESCAPE));
        assertTrue(queue.reaches(255));
        assertFalse(queue.reaches(0), "no key");
        assertFalse(queue.reaches(256 + 'h'), "the game's code for a key known only by its character");
        assertFalse(queue.reaches(-100), "a mouse button");
    }

    @Test
    @DisplayName("in a game with neither library's queue, no backend is chosen and both failures are named")
    void noBackend() {
        RouteState state = new RouteState();
        // The test's LWJGL 2 keyboard is never made (and cannot start without a display), so
        // its read buffer is unusable; Cleanroom is absent.
        assertNull(QueueChoice.find(KeyQueue.Lwjgl2::find, KeyQueue.Cleanroom::find, state));
        assertEquals("routeUnavailable", state.refusal());
        String named = state.takeFailureName();
        assertTrue(named.matches("[A-Za-z]+(: [^;]+)?; ClassNotFoundException: com\\.cleanroommc\\.client\\.sdl\\.Window"), named);
    }

    @Test
    @DisplayName("a queued key: its down goes in at a tick start, its up at the next, and the binding is let go a tick later unless the real key is down")
    void queuedKeyLife() {
        Stage[] stage = {Stage.QUEUE_DUE};
        List<Act> acts = new ArrayList<Act>();
        acts.add(start(stage, null));
        acts.add(end(stage));
        acts.add(start(stage, null));
        acts.add(start(stage, null));
        assertEquals(Arrays.asList(Act.ADD_PRESS, Act.LET_GO, Act.ADD_RELEASE, Act.UNPRESS_IF_UP), acts);
        assertEquals(Stage.OVER, stage[0]);
    }

    @Test
    @DisplayName("a key-down due while blocked is cancelled for each reason; a hold's key-up due then lets the binding go directly")
    void blockedKey() {
        for (String blocked : new String[] {
                PressStages.blocked(false, false, false),
                PressStages.blocked(true, true, false),
                PressStages.blocked(true, false, true)}) {
            Stage[] down = {Stage.QUEUE_DUE};
            assertEquals(Act.CANCEL, start(down, blocked), blocked);
            assertEquals(Stage.OVER, down[0]);
            // An ended hold's key-up starts here and never writes a record of its own.
            Stage[] up = {Stage.QUEUE_UP_DUE};
            assertEquals(Act.UNPRESS, start(up, blocked), blocked);
            assertEquals(Stage.OVER, up[0]);
        }
        assertEquals(Arrays.asList("noWorld", "screenOpen", "noFocus"), Arrays.asList(
                PressStages.blocked(false, false, false), PressStages.blocked(true, true, false),
                PressStages.blocked(true, false, true)));
    }

    private static Act start(Stage[] stage, String blocked) {
        Act act = PressStages.atStart(stage[0], blocked);
        stage[0] = PressStages.after(stage[0], act, true);
        return act;
    }

    private static Act end(Stage[] stage) {
        Act act = PressStages.atEnd(stage[0]);
        stage[0] = PressStages.after(stage[0], act, true);
        return act;
    }
}
