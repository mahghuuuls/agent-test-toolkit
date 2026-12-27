package com.mahghuuuls.agenttesttoolkit.hold;

import java.util.UUID;

/**
 * One player held at a position and view: what is held, for how long, and how it went.
 *
 * <p>The player is known by UUID only and looked up again each tick: a respawn makes a new player
 * object, and a reference kept here would go on reading the dead one.
 */
public final class Hold {

    private final UUID player;
    private final String playerName;
    private final int dimension;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private final int ticks;

    private int heldTicks;
    private int teleports;
    /** The server's count of the player's teleports when the hold last had them in place. */
    private int teleportCount = Holds.UNKNOWN_COUNT;
    /** Why the hold ended; null while it runs. */
    private String endReason;

    /**
     * A hold with no end of its own, for a step that keeps a player for as long as it works and
     * always lets them go. A line can never ask for one.
     */
    public static Hold untilReleased(UUID player, String playerName, int dimension, double x, double y, double z,
                                     float yaw, float pitch) {
        return new Hold(player, playerName, dimension, x, y, z, yaw, pitch, Integer.MAX_VALUE, Integer.MAX_VALUE);
    }

    /**
     * @param dimension the dimension the player is held in; leaving it ends the hold
     * @param ticks     how many server ticks to hold, 1 to {@link Holds#MAX_TICKS}
     */
    public Hold(UUID player, String playerName, int dimension, double x, double y, double z, float yaw, float pitch,
                int ticks) {
        this(player, playerName, dimension, x, y, z, yaw, pitch, ticks, Holds.MAX_TICKS);
    }

    private Hold(UUID player, String playerName, int dimension, double x, double y, double z, float yaw, float pitch,
                 int ticks, int most) {
        if (player == null) {
            throw new IllegalArgumentException("player must not be null");
        }
        if (ticks < 1 || ticks > most) {
            throw new IllegalArgumentException("ticks out of range: " + ticks);
        }
        this.player = player;
        this.playerName = playerName;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.ticks = ticks;
    }

    public UUID getPlayer() {
        return player;
    }

    public String getPlayerName() {
        return playerName;
    }

    public int getDimension() {
        return dimension;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    public float getYaw() {
        return yaw;
    }

    public float getPitch() {
        return pitch;
    }

    public int getTicks() {
        return ticks;
    }

    /** False for a hold that only its owner ends, which has no number of ticks to say. */
    boolean hasEnd() {
        return ticks != Integer.MAX_VALUE;
    }

    /** Tick ends the hold has run through. */
    public int getHeldTicks() {
        return heldTicks;
    }

    /** Teleports the hold sent: the first placement, then one for each drift. */
    public int getTeleports() {
        return teleports;
    }

    /** Why the hold ended, one of the {@code Holds.REASON_} words; null while it runs. */
    public String getEndReason() {
        return endReason;
    }

    public boolean isEnded() {
        return endReason != null;
    }

    /** The held position and view, in the order {@link HoldDrift#judge} reads them. */
    double[] target() {
        return new double[] {x, y, z, yaw, pitch};
    }

    void countTick() {
        heldTicks++;
    }

    void countTeleport() {
        teleports++;
    }

    /** Remembers the server's count of teleports while the player is in place. */
    void inPlaceAt(int count) {
        teleportCount = count;
    }

    /** Whether the server teleported the player since they were in place, or that is not known. */
    boolean teleportedSince(int count) {
        return count == Holds.UNKNOWN_COUNT || count != teleportCount;
    }

    void end(String reason) {
        if (endReason == null) {
            endReason = reason;
        }
    }
}
