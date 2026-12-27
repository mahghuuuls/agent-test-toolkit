package com.mahghuuuls.agenttesttoolkit.hold;

/**
 * Whether a held player is where the hold keeps them: in place, drifted (put back), or moved away
 * by something else (the hold ends).
 *
 * <p>A drift is more than {@link #DRIFT_BLOCKS} from the target, or a view more than
 * {@link #VIEW_DEGREES} off. A teleport is sent only then, never every tick: each teleport makes
 * the server ignore the client's moves until the client confirms it, and on a delayed connection
 * a teleport every tick would keep that wait open for the whole hold. More than
 * {@link #MOVED_BLOCKS} away is not a drift but a move by something else, such as a {@code tp},
 * which the hold must not undo, unless the player only {@link #fell}.
 *
 * <p>Pure, so the thresholds are tested without a game.
 */
public final class HoldDrift {

    /** Below this distance, in blocks, the player is in place. */
    public static final double DRIFT_BLOCKS = 0.01D;
    /** Beyond this distance, in blocks, the player was moved away, and the hold ends. */
    public static final double MOVED_BLOCKS = 2.0D;
    /** Below this angle, in degrees, the view is unchanged; the game keeps angles as floats. */
    public static final double VIEW_DEGREES = 0.01D;
    /** How far the counted fall may stay behind the way down, in blocks: less than any move away. */
    static final double FALL_SLACK = 0.5D;

    /** Where the player stands against the hold. */
    public enum State {
        IN_PLACE, DRIFTED, MOVED
    }

    private HoldDrift() {
    }

    /**
     * @param target the held position and view: x, y, z, yaw, pitch
     * @param now    the player's position and view now, in the same order
     */
    public static State judge(double[] target, double[] now) {
        double dx = now[0] - target[0];
        double dy = now[1] - target[1];
        double dz = now[2] - target[2];
        double distanceSq = dx * dx + dy * dy + dz * dz;
        if (distanceSq > MOVED_BLOCKS * MOVED_BLOCKS) {
            return State.MOVED;
        }
        if (distanceSq > DRIFT_BLOCKS * DRIFT_BLOCKS) {
            return State.DRIFTED;
        }
        return angleOff(target[3], now[3]) > VIEW_DEGREES || angleOff(target[4], now[4]) > VIEW_DEGREES
                ? State.DRIFTED : State.IN_PLACE;
    }

    /**
     * Whether a player found {@link State#MOVED} only fell, by themselves, and belongs back.
     *
     * <p>A held player who does not fly falls a little all the time. When the server stands still
     * for a moment, their client goes on, and the next tick finds them many blocks below. Nothing
     * moved them when the server sent no teleport since the hold last had them. It may have sent
     * one all the same: it corrects a client that fell too far at once, to a place on the way down.
     * Then the fall it counted is as long as the way, which it is not after a teleport to there. In
     * water or lava it counts less, so there such a corrected fall is still taken for a move.
     *
     * @param teleported whether the server teleported the player since the hold last had them in
     *                   place, or this is not known
     * @param fallen     the fall distance counted since the last tick, in blocks
     */
    static boolean fell(double[] target, double[] now, boolean teleported, double fallen) {
        double dx = now[0] - target[0];
        double down = target[1] - now[1];
        double dz = now[2] - target[2];
        if (down <= 0.0D || dx * dx + dz * dz > MOVED_BLOCKS * MOVED_BLOCKS) {
            return false;
        }
        return !teleported || fallen >= down - FALL_SLACK;
    }

    /**
     * The smaller angle between two, in degrees. The client keeps its yaw unwrapped (450 is 90),
     * so a held view is compared on the circle, not as numbers.
     */
    static double angleOff(double a, double b) {
        double off = Math.abs(a - b) % 360.0D;
        return off > 180.0D ? 360.0D - off : off;
    }
}
