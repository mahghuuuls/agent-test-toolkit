package com.mahghuuuls.agenttesttoolkit.wait;

import java.util.Locale;

/**
 * Whether the server sees what a client reported doing: a turn's end rotation, or the selected
 * hotbar slot.
 *
 * <p>Pure, so the comparison is tested without a game. A yaw is compared modulo 360, since the
 * server and the client may hold the same direction as different numbers (450 and 90), and both
 * angles may differ by {@link #TOLERANCE_DEGREES}, since the client reports them to two decimals
 * and sends them as floats.
 */
public final class ServerSeenDecision {

    /** The server did not see the client's result in time. */
    public static final String KEY_SERVER_MISMATCH = "devtool.client.serverMismatch";
    /** How far the server's yaw or pitch may be from the client's and still count as the same. */
    public static final double TOLERANCE_DEGREES = 0.5;

    private ServerSeenDecision() {
    }

    /** The signed difference {@code a - b} of two yaws, brought into -180 (inclusive) to 180. */
    public static double yawDifference(double a, double b) {
        double difference = (a - b) % 360.0;
        if (difference >= 180.0) {
            difference -= 360.0;
        } else if (difference < -180.0) {
            difference += 360.0;
        }
        return difference;
    }

    /** Whether the server's rotation is the client's, within the tolerance; the yaw modulo 360. */
    public static boolean rotationSeen(double clientYaw, double clientPitch, double serverYaw, double serverPitch) {
        return Math.abs(yawDifference(serverYaw, clientYaw)) <= TOLERANCE_DEGREES
                && Math.abs(serverPitch - clientPitch) <= TOLERANCE_DEGREES;
    }

    /** Whether the server's held slot is the selected one. */
    public static boolean slotSeen(int selected, int serverSlot) {
        return selected == serverSlot;
    }

    /** An angle the client reported, or null when it reported none or one that is not a number. */
    public static Double angle(String reported) {
        if (reported == null || reported.isEmpty()) {
            return null;
        }
        try {
            double value = Double.parseDouble(reported);
            return Double.isNaN(value) || Double.isInfinite(value) ? null : Double.valueOf(value);
        } catch (NumberFormatException unreadable) {
            return null;
        }
    }

    /** An angle as the records write one: two decimals. */
    public static String format(double degrees) {
        return String.format(Locale.ROOT, "%.2f", degrees);
    }

    /** The mismatch of a turn, the client's values beside the server's; {@code none} for a value the client did not report. */
    public static String rotationDetail(Double clientYaw, Double clientPitch, double serverYaw, double serverPitch) {
        return "clientYaw=" + (clientYaw == null ? "none" : format(clientYaw.doubleValue()))
                + " clientPitch=" + (clientPitch == null ? "none" : format(clientPitch.doubleValue()))
                + " serverYaw=" + format(serverYaw) + " serverPitch=" + format(serverPitch);
    }

    /** The mismatch of a selection, the selected slot beside the server's. */
    public static String slotDetail(int selected, int serverSlot) {
        return "slot=" + selected + " serverSlot=" + serverSlot;
    }
}
