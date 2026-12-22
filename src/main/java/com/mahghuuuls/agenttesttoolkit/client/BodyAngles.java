package com.mahghuuuls.agenttesttoolkit.client;

import net.minecraft.util.math.MathHelper;

/**
 * The directions a player's body is drawn in. The game draws the body apart from the head and
 * turns it back only when the two are too far apart, so a body within that distance stays where
 * it is put until the player walks or swings.
 */
final class BodyAngles {

    /** The farthest the game leaves a standing body from where the player looks. */
    static final float MAX_FROM_HEAD = 50.0F;
    /** The farthest it draws the body of a rider from the head. */
    private static final float MAX_RIDER = 85.0F;

    private BodyAngles() {
    }

    /** Whether the game would turn a body in this direction back. */
    static boolean tooFar(float headYaw, double bodyYaw) {
        return Math.abs(MathHelper.wrapDegrees(headYaw - (float) bodyYaw)) > MAX_FROM_HEAD;
    }

    /**
     * The same direction written beside the head's, which counts on past a full turn: the game
     * draws between the last tick's direction and this one, so both must be on the same turn.
     */
    static float beside(float headYaw, double bodyYaw) {
        return headYaw - MathHelper.wrapDegrees(headYaw - (float) bodyYaw);
    }

    /** A direction between two ticks, the short way round. */
    static float between(float before, float now, float partialTicks) {
        return before + partialTicks * MathHelper.wrapDegrees(now - before);
    }

    /** The body of a player sitting on a living mount, which the renderer turns with the mount up to a limit. */
    static float onMount(float mountYaw, float headYaw) {
        float apart = MathHelper.clamp(MathHelper.wrapDegrees(headYaw - mountYaw), -MAX_RIDER, MAX_RIDER);
        float body = headYaw - apart;
        return apart * apart > MAX_FROM_HEAD * MAX_FROM_HEAD ? body + apart * 0.2F : body;
    }
}
