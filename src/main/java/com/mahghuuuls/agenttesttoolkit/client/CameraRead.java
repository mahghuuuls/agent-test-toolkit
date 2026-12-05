package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

import java.util.Map;

/**
 * Reads where the player looks, without moving anything: the dimension, the view mode, the
 * entity the camera follows, its eyes, where the last frame was drawn from, the angles, the field
 * of view, whether the HUD is hidden, and the crosshair's target with the point its trace hit.
 *
 * <p>The crosshair is traced from the view entity's eyes, not from a third-person camera, which
 * sits behind or in front of them; both positions are given so a reader can tell them apart. The
 * camera position is the view entity's position in the last frame plus the camera's offset the
 * game kept from that frame, so it is a frame old. Nothing here writes to the game.
 *
 * <p>Client thread only, with a world open.
 */
final class CameraRead {

    private CameraRead() {
    }

    /** The read's fields, in the order the record and the report give them. */
    static Map<String, String> read(Minecraft mc) {
        Entity viewer = mc.getRenderViewEntity();
        String viewEntity;
        String viewEntityUuid = null;
        if (viewer == null) {
            viewEntity = CameraFields.NONE;
        } else if (viewer == mc.player) {
            viewEntity = CameraFields.SELF;
        } else {
            ResourceLocation type = EntityList.getKey(viewer);
            viewEntity = type == null ? viewer.getClass().getSimpleName() : type.toString();
            viewEntityUuid = viewer.getUniqueID().toString();
        }
        Entity eyes = viewer != null ? viewer : mc.player;
        Vec3d eyeAt = eyes.getPositionEyes(1.0F);
        double[] eye = {eyeAt.x, eyeAt.y, eyeAt.z};
        RenderManager frame = mc.getRenderManager();
        Vec3d offset = ActiveRenderInfo.getCameraPosition();
        double[] camera = {frame.viewerPosX + offset.x, frame.viewerPosY + offset.y, frame.viewerPosZ + offset.z};
        Map<String, String> fields = CameraFields.view(mc.world.provider.getDimension(), mc.gameSettings.thirdPersonView,
                viewEntity, viewEntityUuid, eye, camera, eyes.rotationYaw, eyes.rotationPitch,
                mc.gameSettings.fovSetting, mc.gameSettings.hideGUI);
        RayTraceResult hit = mc.objectMouseOver;
        PlayerInput.describeTarget(mc, hit, fields);
        if (hit != null && hit.typeOfHit != RayTraceResult.Type.MISS && hit.hitVec != null) {
            CameraFields.hit(fields, eye, new double[] {hit.hitVec.x, hit.hitVec.y, hit.hitVec.z});
        }
        return fields;
    }

    /** The client's {@code CAMERA} record of a read. */
    static void write(Map<String, String> fields, String screen, long requestTick) {
        LogRecord record = LogRecord.of(EventType.CAMERA).add("side", "CLIENT").add("screen", screen);
        for (Map.Entry<String, String> field : fields.entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
        ToolkitLog.write(record.add("requestTick", requestTick));
    }
}
