package com.mahghuuuls.agenttesttoolkit.tour;

/** One place of a tour: where the player's feet go, where they look, and the label of the picture. */
public final class TourPlace {

    private final String label;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    public TourPlace(String label, double x, double y, double z, float yaw, float pitch) {
        this.label = label;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    /** The picture's whole label, the tour's own label included. */
    public String getLabel() {
        return label;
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
}
