package com.mahghuuuls.agenttesttoolkit.client.mouse;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MouseHelper;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

import java.util.function.LongPredicate;

/**
 * The game's mouse helper for a client that leaves the person's mouse alone.
 *
 * <p>The game takes the mouse, and moves it to the middle of its window at every screen that
 * opens, only through its one mouse helper (on macOS its renderer also does so by itself when
 * the pointer leaves the window, which this class cannot stop). This one takes nothing when the game asks and never
 * moves the mouse. A person's click inside the window takes it, by {@link MousePolicy}, so a test
 * game can still be played by hand. The game's own focus is not touched, so held attacks, keys and
 * every other part of the game that goes by the focus work as they do with the vanilla helper.
 *
 * <p>Installed only when the client's configuration asks it: without that, none of this runs.
 * Client thread only.
 */
public final class FreeMouseHelper extends MouseHelper {

    private final MousePolicy policy = new MousePolicy();
    /** Whether the event with this time stamp is one the toolkit queued. */
    private final LongPredicate ownEvent;
    private boolean replacedSaid;

    private FreeMouseHelper(LongPredicate ownEvent) {
        this.ownEvent = ownEvent;
    }

    /**
     * Puts this helper in the vanilla one's place, and says so in the log. A helper another mod
     * put there first is left: replacing it would break that mod, and the record tells why the
     * game still takes the mouse.
     *
     * @param ownEvent whether a mouse event's time stamp is one the toolkit gave out
     */
    public static void install(Minecraft mc, LongPredicate ownEvent) {
        if (mc.mouseHelper != null && mc.mouseHelper.getClass() != MouseHelper.class) {
            record("notInstalled", mc.mouseHelper);
            return;
        }
        FreeMouseHelper helper = new FreeMouseHelper(ownEvent);
        mc.mouseHelper = helper;
        MinecraftForge.EVENT_BUS.register(helper);
        record("installed", null);
    }

    /**
     * Whether the game holds the mouse now. Also true for a game that took it from behind another
     * window, which hides the mouse of a person who works there. Stays true while a person who
     * played is in another window, where the operating system has freed the mouse.
     */
    public static boolean isMouseHeld() {
        return Mouse.isGrabbed();
    }

    /** The game wants the mouse, as at each start of play. Only a person's click gives it. */
    @Override
    public void grabMouseCursor() {
        deltaX = 0;
        deltaY = 0;
    }

    /** The game gives the mouse up, as when a screen opens; vanilla would move it to the middle here. */
    @Override
    public void ungrabMouseCursor() {
        if (policy.giveBack(Display.isActive())) {
            Mouse.setGrabbed(false);
        }
    }

    @Override
    public void mouseXYChange() {
        super.mouseXYChange();
        if (!policy.turnsPlayer()) {
            // Read above all the same, so the movement of a free mouse is not kept by the library
            // and does not turn the player later.
            deltaX = 0;
            deltaY = 0;
        }
    }

    /** Before any mod can cancel the click: a person who clicks in the window wants to play. */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onMouse(MouseEvent event) {
        if (event.getButton() < 0 || !event.isButtonstate()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        policy.inPlace(mc.mouseHelper == this);
        if (policy.click(ownEvent.test(Mouse.getEventNanoseconds()), mc.world != null && mc.player != null,
                mc.currentScreen != null, Display.isActive(), Mouse.isGrabbed())) {
            super.grabMouseCursor();
            // Forge's fml.noGrab makes the vanilla call do nothing, so the library is asked.
            policy.taken(Mouse.isGrabbed());
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        policy.inPlace(mc.mouseHelper == this);
        if (policy.tick(mc.world != null && mc.player != null, mc.currentScreen != null, Display.isActive())) {
            Mouse.setGrabbed(false);
        }
        if (mc.mouseHelper != this && !replacedSaid) {
            replacedSaid = true;
            record("replaced", mc.mouseHelper);
        }
    }

    private static void record(String action, MouseHelper by) {
        ToolkitLog.write(LogRecord.of(EventType.MOUSE_POLICY)
                .add("side", "CLIENT")
                .add("action", action)
                .add("by", by == null ? null : by.getClass().getName()));
    }
}
