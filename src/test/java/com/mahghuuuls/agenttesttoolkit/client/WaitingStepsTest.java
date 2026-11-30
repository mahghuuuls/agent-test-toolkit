package com.mahghuuuls.agenttesttoolkit.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The screen steps that wait behind a queued click or typing, and their order once it is done. */
class WaitingStepsTest {

    @Test
    @DisplayName("the steps using the pointer or the queues, opening a screen, or reading it (describing the screen, a container tooltip) wait; others do not")
    void whichWait() {
        for (String step : new String[] {"click", "scroll", "hover", "pointer", "type", "config", "screen", "tooltip"}) {
            assertTrue(WaitingSteps.usesInput(step), step);
        }
        for (String step : new String[] {"use", "key", "look", "select"}) {
            assertFalse(WaitingSteps.usesInput(step), step);
        }
    }

    @Test
    @DisplayName("a screen description and a container tooltip asked right after a queued click wait for it and are taken after it, in order")
    void readsWaitBehindAQueuedClick() {
        final boolean[] clicking = {true};
        final List<String> taken = new ArrayList<String>();
        WaitingSteps<String> waiting = new WaitingSteps<String>();
        // As ScreenSteps.take does: a step that waits is kept while the click is under way.
        for (String step : new String[] {"screen", "tooltip"}) {
            assertTrue(clicking[0] && WaitingSteps.usesInput(step));
            assertTrue(waiting.offer(step));
        }
        WaitingSteps.Busy busy = () -> clicking[0];
        WaitingSteps.Taker<String> taker = taken::add;
        waiting.takeWhileFree(busy, taker);
        assertTrue(taken.isEmpty(), "nothing reads the screen while the click is under way");
        clicking[0] = false;
        waiting.takeWhileFree(busy, taker);
        assertEquals(Arrays.asList("screen", "tooltip"), taken);
        assertEquals(0, waiting.size());
    }

    @Test
    @DisplayName("steps behind typing are taken in order once it ends; one that starts typing again leaves the rest waiting for it")
    void behindTyping() {
        final boolean[] typing = {true};
        final List<String> taken = new ArrayList<String>();
        WaitingSteps<String> waiting = new WaitingSteps<String>();
        assertTrue(waiting.offer("type b"));
        assertTrue(waiting.offer("click"));
        assertTrue(waiting.offer("hover"));
        WaitingSteps.Busy busy = () -> typing[0];
        WaitingSteps.Taker<String> taker = step -> {
            taken.add(step);
            if (step.startsWith("type")) {
                typing[0] = true;
            }
        };
        waiting.takeWhileFree(busy, taker);
        assertTrue(taken.isEmpty(), "nothing while the typing runs");
        typing[0] = false;
        waiting.takeWhileFree(busy, taker);
        assertEquals(Arrays.asList("type b"), taken, "the next typing runs, the rest wait for it");
        assertEquals(2, waiting.size());
        typing[0] = false;
        waiting.takeWhileFree(busy, taker);
        assertEquals(Arrays.asList("type b", "click", "hover"), taken);
        assertEquals(0, waiting.size());
    }

    @Test
    @DisplayName("at most 16 wait; the next is refused")
    void bound() {
        WaitingSteps<Integer> waiting = new WaitingSteps<Integer>();
        for (int i = 0; i < WaitingSteps.MAX_WAITING; i++) {
            assertTrue(waiting.offer(i));
        }
        assertFalse(waiting.offer(99));
        assertEquals(16, WaitingSteps.MAX_WAITING);
    }
}
