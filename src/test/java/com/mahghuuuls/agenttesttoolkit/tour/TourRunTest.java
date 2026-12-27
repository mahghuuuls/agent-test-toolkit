package com.mahghuuuls.agenttesttoolkit.tour;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TourRunTest {

    private static final int LIMIT = 5;

    private final Stage stage = new Stage();
    private final List<TourRun> over = new ArrayList<TourRun>();

    /** A player on paper, whose pictures and troubles the test decides. */
    private static final class Stage implements TourStage {
        final List<String> visits = new ArrayList<String>();
        TourPicture picture;
        String interrupted;
        String refuses;
        String breaksAt;
        boolean canReturn = true;
        boolean breaksReturning;
        int returns;

        @Override
        public String visit(TourPlace place) {
            visits.add(place.getLabel());
            picture = null;
            if (place.getLabel().equals(breaksAt)) {
                throw new IllegalStateException("broken");
            }
            return refuses;
        }

        @Override
        public TourPicture picture() {
            return picture;
        }

        @Override
        public String interrupted() {
            return interrupted;
        }

        @Override
        public boolean comeBack() {
            returns++;
            if (breaksReturning) {
                throw new IllegalStateException("no way back");
            }
            return canReturn;
        }

        @Override
        public RecordContext.Snapshot context() {
            return RecordContext.Snapshot.NONE;
        }
    }

    private TourRun tour(String... labels) {
        List<TourPlace> places = new ArrayList<TourPlace>();
        for (String label : labels) {
            places.add(new TourPlace(label, 0, 64, 0, 0, 0));
        }
        TourRun run = new TourRun("t", "Alex", places, stage, LIMIT, over::add);
        run.start();
        return run;
    }

    private static List<String> outcomes(TourRun run) {
        List<String> found = new ArrayList<String>();
        for (TourPicture picture : run.getPictures()) {
            found.add(picture.getOutcome());
        }
        return found;
    }

    private void backOnce(TourRun run, String why) {
        assertEquals(why, run.getEndedBy());
        assertEquals(1, stage.returns);
        assertEquals(1, over.size());
        // Nothing may move the player again once they are back.
        int visits = stage.visits.size();
        run.tick();
        run.end("again");
        assertEquals(1, stage.returns);
        assertEquals(1, over.size());
        assertEquals(visits, stage.visits.size());
        assertEquals(why, run.getEndedBy());
        assertEquals(run.getPlaces().size(), run.getPictures().size());
    }

    @Test
    @DisplayName("every place is visited in order, each after the picture of the one before")
    void allSaved() {
        TourRun run = tour("a", "b", "c");
        assertEquals(Arrays.asList("a"), stage.visits);
        run.tick();
        assertEquals(Arrays.asList("a"), stage.visits);
        for (int i = 1; i <= 3; i++) {
            assertFalse(run.isOver());
            stage.picture = TourPicture.saved("f" + i, i);
            run.tick();
        }
        assertEquals(Arrays.asList("a", "b", "c"), stage.visits);
        backOnce(run, "done");
        assertTrue(run.isComplete());
        assertEquals("f2", run.getPictures().get(1).getFile());
    }

    @Test
    @DisplayName("a picture without its land, a failed and a late one do not end the tour")
    void goesOn() {
        TourRun run = tour("a", "b", "c", "d");
        stage.picture = TourPicture.failed("landMissing");
        run.tick();
        stage.picture = TourPicture.failed("noWorld");
        run.tick();
        for (int i = 0; i < LIMIT; i++) {
            assertEquals(3, stage.visits.size());
            run.tick();
        }
        stage.picture = TourPicture.saved("f", 1);
        run.tick();
        assertEquals(Arrays.asList("landMissing", "failed", "failed", "saved"), outcomes(run));
        assertEquals("late", run.getPictures().get(2).getReason());
        backOnce(run, "done");
        assertFalse(run.isComplete());
    }

    @Test
    @DisplayName("a picture that cannot be asked fails, and the tour goes on")
    void refused() {
        stage.refuses = "no toolkit";
        TourRun run = tour("a", "b");
        run.tick();
        stage.refuses = null;
        run.tick();
        assertEquals("no toolkit", run.getPictures().get(0).getReason());
        assertEquals("no toolkit", run.getPictures().get(1).getReason());
        backOnce(run, "done");
    }

    @Test
    @DisplayName("a stop in the middle: the picture on its way failed, the rest was not reached")
    void stopped() {
        TourRun run = tour("a", "b", "c");
        stage.picture = TourPicture.saved("f", 1);
        run.tick();
        run.end("stop");
        assertEquals(Arrays.asList("saved", "failed", "notReached"), outcomes(run));
        assertEquals("stop", run.getPictures().get(1).getReason());
        backOnce(run, "stop");
        assertFalse(run.isComplete());
    }

    @Test
    @DisplayName("a player who is no longer held ends the tour, and is not moved on")
    void interrupted() {
        TourRun run = tour("a", "b", "c");
        stage.picture = TourPicture.saved("f", 1);
        stage.interrupted = "died";
        stage.canReturn = false;
        run.tick();
        // The picture came first and counts; the next place was never reached.
        assertEquals(Arrays.asList("saved", "notReached", "notReached"), outcomes(run));
        assertEquals(Arrays.asList("a"), stage.visits);
        assertFalse(run.isReturned());
        backOnce(run, "died");
    }

    @Test
    @DisplayName("a tour that breaks at the first or at a later place still brings the player back")
    void broken() {
        stage.breaksAt = "a";
        backOnce(tour("a", "b"), "error");
        assertEquals(Arrays.asList("failed", "notReached"), outcomes(over.get(0)));

        stage.returns = 0;
        over.clear();
        stage.breaksAt = "b";
        TourRun run = tour("a", "b");
        stage.picture = TourPicture.saved("f", 1);
        run.tick();
        assertEquals(Arrays.asList("saved", "failed"), outcomes(run));
        backOnce(run, "error");
        assertTrue(run.isReturned());
        assertEquals("broken", run.getProblem().getMessage());
    }

    @Test
    @DisplayName("a way back that breaks is reported, never tried twice, and is not a complete tour")
    void noWayBack() {
        stage.breaksReturning = true;
        TourRun run = tour("a");
        stage.picture = TourPicture.saved("f", 1);
        run.tick();
        assertFalse(run.isReturned());
        assertFalse(run.isComplete());
        assertEquals("no way back", run.getProblem().getMessage());
        backOnce(run, "done");
    }

    @Test
    @DisplayName("a place without a picture is described without a file or a tick")
    void placeWithoutAPicture() {
        TourPlace place = new TourPlace("ring-19", 1.5D, 6.0D, -2.5D, -54.0F, 0.0F);
        LogRecord line = LogRecord.of(EventType.PICTURE_TOUR_STOP);
        Tours.describe(place, TourPicture.failed("landMissing"), line);
        String written = line.toString();
        assertTrue(written.contains("label=ring-19 outcome=landMissing"), written);
        assertFalse(written.contains("frameClientTick"), written);
        assertTrue(written.contains("x=1.50 y=6.00 z=-2.50 yaw=-54.00 pitch=0.00"), written);
    }
}
