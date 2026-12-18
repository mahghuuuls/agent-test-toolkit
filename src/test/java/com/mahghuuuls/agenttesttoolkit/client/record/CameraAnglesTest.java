package com.mahghuuuls.agenttesttoolkit.client.record;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The camera's angles read back from a matrix built as the game builds it. */
class CameraAnglesTest {

    private static double[] identity() {
        return new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /** OpenGL's rotate: the matrix so far times the turn, both column by column. */
    private static double[] rotate(double[] m, double degrees, int axis) {
        double c = Math.cos(Math.toRadians(degrees));
        double s = Math.sin(Math.toRadians(degrees));
        double[] t = identity();
        int a = (axis + 1) % 3;
        int b = (axis + 2) % 3;
        t[a * 4 + a] = c;
        t[a * 4 + b] = s;
        t[b * 4 + a] = -s;
        t[b * 4 + b] = c;
        return times(m, t);
    }

    private static double[] translate(double[] m, double x, double y, double z) {
        double[] t = identity();
        t[12] = x;
        t[13] = y;
        t[14] = z;
        return times(m, t);
    }

    private static double[] times(double[] m, double[] t) {
        double[] out = new double[16];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                for (int k = 0; k < 4; k++) {
                    out[col * 4 + row] += m[k * 4 + row] * t[col * 4 + k];
                }
            }
        }
        return out;
    }

    /** The game's camera: roll, pitch, then the player's yaw plus 180, and down to the feet. */
    private static double[] camera(double[] before, double yaw, double pitch, double roll) {
        double[] m = translate(before, 0, 0, 0.05);
        m = rotate(m, roll, 2);
        m = rotate(m, pitch, 0);
        m = rotate(m, yaw + 180, 1);
        return translate(m, 0, -1.62, 0);
    }

    private static CameraAngles read(double[] m) {
        return read(m, 0);
    }

    private static CameraAngles read(double[] m, double askedYaw) {
        float[] floats = new float[16];
        for (int i = 0; i < 16; i++) {
            floats[i] = (float) m[i];
        }
        return CameraAngles.of(floats, askedYaw);
    }

    @Test
    @DisplayName("every view comes back with the angles it was made of")
    void roundTrip() {
        for (int yaw = -180; yaw < 180; yaw += 15) {
            for (int pitch = -85; pitch <= 85; pitch += 17) {
                for (int roll = -60; roll <= 60; roll += 20) {
                    CameraAngles angles = read(camera(identity(), yaw, pitch, roll));
                    String view = yaw + " " + pitch + " " + roll;
                    assertEquals(yaw, angles.yaw, 0.011, view);
                    assertEquals(pitch, angles.pitch, 0.011, view);
                    assertEquals(roll, angles.roll, 0.011, view);
                }
            }
        }
    }

    @Test
    @DisplayName("straight up and down: the yaw is the camera's own, and a tilt is roll and no turn")
    void straight() {
        for (int pitch : new int[] {-90, 90}) {
            for (int tilt : new int[] {0, -14, 14}) {
                CameraAngles angles = read(camera(rotate(identity(), tilt, 2), 30, pitch, 0), 30);
                assertEquals(pitch, angles.pitch, 0.05);
                assertEquals(30, angles.yaw, 0.05);
                assertEquals(tilt, angles.roll, 0.05, "pitch " + pitch);
            }
        }
    }

    @Test
    @DisplayName("the front view straight up or down is turned half around and not tilted")
    void straightFront() {
        CameraAngles angles = read(camera(rotate(identity(), 180, 1), 30, 90, 0), 30);
        assertEquals(-90, angles.pitch, 0.05);
        assertEquals(-150, angles.yaw, 0.05);
        assertEquals(0, angles.roll, 0.05);
    }

    @Test
    @DisplayName("a tilt the game puts in front, as for a hit, shows as roll of the drawn camera")
    void hurtTilt() {
        CameraAngles angles = read(camera(rotate(identity(), -14, 2), 45, 0, 0));
        assertEquals(-14, angles.roll, 0.011);
        assertEquals(45, angles.yaw, 0.011);
    }

    @Test
    @DisplayName("a still view has exactly no roll, without a minus sign, and angles stay within half a circle")
    void tidy() {
        assertEquals("0.0", String.valueOf(read(camera(identity(), 12.34, 56.78, 0)).roll));
        assertEquals("0.0", String.valueOf(CameraAngles.tidy(-0.001)));
        assertEquals(-180.0, CameraAngles.tidy(180));
        assertEquals(-180.0, CameraAngles.tidy(179.999), "rounded over the edge");
        assertEquals(-170.0, CameraAngles.tidy(550));
        assertEquals(170.0, CameraAngles.tidy(-550));
        assertEquals(1.24, CameraAngles.tidy(361.236));
    }

    @Test
    @DisplayName("counts are listed largest first, at most eight, with the rest as other")
    void topCounts() {
        TopCounts counts = new TopCounts();
        assertEquals(true, counts.isEmpty());
        for (int i = 0; i < 5; i++) {
            counts.add("crit");
        }
        counts.add("smoke");
        counts.add("flame");
        assertEquals("crit:5,flame:1,smoke:1", counts.text());
        for (String name : new String[] {"a", "b", "c", "d", "e", "x", "y", "y"}) {
            counts.add(name);
        }
        // crit 5, y 2, then a b c d e flame; smoke and x are left.
        assertEquals("crit:5,y:2,a:1,b:1,c:1,d:1,e:1,flame:1,other:2", counts.text());
        counts.clear();
        assertEquals("", counts.text());
    }
}
