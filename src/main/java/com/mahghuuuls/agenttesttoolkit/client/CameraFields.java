package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The fields of a camera read, from plain values: one owner of their names and number formats,
 * shared by the client's {@code CAMERA} record and its report to the server. Pure, so the fields
 * a report carries are tested against the report's allow-list and field limit without a game.
 */
public final class CameraFields {

    /** {@code viewEntity} when the camera follows the player itself. */
    public static final String SELF = "self";
    /** {@code viewEntity} when the game has no view entity. */
    public static final String NONE = "none";

    private CameraFields() {
    }

    /**
     * What the camera shows, before the crosshair target.
     *
     * @param thirdPersonView the game's view setting: 0 first person, 1 back, 2 front
     * @param viewEntity      {@link #SELF}, {@link #NONE}, or the spectated entity's type
     * @param viewEntityUuid  the spectated entity's UUID; null for {@link #SELF} and {@link #NONE}
     * @param eye             the view entity's eye position, x y z
     * @param camera          where the last frame was drawn from, x y z
     */
    public static Map<String, String> view(int dimension, int thirdPersonView, String viewEntity, String viewEntityUuid,
                                           double[] eye, double[] camera, float yaw, float pitch, float fov,
                                           boolean guiHidden) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("dimension", String.valueOf(dimension));
        fields.put("view", thirdPersonView >= 0 && thirdPersonView < InputOptions.VIEWS.size()
                ? InputOptions.VIEWS.get(thirdPersonView) : String.valueOf(thirdPersonView));
        fields.put("viewEntity", viewEntity);
        if (viewEntityUuid != null) {
            fields.put("viewEntityUuid", viewEntityUuid);
        }
        putPosition(fields, "eye", eye);
        putPosition(fields, "camera", camera);
        fields.put("yaw", angle(yaw));
        fields.put("pitch", angle(pitch));
        fields.put("fov", angle(fov));
        fields.put("guiHidden", String.valueOf(guiHidden));
        return fields;
    }

    /**
     * The point the crosshair's trace hit and its distance from the eye, after the target's own
     * fields. Nothing for a miss, which has no point.
     */
    public static void hit(Map<String, String> fields, double[] eye, double[] hit) {
        putPosition(fields, "hit", hit);
        double dx = hit[0] - eye[0];
        double dy = hit[1] - eye[1];
        double dz = hit[2] - eye[2];
        fields.put("distance", position(Math.sqrt(dx * dx + dy * dy + dz * dz)));
    }

    private static void putPosition(Map<String, String> fields, String prefix, double[] at) {
        fields.put(prefix + "X", position(at[0]));
        fields.put(prefix + "Y", position(at[1]));
        fields.put(prefix + "Z", position(at[2]));
    }

    /** A position to the thousandth of a block, whatever the machine's language. */
    public static String position(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    /** An angle in degrees, two decimals, as the turn steps write theirs. */
    public static String angle(double degrees) {
        return String.format(Locale.ROOT, "%.2f", degrees);
    }
}
