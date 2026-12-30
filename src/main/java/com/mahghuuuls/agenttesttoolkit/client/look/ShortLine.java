package com.mahghuuuls.agenttesttoolkit.client.look;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * One short line for the person at the computer, above the hotbar. Drawn after the frame's pictures were
 * taken, so none of the toolkit's pictures has it, and also while the person hides the HUD.
 */
final class ShortLine {

    private static final int BACKGROUND = 0xC0101010;
    private static final int PAD = 3;
    private static final int ABOVE_BOTTOM = 72;
    private static final long SHOWN_MILLIS = 3000L;

    private String text;
    private boolean bad;
    private long until;

    void show(String line, boolean failure) {
        text = line;
        bad = failure;
        until = System.currentTimeMillis() + SHOWN_MILLIS;
    }

    /** At a frame's end, with the game's picture still the place that is drawn to. */
    void draw(Minecraft mc) {
        if (text == null) {
            return;
        }
        if (mc.world == null || System.currentTimeMillis() > until) {
            text = null;
            return;
        }
        ScaledResolution size = new ScaledResolution(mc);
        int width = mc.fontRenderer.getStringWidth(text);
        int x = (size.getScaledWidth() - width) / 2;
        int y = size.getScaledHeight() - ABOVE_BOTTOM;
        mc.entityRenderer.setupOverlayRendering();
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.disableDepth();
        Gui.drawRect(x - PAD, y - PAD, x + width + PAD, y + mc.fontRenderer.FONT_HEIGHT + PAD - 1, BACKGROUND);
        GlStateManager.enableBlend();
        mc.fontRenderer.drawStringWithShadow(text, x, y, bad ? 0xFF7070 : 0xFFFFFF);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableDepth();
    }
}
