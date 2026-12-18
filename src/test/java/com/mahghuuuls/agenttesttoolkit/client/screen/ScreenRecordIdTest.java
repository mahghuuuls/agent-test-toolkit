package com.mahghuuuls.agenttesttoolkit.client.screen;

import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The request's field in the records of one screen reading. Before 1.14.0 a channel request wrote
 * its id over each button's own, so no button could be clicked by the id the record gave.
 */
class ScreenRecordIdTest {

    @BeforeEach
    void startCapture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stopCapture() {
        ToolkitLog.stopCaptureForTesting();
    }

    private static ScreenReader.Info menu() {
        return new ScreenReader.Info(null, Collections.singletonList("a.Menu"), 0, 0, 2.0D, true,
                Arrays.asList(new ScreenTargets.Button(1, "Single", 10, 20, 200, 20, true, true),
                        new ScreenTargets.Button(4, "Quit", 10, 44, 98, 20, true, true)),
                Collections.singletonList(new ScreenTargets.SlotView(7, 2, 8, 18, "minecraft:stone", 3, true)), true);
    }

    @Test
    @DisplayName("a channel request: every record has requestId, a button keeps its own id, the other two keep the request's in id")
    void channelRequest() {
        ScreenReader.write(menu(), "id", "r1");
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals(4, records.size(), records.toString());
        assertTrue(records.get(0).contains(" id=r1") && records.get(0).contains("requestId=r1"), records.get(0));
        assertTrue(records.get(1).contains(" id=1 ") && records.get(1).contains("requestId=r1"), records.get(1));
        assertTrue(records.get(2).contains(" id=4 ") && records.get(2).contains("requestId=r1"), records.get(2));
        assertTrue(records.get(3).contains(" id=r1") && records.get(3).contains("requestId=r1")
                && records.get(3).contains("slot=7"), records.get(3));
    }

    @Test
    @DisplayName("a server's step keeps requestTick and adds no requestId")
    void serverStep() {
        ScreenReader.write(menu(), "requestTick", "55");
        for (String record : ToolkitLog.capturedForTesting()) {
            assertTrue(record.contains("requestTick=55"), record);
            assertFalse(record.contains("requestId="), record);
        }
    }
}
