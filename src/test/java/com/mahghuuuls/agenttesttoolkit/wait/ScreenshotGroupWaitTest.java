package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The one result of several players' pictures: when it comes, and what it says of each player. */
class ScreenshotGroupWaitTest {

    private final List<ClientReports.Picture> pictures = new ArrayList<ClientReports.Picture>();

    @BeforeEach
    void start() {
        ToolkitLog.startCaptureForTesting();
        for (String name : new String[] {"Alex", "Bob", "Cara", "Dan"}) {
            pictures.add(new ClientReports.Picture(UUID.randomUUID(), name, true, null, "duel-" + name, 500L));
        }
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
    }

    private void settle(int index, boolean saved, long tick, String reason) {
        ClientReports.Picture picture = pictures.get(index);
        picture.saved = saved;
        picture.file = "screenshots/" + picture.label + ".png";
        picture.frameClientTick = tick;
        picture.reason = reason;
    }

    private ScreenshotGroupWait group() {
        return new ScreenshotGroupWait("duel", pictures, 210, () -> RecordContext.Snapshot.NONE);
    }

    @Test
    @DisplayName("all saved passes, with the ticks between the first and the last frame")
    void allSaved() {
        ScreenshotGroupWait wait = group();
        for (int i = 0; i < 3; i++) {
            settle(i, true, 510 + i, null);
        }
        assertEquals(WaitCondition.Status.PENDING, wait.poll(20).getStatus());
        settle(3, true, 511, null);
        assertEquals(WaitCondition.Status.SATISFIED, wait.poll(21).getStatus());
        wait.ended();
        wait.ended();
        List<String> lines = ToolkitLog.capturedForTesting();
        assertEquals(5, lines.size(), "one record and one line for each player, once");
        assertTrue(lines.get(0).contains("asked=4 saved=4 failed=0 missing=0 requestTick=500 tickSpread=2"), lines.get(0));
    }

    @Test
    @DisplayName("one saved, one failed, one left and one late are each named")
    void eachOutcome() {
        ScreenshotGroupWait wait = group();
        settle(0, true, 510, null);
        settle(1, false, 511, "IOException");
        pictures.get(2).playerLeft = true;
        assertEquals(WaitCondition.Status.PENDING, wait.poll(209).getStatus());
        WaitCondition.Poll poll = wait.poll(210);
        assertEquals(WaitCondition.Status.FAILED, poll.getStatus());
        assertEquals("devtool.screenshots.incomplete", poll.getKey());
        assertEquals("label=duel Bob=failed Cara=left Dan=late", poll.getDetail());
        wait.ended();
        List<String> lines = ToolkitLog.capturedForTesting();
        assertTrue(lines.get(0).contains("asked=4 saved=1 failed=1 missing=2 requestTick=500 tickSpread=0"), lines.get(0));
        assertTrue(lines.get(1).contains("player=Alex label=duel-Alex outcome=saved file=screenshots/duel-Alex.png"
                + " frameClientTick=510"), lines.get(1));
        assertTrue(lines.get(2).contains("outcome=failed") && lines.get(2).contains("reason=IOException"), lines.get(2));
        assertTrue(lines.get(3).contains("player=Cara") && lines.get(3).contains("outcome=left"), lines.get(3));
        assertTrue(lines.get(4).contains("player=Dan") && lines.get(4).contains("outcome=late"), lines.get(4));
        assertFalse(lines.get(4).contains("file="), lines.get(4));
    }

    @Test
    @DisplayName("nothing left to come ends it at once, without a spread when no picture was saved")
    void allGone() {
        for (ClientReports.Picture picture : pictures) {
            picture.playerLeft = true;
        }
        ScreenshotGroupWait wait = group();
        assertEquals(WaitCondition.Status.FAILED, wait.poll(1).getStatus());
        wait.ended();
        assertFalse(ToolkitLog.capturedForTesting().get(0).contains("tickSpread"));
    }
}
