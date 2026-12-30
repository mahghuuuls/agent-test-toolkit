package com.mahghuuuls.agenttesttoolkit.walk;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.walk.WalkRun.Press;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The owner's tour: who decides what, in which order, and that it ends once in every way. */
class WalkRunTest {

    private final List<String> done = new ArrayList<String>();
    private final List<String> told = new ArrayList<String>();
    private String interrupted;
    private boolean breaks;
    private int overs;

    private final WalkStage stage = new WalkStage() {
        @Override
        public void begin() {
            done.add("begin");
        }

        @Override
        public void go(WalkPlace place) {
            if (breaks) {
                throw new IllegalStateException("no such place");
            }
            done.add(place.getName());
        }

        @Override
        public void show(WalkRun run) {
            done.add("show " + run.getPhase());
        }

        @Override
        public String interrupted() {
            return interrupted;
        }

        @Override
        public boolean comeBack() {
            done.add("back");
            return true;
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

    private WalkRun run(int limit, String... names) {
        List<WalkPlace> places = new ArrayList<WalkPlace>();
        for (String name : names) {
            places.add(new WalkPlace(name, "Is it right?", 0, 0, 0, 0, 0));
        }
        WalkRun run = new WalkRun("t", "Alex", places, stage, limit, (walk, index, answer) ->
                told.add(walk.getPlaces().get(index).getName() + " " + answer.getAnswer() + " " + answer.getNote() + " "
                        + answer.getFile()), over -> overs++);
        run.open();
        return run;
    }

    private static void press(WalkRun run, Press... presses) {
        for (Press press : presses) {
            run.press(run.getStep(), press, "", "");
        }
    }

    @Test
    @DisplayName("nobody is moved before the start, and only start or stop counts there")
    void waits() {
        WalkRun run = run(100, "a", "b");
        press(run, Press.GOOD, Press.WRONG, Press.BACK, Press.NOTE);
        assertEquals(Arrays.asList("show READY"), done);
        press(run, Press.NEXT);
        assertEquals(Arrays.asList("show READY", "begin", "a", "show PLACE"), done);
    }

    @Test
    @DisplayName("good, wrong with a note, on, back, good: the answers say exactly that, in order")
    void order() {
        WalkRun run = run(100, "a", "b", "c", "d");
        press(run, Press.NEXT, Press.GOOD);
        run.press(run.getStep(), Press.WRONG, "", "screenshots/x.png");
        run.press(run.getStep(), Press.NOTE, "hole in the roof", "");
        press(run, Press.NEXT, Press.BACK, Press.GOOD);
        assertEquals(Arrays.asList("a good null null", "b wrong null screenshots/x.png",
                "b wrong hole in the roof screenshots/x.png", "c good null null"), told);
        assertEquals(3, run.getIndex());
        assertEquals(1, run.count(WalkAnswer.NOT_ANSWERED));
    }

    @Test
    @DisplayName("after wrong the owner stays; Enter without words goes on and gives no second answer")
    void wrongStays() {
        WalkRun run = run(100, "a", "b");
        press(run, Press.NEXT);
        run.press(run.getStep(), Press.WRONG, "noFrame", "");
        assertEquals(0, run.getIndex());
        assertEquals("noFrame", run.getAnswer(0).getPictureReason());
        press(run, Press.NOTE);
        assertEquals(1, run.getIndex());
        assertEquals(1, told.size());
        press(run, Press.NOTE);
        assertEquals(1, run.getIndex(), "no note where nothing was called wrong");
    }

    @Test
    @DisplayName("the last answer counts, and going on keeps it")
    void changed() {
        WalkRun run = run(100, "a");
        press(run, Press.NEXT, Press.GOOD, Press.BACK);
        run.press(run.getStep(), Press.WRONG, "", "f");
        press(run, Press.NEXT);
        assertEquals(WalkRun.Phase.ASK, run.getPhase());
        assertEquals("wrong", run.getAnswer(0).getAnswer());
        assertEquals(0, run.count(WalkAnswer.GOOD));
    }

    @Test
    @DisplayName("the second half of a double press does nothing")
    void doublePress() {
        WalkRun run = run(100, "a", "b", "c");
        press(run, Press.NEXT);
        int step = run.getStep();
        run.press(step, Press.GOOD, "", "");
        run.press(step, Press.GOOD, "", "");
        assertEquals(1, run.getIndex());
        assertEquals(1, told.size());
    }

    @Test
    @DisplayName("the stop counts also when the tour went on before it arrived")
    void lateStop() {
        WalkRun run = run(100, "a", "b", "c");
        press(run, Press.NEXT);
        int step = run.getStep();
        run.press(step + 1, Press.STOP, "", "");
        assertFalse(run.isOver(), "the last stop of an earlier tour");
        run.press(step, Press.GOOD, "", "");
        run.press(step, Press.STOP, "", "");
        assertEquals(WalkRun.BY_PLAYER, run.getEndedBy());
        assertEquals(1, run.count(WalkAnswer.GOOD));
    }

    @Test
    @DisplayName("after the last place the owner is asked, and can go back or end it")
    void asks() {
        WalkRun run = run(100, "a");
        press(run, Press.NEXT, Press.BACK, Press.GOOD, Press.GOOD);
        assertEquals(1, told.size(), "there is no place to answer for");
        press(run, Press.BACK);
        assertEquals(WalkRun.Phase.PLACE, run.getPhase());
        press(run, Press.NEXT, Press.NEXT);
        assertEquals(WalkRun.DONE, run.getEndedBy());
        assertTrue(run.isReturned() && run.isEndedByOwner());
        assertEquals("back", done.get(done.size() - 2));
        assertEquals("show OVER", done.get(done.size() - 1));
    }

    @Test
    @DisplayName("each other end comes once, keeps the answers and brings the owner back")
    void ends() {
        for (String why : new String[] {WalkRun.STOPPED, WalkRun.LEFT, WalkRun.SESSION_STOPPED, WalkRun.SERVER_STOPPING}) {
            WalkRun run = run(100, "a", "b");
            press(run, Press.NEXT, Press.GOOD);
            run.end(why);
            run.end(WalkRun.DONE);
            press(run, Press.GOOD);
            assertEquals(why, run.getEndedBy());
            assertFalse(run.isEndedByOwner());
            assertEquals(1, run.count(WalkAnswer.GOOD));
        }
        assertEquals(4, overs);
        WalkRun byKey = run(100, "a");
        press(byKey, Press.NEXT, Press.STOP);
        assertEquals(WalkRun.BY_PLAYER, byKey.getEndedBy());
        WalkRun died = run(100, "a");
        press(died, Press.NEXT);
        interrupted = WalkRun.DIED;
        died.tick();
        assertEquals(WalkRun.DIED, died.getEndedBy());
        interrupted = null;
    }

    @Test
    @DisplayName("the limit ends it, also when the owner never started, who is then where they were")
    void limit() {
        WalkRun run = run(3, "a");
        run.tick();
        run.tick();
        assertFalse(run.isOver());
        run.tick();
        assertEquals(WalkRun.LIMIT, run.getEndedBy());
        assertTrue(run.isReturned());
        assertFalse(done.contains("back"));
    }

    @Test
    @DisplayName("a place that breaks ends the tour, and the owner is brought back")
    void broken() {
        WalkRun run = run(100, "a", "b");
        press(run, Press.NEXT);
        breaks = true;
        press(run, Press.GOOD);
        assertEquals(WalkRun.ERROR, run.getEndedBy());
        assertTrue(run.isReturned());
        assertEquals(1, overs);
    }
}
