package com.mahghuuuls.agenttesttoolkit.hold;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The hold's drift rule: in place within 0.01 blocks and the same view; drifted beyond that or
 * with the view turned; moved away beyond 2 blocks. The view is compared on the circle.
 */
class HoldDriftTest {

    private static final double[] TARGET = {10.5D, 64.0D, -3.5D, 90.0D, 0.0D};

    private static HoldDrift.State at(double x, double y, double z, double yaw, double pitch) {
        return HoldDrift.judge(TARGET, new double[] {x, y, z, yaw, pitch});
    }

    @Test
    @DisplayName("on the spot, or less than 0.01 blocks off, is in place; more is a drift")
    void position() {
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D, 64.0D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.IN_PLACE, at(10.505D, 64.0D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 63.98D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 64.0D, -3.48D, 90.0D, 0.0D));
    }

    @Test
    @DisplayName("a view turned is a drift; 450 degrees is the same yaw as 90, and -270 too")
    void view() {
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 64.0D, -3.5D, 91.0D, 0.0D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 64.0D, -3.5D, 90.0D, 5.0D));
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D, 64.0D, -3.5D, 450.0D, 0.0D));
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D, 64.0D, -3.5D, -270.0D, 0.0D));
        assertEquals(1.0D, HoldDrift.angleOff(359.5D, 0.5D), 1e-9);
    }

    @Test
    @DisplayName("both 0.01 thresholds pinned: 0.0099 off is in place and 0.0101 off is a drift, in blocks and in degrees")
    void thresholds() {
        assertEquals(0.01D, HoldDrift.DRIFT_BLOCKS, 0.0D);
        assertEquals(0.01D, HoldDrift.VIEW_DEGREES, 0.0D);
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D, 64.0D - 0.0099D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 64.0D - 0.0101D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D + 0.0099D, 64.0D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D + 0.0101D, 64.0D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D, 64.0D, -3.5D, 90.0099D, 0.0D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 64.0D, -3.5D, 90.0101D, 0.0D));
        assertEquals(HoldDrift.State.IN_PLACE, at(10.5D, 64.0D, -3.5D, 90.0D, -0.0099D));
        assertEquals(HoldDrift.State.DRIFTED, at(10.5D, 64.0D, -3.5D, 90.0D, -0.0101D));
    }

    @Test
    @DisplayName("up to 2 blocks away is a drift put back; beyond 2 the player was moved away")
    void moved() {
        assertEquals(HoldDrift.State.DRIFTED, at(12.5D, 64.0D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.MOVED, at(12.51D, 64.0D, -3.5D, 90.0D, 0.0D));
        assertEquals(HoldDrift.State.MOVED, at(10.5D, 60.0D, -3.5D, 90.0D, 0.0D));
    }
}
