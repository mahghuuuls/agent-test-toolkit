package com.mahghuuuls.agenttesttoolkit.tour;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.wait.TourWait;
import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToursTest {

    private final UUID alex = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    /** A player on paper; one whose world is gone breaks the records of the end. */
    private static final class Stage implements TourStage {
        TourPicture picture;
        boolean noWorld;
        int returns;

        @Override
        public String visit(TourPlace place) {
            picture = null;
            return null;
        }

        @Override
        public TourPicture picture() {
            return picture;
        }

        @Override
        public String interrupted() {
            return null;
        }

        @Override
        public boolean comeBack() {
            returns++;
            return true;
        }

        @Override
        public RecordContext.Snapshot context() {
            if (noWorld) {
                throw new IllegalStateException("no world");
            }
            return RecordContext.Snapshot.NONE;
        }
    }

    @BeforeEach
    void start() {
        Tours.clear();
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
        Tours.clear();
    }

    private static TourRun tour(UUID player, String name, Stage stage) {
        List<TourPlace> places = new ArrayList<TourPlace>();
        for (String label : Arrays.asList("a", "b", "c")) {
            places.add(new TourPlace(label, 0, 64, 0, 0, 0));
        }
        return Tours.start(player, name, "t", places, stage, 100);
    }

    private static List<String> records(String type) {
        List<String> found = new ArrayList<String>();
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[" + type + "]")) {
                found.add(line);
            }
        }
        return found;
    }

    @Test
    @DisplayName("a tour that is left writes a line for each place: saved, not settled and never reached")
    void everyPlaceHasItsLine() {
        Stage stage = new Stage();
        TourRun run = tour(alex, "Alex", stage);
        stage.picture = TourPicture.saved("screenshots/a.png", 7L).withEyes("minecraft:water", Boolean.FALSE);
        Tours.tick();
        Tours.end(alex, TourRun.LEFT);
        assertFalse(Tours.isOn(alex));
        assertEquals(1, stage.returns);
        List<String> places = records("PICTURE_TOUR_STOP");
        assertEquals(3, places.size(), places.toString());
        assertTrue(places.get(0).contains("outcome=saved file=screenshots/a.png frameClientTick=7"), places.get(0));
        assertTrue(places.get(0).contains("eyesInBlock=minecraft:water viewCovered=false"), places.get(0));
        assertTrue(places.get(1).contains("outcome=failed reason=left"), places.get(1));
        assertTrue(places.get(2).contains("outcome=notReached"), places.get(2));
        assertFalse(places.get(1).contains("frameClientTick"), places.get(1));
        assertEquals(1, records("PICTURE_TOUR").size());
        assertTrue(run.isReturned());
    }

    @Test
    @DisplayName("records that cannot be written are said, and keep no other player from coming back")
    void brokenRecords() {
        Stage broken = new Stage();
        broken.noWorld = true;
        Stage fine = new Stage();
        tour(alex, "Alex", broken);
        tour(bob, "Bob", fine);
        Tours.endAll(TourRun.SERVER_STOPPING);
        assertEquals(1, broken.returns);
        assertEquals(1, fine.returns);
        assertFalse(Tours.any());
        assertEquals(1, records("ERROR").size());
        assertTrue(records("PICTURE_TOUR").get(0).contains("player=Bob"));
    }

    @Test
    @DisplayName("a run that ends takes its tour with it, but not the player's next one")
    void runEnds() {
        Stage first = new Stage();
        TourWait wait = new TourWait(alex, tour(alex, "Alex", first));
        assertEquals(WaitCondition.Poll.pending().getStatus(), wait.poll(1).getStatus());
        wait.ended();
        assertEquals(1, first.returns);
        assertFalse(Tours.isOn(alex));
        assertTrue(records("PICTURE_TOUR").get(0).contains("endedBy=runEnded"));

        Stage next = new Stage();
        tour(alex, "Alex", next);
        wait.ended();
        assertEquals(0, next.returns);
        assertTrue(Tours.isOn(alex));
    }

    @Test
    @DisplayName("the wait passes only when every picture is saved")
    void waitJudges() {
        Stage stage = new Stage();
        TourWait wait = new TourWait(alex, tour(alex, "Alex", stage));
        for (int place = 0; place < 3; place++) {
            stage.picture = TourPicture.saved("p.png", 1L);
            Tours.tick();
        }
        assertEquals(WaitCondition.Poll.satisfied().getStatus(), wait.poll(1).getStatus());

        TourWait stopped = new TourWait(bob, tour(bob, "Bob", new Stage()));
        Tours.end(bob, TourRun.STOPPED);
        WaitCondition.Poll poll = stopped.poll(1);
        assertEquals(WaitCondition.Poll.failed(TourWait.KEY_INCOMPLETE, "x").getStatus(), poll.getStatus());
    }
}
