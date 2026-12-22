package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How the toolkit's own input events are told from a person's. */
class ToolkitEventsTest {

    @Test
    @DisplayName("each stamp is later than the one before and is known as the toolkit's; another time is not")
    void stamps() {
        long first = ToolkitEvents.stamp();
        long second = ToolkitEvents.stamp();
        assertTrue(second - first > 0);
        assertTrue(ToolkitEvents.isOwn(first));
        assertTrue(ToolkitEvents.isOwn(second));
        assertFalse(ToolkitEvents.isOwn(second + 1));
        assertFalse(ToolkitEvents.isOwn(0L));
    }

    @Test
    @DisplayName("a direct press reaches the listener while there is one")
    void direct() {
        final List<String> heard = new ArrayList<String>();
        ToolkitEvents.pressed(17, true);
        ToolkitEvents.listen(new ToolkitEvents.Direct() {
            @Override
            public void pressed(int code, boolean down) {
                heard.add(code + " " + down);
            }

            @Override
            public void pressedWithoutKey(String binding, boolean down) {
                heard.add(binding + " " + down + " " + ToolkitEvents.isSending());
            }
        });
        try {
            ToolkitEvents.pressedWithoutKey("key.test", true, false);
            ToolkitEvents.pressed(-100, true);
            ToolkitEvents.pressed(-100, false);
        } finally {
            ToolkitEvents.listen(null);
        }
        ToolkitEvents.pressed(17, false);
        assertEquals("[key.test true false, -100 true, -100 false]", heard.toString());
        assertFalse(ToolkitEvents.isSending(), "over with the event");
    }

    @Test
    @DisplayName("Forge's key event is sent for a binding without a key when asked, and not otherwise")
    void keyEventSent() throws ReflectiveOperationException {
        List<String> heard = new ArrayList<String>();
        KeyEvents.listen(event -> heard.add(event.getClass().getSimpleName() + " " + ToolkitEvents.isSending()), () -> {
            ToolkitEvents.pressedWithoutKey("key.test", true, true);
            ToolkitEvents.pressedWithoutKey("key.test", false, false);
        });
        assertEquals("[KeyInputEvent true]", heard.toString());
    }

    /** Stands in for Cleanroom's window queues, which keep the time they are given. */
    static final class Queues {
        long time;

        void key(int scancode, int symbol, boolean down, boolean repeat, char character, long nanos, short modifiers) {
            time = nanos;
        }

        public static int toSdl(int code) {
            return code;
        }
    }

    @Test
    @DisplayName("a key put into Cleanroom's queue carries a stamp known as the toolkit's")
    void cleanroomKey() throws ReflectiveOperationException {
        Queues queues = new Queues();
        KeyQueue queue = new KeyQueue.Cleanroom(queues, KeyQueue.Cleanroom.keyMethod(Queues.class),
                Queues.class.getMethod("toSdl", int.class), code -> false);
        queue.add(17, true);
        assertTrue(ToolkitEvents.isOwn(queues.time));
        long press = queues.time;
        queue.addTyped(30, 'a', true);
        assertTrue(ToolkitEvents.isOwn(queues.time));
        assertTrue(queues.time - press > 0);
    }

    @Test
    @DisplayName("no input queue writes a time of its own, which a recording could not know as the toolkit's")
    void queuesStamp() throws java.io.IOException {
        for (String name : new String[] {"KeyQueue", "MouseQueue"}) {
            String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "src/main/java/com/mahghuuuls/agenttesttoolkit/client/" + name + ".java")),
                    java.nio.charset.StandardCharsets.UTF_8);
            String code = text.replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", " ");
            assertFalse(code.contains("nanoTime"), name);
            assertTrue(code.contains("ToolkitEvents.stamp()"), name);
        }
    }
}
