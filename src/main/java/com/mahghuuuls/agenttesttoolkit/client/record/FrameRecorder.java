package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.Display;

import java.util.function.IntSupplier;

/**
 * Measures how long each frame takes and writes one {@code FRAME_TIME} record at its end; a line
 * for every frame would itself slow the frames it measures. The record also says what makes
 * frames slow or even without any mod: the frame limit, vertical sync, a window without focus, a
 * pause, and the toolkit's own pictures.
 */
final class FrameRecorder implements Recorder {

    private final IntSupplier picturesSaved;
    private final FrameTimes times = new FrameTimes();
    private Lines lines;
    private int picturesBefore;
    private boolean focused;
    private boolean unfocused;
    private boolean paused;

    FrameRecorder(IntSupplier picturesSaved) {
        this.picturesSaved = picturesSaved;
    }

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
        this.lines = recording;
        this.picturesBefore = picturesSaved.getAsInt();
    }

    /** First of all listeners, so their own work at a frame's start counts to that frame. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onFrameStart(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        times.frameStart(System.nanoTime());
        if (Display.isActive()) {
            focused = true;
        } else {
            unfocused = true;
        }
        paused |= Minecraft.getMinecraft().isGamePaused();
    }

    @Override
    public void tickEnd(Minecraft mc) {
        // Nothing is written while it runs.
    }

    @Override
    public void finish(Minecraft mc) {
        LogRecord record = lines.next(EventType.FRAME_TIME);
        if (record == null) {
            return;
        }
        record.add("frames", times.count()).addDecimal("seconds", times.totalSeconds());
        if (times.count() > 0) {
            record.addDecimal("minMs", times.percentileMillis(0))
                    .addDecimal("avgMs", times.averageMillis())
                    .addDecimal("maxMs", times.percentileMillis(100))
                    .addDecimal("p99Ms", times.percentileMillis(99))
                    .add("over50Ms", times.over(50))
                    .add("over100Ms", times.over(100))
                    .add("focus", focused && unfocused ? "changed" : String.valueOf(focused));
        }
        int limit = mc.gameSettings.limitFramerate;
        record.add("fpsLimit", limit >= GameSettings.Options.FRAMERATE_LIMIT.getValueMax()
                        ? "none" : String.valueOf(limit))
                .add("vsync", mc.gameSettings.enableVsync)
                .add("paused", paused)
                .add("pictures", picturesSaved.getAsInt() - picturesBefore);
        ToolkitLog.write(record);
    }
}
