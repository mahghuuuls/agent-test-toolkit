package com.mahghuuuls.agenttesttoolkit.walk;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.wait.WalkWait;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The records of an owner's tour in each of its ends, the places prepared for it, and what a run makes of it. */
class WalksTest {

    private final UUID alex = UUID.randomUUID();
    private String interrupted;

    private final WalkStage stage = new WalkStage() {
        @Override
        public void begin() {
        }

        @Override
        public void go(WalkPlace place) {
        }

        @Override
        public void show(WalkRun run) {
        }

        @Override
        public String interrupted() {
            return interrupted;
        }

        @Override
        public boolean comeBack() {
            return !WalkRun.LEFT.equals(interrupted);
        }

        @Override
        public Spot spot() {
            return null;
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.Snapshot.NONE;
        }
    };

    @BeforeEach
    void start() {
        Walks.clear();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
        Walks.clear();
    }

    private static WalkPlace place(String name) {
        return new WalkPlace(name, "Is it right?", 1, 2, 3, 4, 5);
    }

    /** Started, and the first of its three places answered. */
    private WalkRun answered(int limit) {
        for (String name : new String[] {"a", "b", "c"}) {
            Walks.prepare("t", place(name));
        }
        WalkRun run = Walks.start(alex, "Alex", "t", stage, limit);
        press(run, WalkRun.Press.NEXT, WalkRun.Press.GOOD);
        return run;
    }

    private void press(WalkRun run, WalkRun.Press... presses) {
        for (WalkRun.Press press : presses) {
            Walks.press(alex, "t", run.getStep(), press, "", "", "arrows", false);
        }
    }

    /** The records of the end: one line for each place, then the whole. */
    private static List<String> ending() {
        List<String> found = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[WALK_PLACE]") || line.contains("action=ended")) {
                found.add(line);
            }
        }
        return found;
    }

    private void end(String why, WalkRun run) {
        if (WalkRun.DONE.equals(why)) {
            press(run, WalkRun.Press.NEXT, WalkRun.Press.NEXT, WalkRun.Press.NEXT);
        } else if (WalkRun.BY_PLAYER.equals(why)) {
            press(run, WalkRun.Press.STOP);
        } else if (WalkRun.LIMIT.equals(why)) {
            for (int i = 0; i < 50; i++) {
                Walks.tick();
            }
        } else if (WalkRun.LEFT.equals(why) || WalkRun.DIED.equals(why)) {
            interrupted = why;
            Walks.tick();
        } else {
            Walks.endAll(why);
        }
    }

    @Test
    @DisplayName("each of the eight ends writes every place and then the whole, and only the owner's own two pass a wait")
    void ends() {
        for (String why : new String[] {WalkRun.DONE, WalkRun.BY_PLAYER, WalkRun.STOPPED, WalkRun.LIMIT, WalkRun.LEFT,
                WalkRun.DIED, WalkRun.SESSION_STOPPED, WalkRun.SERVER_STOPPING}) {
            interrupted = null;
            ToolkitLog.startCaptureForTesting();
            WalkRun run = answered(50);
            WalkWait wait = new WalkWait(alex, run);
            assertEquals(WaitCondition.Status.PENDING, wait.poll(1).getStatus(), why);
            end(why, run);
            List<String> lines = ending();
            assertEquals(4, lines.size(), why);
            assertTrue(lines.get(0).contains("place=a index=1 answer=good"), lines.get(0));
            assertTrue(lines.get(1).contains("place=b index=2 answer=notAnswered"), lines.get(1));
            assertTrue(lines.get(2).contains("place=c index=3 answer=notAnswered"), lines.get(2));
            assertTrue(lines.get(3).contains("good=1 wrong=0 notAnswered=2 endedBy=" + why + " returned="
                    + !WalkRun.LEFT.equals(why)), lines.get(3));
            assertFalse(Walks.isOn(alex), why);
            boolean own = WalkRun.DONE.equals(why) || WalkRun.BY_PLAYER.equals(why);
            WaitCondition.Poll poll = wait.poll(2);
            assertEquals(own ? WaitCondition.Status.SATISFIED : WaitCondition.Status.FAILED, poll.getStatus(), why);
        }
    }

    @Test
    @DisplayName("a run that ends first ends the tour as stopped")
    void runEnds() {
        WalkRun run = answered(50);
        new WalkWait(alex, run).ended();
        assertEquals(WalkRun.STOPPED, run.getEndedBy());
    }

    @Test
    @DisplayName("a tour takes 64 places and no more; a known name gets its new text; a session's end forgets them")
    void prepared() {
        for (int i = 1; i <= Walks.MAX_PLACES; i++) {
            assertEquals(i, Walks.prepare("t", place("p" + i)));
        }
        assertEquals(0, Walks.prepare("t", place("more")));
        assertEquals(64, Walks.prepare("t", new WalkPlace("p1", "Other?", 0, 0, 0, 0, 0)));
        assertEquals("Other?", Walks.prepared("t").get(0).getText());
        Walks.endAll(WalkRun.SESSION_STOPPED);
        assertTrue(Walks.prepared("t").isEmpty());
    }

    @Test
    @DisplayName("each refusal and the early end say a sentence, not only their key")
    void sentences() throws Exception {
        String words = new String(Files.readAllBytes(Paths.get(
                "src/main/resources/assets/agenttesttoolkit/lang/en_us.lang")), StandardCharsets.UTF_8);
        for (String key : new String[] {"noPlaces", "full", "playerRequired", "active", "incomplete"}) {
            assertTrue(words.contains("\ndevtool.walk." + key + "=[DevToolkit] "), key);
        }
    }
}
