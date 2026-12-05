package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.GuiIngameForge;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Records Forge's HUD column heights, {@code GuiIngameForge.left_height} and {@code right_height},
 * at each HUD element's start and end, while on: with {@code client.hudHeights}, or after
 * {@code client hud on} until {@code hud off} or the game closes. A HUD mod places its own bars
 * by these heights, so the record shows where a bar would go and what moved it.
 *
 * <p>Heard last and also when cancelled: the heights are read after every other listener has
 * acted, and a cancelled start is where an element's own raise of the heights is skipped, which
 * is what a mod that replaces an element needs to see. Only a change for an element and phase is
 * written, capped by {@link HudHeightFilter}.
 *
 * <p>Client thread only. While off, each event looks only at the switch and the configuration's
 * flag: no height is read and nothing is allocated.
 */
public final class HudHeights {

    private final HudHeightFilter filter = new HudHeightFilter();
    /** What {@code client hud on|off} set until the game closes; null leaves it to the configuration. */
    private Boolean switched;
    /** Whether the last reading found it on, so a recording that starts states the heights as they are. */
    private boolean wasOn;

    /** Whether the heights are recorded now. */
    public boolean isOn() {
        return switched != null ? switched.booleanValue() : ToolkitConfigLoader.get().isClientHudHeights();
    }

    /**
     * {@code client hud on|off}: recorded from now until the game closes or the other word.
     *
     * @return whether it was on before
     */
    public boolean set(boolean on) {
        boolean was = isOn();
        switched = Boolean.valueOf(on);
        if (on && !was) {
            filter.reset();
        }
        return was;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onElementStart(RenderGameOverlayEvent.Pre event) {
        read(event, false, event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onElementEnd(RenderGameOverlayEvent.Post event) {
        read(event, true, false);
    }

    private void read(RenderGameOverlayEvent event, boolean post, boolean cancelled) {
        if (!isOn()) {
            wasOn = false;
            return;
        }
        if (!wasOn) {
            // Turned on by the configuration or a reload since the last frame: start from the heights as they are.
            filter.reset();
            wasOn = true;
        }
        int left = GuiIngameForge.left_height;
        int right = GuiIngameForge.right_height;
        String element = event.getType().name();
        int suppressed = filter.offer(element, post, left, right, System.nanoTime() / 1000000L);
        if (suppressed == HudHeightFilter.SKIP) {
            return;
        }
        LogRecord record = LogRecord.of(EventType.HUD_HEIGHT)
                .add("side", "CLIENT")
                .add("element", element)
                .add("phase", post ? "post" : "pre")
                .add("left", left)
                .add("right", right)
                .add("scaledWidth", event.getResolution().getScaledWidth())
                .add("scaledHeight", event.getResolution().getScaledHeight());
        if (cancelled) {
            record.add("cancelled", true);
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != null) {
            record.add("clientTick", mc.world.getTotalWorldTime());
        }
        if (suppressed > 0) {
            record.add("suppressed", suppressed);
        }
        ToolkitLog.write(record);
    }
}
