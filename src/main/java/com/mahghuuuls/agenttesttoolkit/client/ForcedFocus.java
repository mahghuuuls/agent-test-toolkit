package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.opengl.Display;

/**
 * The test-only forced focus of {@code client focus gained force=true}: the game's own focus
 * ({@code inGameHasFocus}) set while its window has none, so a mod that reads its keys only while
 * the game has focus reacts to key steps in an unfocused window.
 *
 * <p>The one owner of the forced flag, and besides the {@code focus lost} step's own call to the
 * game, the only class that writes the game's focus field. The field is written directly, never
 * through the game's {@code setIngameFocus()}: that call does nothing without an active window,
 * and when it runs it grabs the mouse and resets every key binding, which would let go of the
 * toolkit's held keys. So a forced focus makes no call that grabs the mouse or touches the window.
 *
 * <p>When the game already has its focus nothing is forced and the field is left alone: the game
 * then holds the mouse, and only its own call may let it go.
 *
 * <p>The force ends at {@code focus lost}, when a screen is about to open (before the game opens
 * it, so the game finds no focus of the toolkit's to give up) or is found open, when the player
 * leaves the world, when something else already cleared the field, and at the tick the window
 * really becomes active, when the game is then given its focus if no screen is open: its own way,
 * or, while the toolkit holds the attack key, by leaving the field set, so the digging goes on.
 * The field is cleared directly only while the toolkit's own setting of it still stands. Each end
 * writes a {@code FOCUS} record. {@link ForcedFocusRule} decides the refusals and the ends.
 *
 * <p>Client thread only. Its events come through {@link PlayerInput}, which owns it.
 */
final class ForcedFocus {

    private boolean forced;

    /** Whether a forced focus is on, for the {@code forcedFocus} field of every input record. */
    boolean isForced() {
        return forced;
    }

    /**
     * Sets the game's focus without the window, does nothing when the game already has it, or
     * refuses. When the game already has its focus, it holds the mouse its own way, so the field
     * is left alone and no force begins: the step is answered {@code done} with
     * {@code gameFocus=true forcedFocus=false}.
     *
     * @param screenOpen a screen is open, or about to open from a step taken this tick
     * @return the refusal's reason, or null when the game has its focus now
     */
    String force(Minecraft mc, boolean screenOpen) {
        boolean worldOpen = mc.world != null && mc.player != null;
        boolean pauseOnLostFocus = mc.gameSettings.pauseOnLostFocus;
        switch (ForcedFocusRule.start(worldOpen, screenOpen, pauseOnLostFocus, mc.inGameHasFocus)) {
            case REFUSED:
                return ForcedFocusRule.refusal(worldOpen, screenOpen, pauseOnLostFocus);
            case ALREADY_FOCUSED:
                return null;
            default:
                mc.inGameHasFocus = true;
                forced = true;
                return null;
        }
    }

    /** {@code client focus lost}, before the step takes the game's focus its own way. */
    void focusLost(Minecraft mc) {
        end(mc, ForcedFocusRule.endReason(forced, ForcedFocusRule.Event.FOCUS_LOST, false, true, false,
                mc.inGameHasFocus, false), false);
    }

    /** A screen about to open, after every listener chose it and none cancelled it. */
    void screenOpening(Minecraft mc, GuiScreen opening) {
        end(mc, ForcedFocusRule.endReason(forced, ForcedFocusRule.Event.SCREEN_OPENING, opening != null,
                mc.world != null && mc.player != null, false, mc.inGameHasFocus, false), false);
    }

    /**
     * A client tick's start, before the game reads its input.
     *
     * @param attackHeld a toolkit hold has the attack key down, or puts it down in this tick
     */
    void tickStart(Minecraft mc, boolean attackHeld) {
        if (!forced) {
            return;
        }
        end(mc, ForcedFocusRule.endReason(true, ForcedFocusRule.Event.TICK, false,
                mc.world != null && mc.player != null, mc.currentScreen != null, mc.inGameHasFocus,
                Display.isActive()), attackHeld);
    }

    private void end(Minecraft mc, String reason, boolean attackHeld) {
        if (reason == null) {
            return;
        }
        ForcedFocusRule.Takeover takeover = ForcedFocusRule.takeover(reason, mc.currentScreen != null, attackHeld);
        if (takeover == ForcedFocusRule.Takeover.KEEP_DIGGING) {
            // Only the mouse is still missing. It is taken as the game's own call would take it.
            mc.mouseHelper.grabMouseCursor();
        } else if (ForcedFocusRule.clearsField(forced, mc.inGameHasFocus)) {
            // The toolkit set it without the mouse, so it is cleared the same way: the game's own
            // call would let go of a mouse it never took.
            mc.inGameHasFocus = false;
        }
        forced = false;
        ToolkitLog.write(LogRecord.of(EventType.FOCUS)
                .add("side", "CLIENT")
                .add("forced", false)
                .add("reason", reason));
        if (takeover == ForcedFocusRule.Takeover.GAME) {
            // The window is active now, so the game's own call does all that a click would; it
            // also grabs the mouse, unless the game leaves the mouse alone.
            mc.setIngameFocus();
        }
    }
}
