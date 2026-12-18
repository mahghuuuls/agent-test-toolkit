package com.mahghuuuls.agenttesttoolkit.client.record;

/**
 * The camera's yaw, pitch and roll from the finished matrix the world is drawn with, in the
 * game's own sense: yaw 0 looks south, a pitch above 0 down. The game builds the matrix as roll,
 * then pitch, then yaw plus 180, and puts its own tilts in front; whatever made it, these are the
 * three angles that give the same view. Pure.
 */
final class CameraAngles {

    /** Below this the camera looks straight up or down, where yaw and roll are one turn. */
    private static final double STRAIGHT = 1.0e-3;

    final double yaw;
    final double pitch;
    final double roll;

    private CameraAngles(double yaw, double pitch, double roll) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
    }

    /**
     * @param m        the 16 values column by column, as OpenGL gives them
     * @param askedYaw the yaw the camera was set to; straight up or down only it can tell a turn from a tilt
     */
    static CameraAngles of(float[] m, double askedYaw) {
        // The third row is the view's direction; its length is not 1 while the picture is stretched.
        double length = Math.sqrt(m[2] * m[2] + m[6] * m[6] + m[10] * m[10]);
        double up = length == 0 ? 0 : Math.max(-1.0, Math.min(1.0, m[6] / length));
        double pitch = Math.toDegrees(Math.asin(up));
        if (Math.sqrt(Math.max(0, 1 - up * up)) < STRAIGHT) {
            double turn = Math.toDegrees(Math.atan2(m[8], m[0])) - 180;
            double tilt = tidy(up > 0 ? turn - askedYaw : askedYaw - turn);
            // The front view turns the camera half around; that half is no tilt.
            double half = Math.abs(tilt) > 90 ? 180 : 0;
            return new CameraAngles(tidy(askedYaw + half), tidy(pitch), tidy(tilt + half));
        }
        return new CameraAngles(tidy(Math.toDegrees(Math.atan2(-m[2], m[10])) - 180), tidy(pitch),
                tidy(Math.toDegrees(Math.atan2(-m[4], m[5]))));
    }

    /** From -180 up to 180, rounded to the two places written, and never a zero with a minus sign. */
    static double tidy(double degrees) {
        double turned = degrees % 360;
        if (turned >= 180) {
            turned -= 360;
        } else if (turned < -180) {
            turned += 360;
        }
        double rounded = Math.round(turned * 100) / 100.0;
        return rounded >= 180 ? rounded - 360 : rounded + 0.0;
    }
}
