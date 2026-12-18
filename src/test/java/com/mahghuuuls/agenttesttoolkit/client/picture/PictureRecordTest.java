package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the record of a measured region says: what was asked, where that was, and in how large a picture. */
class PictureRecordTest {

    @BeforeEach
    void startCapture() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void stopCapture() {
        ToolkitLog.stopCaptureForTesting();
    }

    /** The one record of this region in a black picture of 81 by 40 pixels at scale 2. */
    private static String record(String region) {
        PictureOptions options = PictureOptions.parseText(region);
        Pictures.write(new PictureMeasure(new int[81 * 40], 81, 40, 2, options), options, "bar", 7, 0);
        String record = ToolkitLog.capturedForTesting().get(ToolkitLog.capturedForTesting().size() - 1);
        assertTrue(record.contains("[PICTURE_REGION]"), record);
        assertTrue(record.contains("pictureGui=41,20") && record.contains("picturePx=81,40"), record);
        return record;
    }

    @Test
    @DisplayName("with an anchor both the numbers asked and the place they gave; without one only the place")
    void region() {
        String anchored = record("region=-10,-8,5,3 anchor=bottom_center");
        assertTrue(anchored.contains("anchor=bottom_center asked=-10,-8,5,3 gui=10,12,5,3"), anchored);
        assertTrue(anchored.contains(" px=20,24,10,6 "), anchored);
        String plain = record("region=1,2,3,4");
        assertTrue(plain.contains(" gui=1,2,3,4 ") && plain.contains(" px=2,4,6,8 "), plain);
        assertFalse(plain.contains("anchor=") || plain.contains("asked="), plain);
    }

    @Test
    @DisplayName("a region that leaves the picture says where it would be, and measures nothing")
    void outside() {
        String out = record("region=-5,0,6,3 anchor=center_right");
        assertTrue(out.contains("asked=-5,0,6,3 gui=36,10,6,3") && out.contains("reason=outsidePicture"), out);
        assertFalse(out.contains("hash=") || out.contains(" px="), out);
    }
}
