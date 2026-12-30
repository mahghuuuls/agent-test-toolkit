package com.mahghuuuls.agenttesttoolkit.walk;

/** One place of the owner's tour: where they are put, and what they are asked there. */
public final class WalkPlace {

    public static final int MAX_TEXT = 200;

    private final String name;
    private final String text;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    public WalkPlace(String name, String text, double x, double y, double z, float yaw, float pitch) {
        this.name = name;
        this.text = text;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    /** Whether a text fits a line of the panel and of the log: short, and without control characters. */
    public static boolean isText(String text) {
        return text != null && text.length() <= MAX_TEXT && text.chars().noneMatch(Character::isISOControl);
    }

    public String getName() {
        return name;
    }

    public String getText() {
        return text;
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
