package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;

/**
 * Writes one {@code CAMERA_TRACE} line for each tick in which the world was drawn: the last
 * frame's camera twice, as mods left it in Forge's camera event, and as the world was really
 * drawn, where the game's own tilts (a hit, the walk, nausea) are in it too.
 */
final class CameraRecorder implements Recorder {

    private final FloatBuffer buffer = BufferUtils.createFloatBuffer(16);
    private final float[] matrix = new float[16];
    private Lines lines;
    private int frames;
    private boolean set;
    private double yaw;
    private double pitch;
    private double roll;
    private CameraAngles drawn;
    private double rollMin;
    private double rollMax;

    @Override
    public String refusal(Minecraft mc) {
        return null;
    }

    @Override
    public int linesPerTick() {
        return 1;
    }

    @Override
    public void begin(Minecraft mc, Lines recording) {
        lines = recording;
    }

    /** After every mod that moves the camera here. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCamera(EntityViewRenderEvent.CameraSetup event) {
        set = true;
        // The event's yaw is the camera's turn, half a circle on from where it looks.
        yaw = event.getYaw() - 180.0;
        pitch = CameraAngles.tidy(event.getPitch());
        roll = CameraAngles.tidy(event.getRoll());
    }

    /** Before other listeners, which may leave the matrix changed. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onWorldDrawn(RenderWorldLastEvent event) {
        if (!set) {
            return;
        }
        buffer.clear();
        GlStateManager.getFloat(GL11.GL_MODELVIEW_MATRIX, buffer);
        buffer.rewind();
        buffer.get(matrix);
        drawn = CameraAngles.of(matrix, yaw);
        rollMin = frames == 0 ? drawn.roll : Math.min(rollMin, drawn.roll);
        rollMax = frames == 0 ? drawn.roll : Math.max(rollMax, drawn.roll);
        frames++;
    }

    @Override
    public void tickEnd(Minecraft mc) {
        if (frames == 0) {
            return;
        }
        LogRecord record = lines.next(EventType.CAMERA_TRACE);
        if (record != null) {
            ToolkitLog.write(record.add("frames", frames)
                    .addDecimal("yaw", CameraAngles.tidy(yaw)).addDecimal("pitch", pitch).addDecimal("roll", roll)
                    .addDecimal("drawnYaw", drawn.yaw).addDecimal("drawnPitch", drawn.pitch)
                    .addDecimal("drawnRoll", drawn.roll)
                    .addDecimal("rollMin", rollMin).addDecimal("rollMax", rollMax));
        }
        frames = 0;
    }

    @Override
    public void finish(Minecraft mc) {
        // No summary.
    }
}
