package com.mahghuuuls.agenttesttoolkit.client.record;

import com.mahghuuuls.agenttesttoolkit.client.KeyBindings;
import com.mahghuuuls.agenttesttoolkit.client.PlayerInput;
import com.mahghuuuls.agenttesttoolkit.client.ToolkitEvents;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes what a person's hands did: one {@code INPUT_TRACE} line for each tick with key or mouse
 * events, and {@code INPUT_CLICK} with the target of each press of the attack or use binding.
 *
 * <p>Listens to the events Forge posts as the game reads its input, first of all listeners and
 * also to cancelled ones, so it sees what the hand did whatever a mod makes of it. A typed
 * character is never read here, and a key's name reaches a record only through {@link KeyNaming}.
 */
final class InputRecorder implements Recorder, ToolkitEvents.Direct {

    /** The game stores a binding on a mouse button this far below zero. */
    private static final int MOUSE_KEY_OFFSET = 100;

    private final KeyNaming naming = new KeyNaming();
    private final InputLine line = new InputLine();
    /** The binding each key or button went down on: at its release the game's lookup may say another. */
    private final Map<Integer, String> downOn = new HashMap<Integer, String>();
    /**
     * The clicks made on a key and not yet written: attack or use may sit on a letter, and whether
     * that press may be named is known only when the tick ends.
     */
    private final List<KeyClick> keyClicks = new ArrayList<KeyClick>();
    private EventClock clock;
    private Lines lines;
    private boolean screenBefore;
    private int frames;
    private float yawBefore;
    private float pitchBefore;

    private static final class KeyClick {
        final LogRecord record;
        /** Which of the tick's keys made it, as the line counts them. */
        final int key;

        KeyClick(LogRecord record, int key) {
            this.record = record;
            this.key = key;
        }
    }

    @Override
    public String refusal(Minecraft mc) {
        return null;
    }

    @Override
    public boolean tellsPlayer() {
        return true;
    }

    @Override
    public int linesPerTick() {
        return 64;
    }

    @Override
    public void begin(Minecraft mc, Lines recording) {
        lines = recording;
        clock = new EventClock(System.nanoTime());
        screenBefore = mc.currentScreen != null;
        yawBefore = mc.player.rotationYaw;
        pitchBefore = mc.player.rotationPitch;
        ToolkitEvents.listen(this);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onWorldMouse(MouseEvent event) {
        mouse(Minecraft.getMinecraft().currentScreen != null);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onScreenMouse(GuiScreenEvent.MouseInputEvent.Pre event) {
        mouse(true);
    }

    /** Posted after the game set the key's binding, and before it acts on any press of the tick. */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onWorldKey(InputEvent.KeyInputEvent event) {
        if (ToolkitEvents.isSending()) {
            // Of a binding without a key: told by its name already, and the keyboard's last event is another key's.
            return;
        }
        boolean screen = Minecraft.getMinecraft().currentScreen != null;
        if (screen) {
            line.screenSeen();
        }
        key(Keyboard.getEventKey(), Keyboard.getEventKeyState(), Keyboard.getEventNanoseconds(), false, !screen);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onScreenKey(GuiScreenEvent.KeyboardInputEvent.Pre event) {
        key(Keyboard.getEventKey(), Keyboard.getEventKeyState(), Keyboard.getEventNanoseconds(), true, false);
    }

    /** A step that presses a binding itself makes no input event, so it is taken from the toolkit. */
    @Override
    public void pressed(int keyCode, boolean down) {
        long now = System.nanoTime();
        double millis = clock.millis(now, true, now);
        boolean screen = Minecraft.getMinecraft().currentScreen != null;
        String binding = binding(keyCode, down);
        if (keyCode < 0) {
            line.button(keyCode + MOUSE_KEY_OFFSET, down, binding, now, true, millis, screen);
        } else {
            line.key(keyCode, keyName(keyCode), down, binding, now, true, millis, screen);
        }
        if (down && !screen) {
            click(keyCode, true);
        }
    }

    @Override
    public void pressedWithoutKey(String binding, boolean down) {
        long now = System.nanoTime();
        line.key(0, keyName(0), down, binding, now, true, clock.millis(now, true, now),
                Minecraft.getMinecraft().currentScreen != null);
    }

    private void key(int keyCode, boolean down, long stamp, boolean inScreen, boolean acts) {
        boolean own = ToolkitEvents.isOwn(stamp);
        line.key(keyCode, keyName(keyCode), down, binding(keyCode, down), stamp, own,
                clock.millis(stamp, own, System.nanoTime()), inScreen);
        if (down && acts) {
            click(keyCode, own);
        }
    }

    private void mouse(boolean inScreen) {
        long stamp = Mouse.getEventNanoseconds();
        boolean own = ToolkitEvents.isOwn(stamp);
        double millis = clock.millis(stamp, own, System.nanoTime());
        int dx = Mouse.getEventDX();
        int dy = Mouse.getEventDY();
        if (dx != 0 || dy != 0) {
            line.move(dx, dy, stamp, own, millis, inScreen);
        }
        int button = Mouse.getEventButton();
        if (button >= 0) {
            boolean down = Mouse.getEventButtonState();
            int keyCode = button - MOUSE_KEY_OFFSET;
            line.button(button, down, binding(keyCode, down), stamp, own, millis, inScreen);
            if (down && !inScreen) {
                click(keyCode, own);
            }
        }
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            line.wheel(wheel, stamp, own, millis, inScreen);
        }
    }

    private static String keyName(int keyCode) {
        String name = keyCode > 0 && keyCode < Keyboard.KEYBOARD_SIZE ? Keyboard.getKeyName(keyCode) : null;
        return name == null ? "key" + keyCode : name;
    }

    private String binding(int keyCode, boolean down) {
        if (keyCode == 0) {
            return "";
        }
        String known = down ? null : downOn.remove(keyCode);
        if (known != null) {
            return known;
        }
        String now = KeyBindings.boundTo(keyCode);
        if (down) {
            downOn.put(keyCode, now);
        }
        return now;
    }

    /** What the crosshair was on as the press was read, which the game has not acted on yet. */
    private void click(int keyCode, boolean own) {
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding[] clicks = {mc.gameSettings.keyBindAttack, mc.gameSettings.keyBindUseItem};
        for (KeyBinding binding : clicks) {
            if (mc.player == null || !binding.isActiveAndMatches(keyCode)) {
                continue;
            }
            LogRecord record = lines.next(EventType.INPUT_CLICK);
            if (record == null) {
                return;
            }
            record.add("binding", binding.getKeyDescription());
            Map<String, String> target = new LinkedHashMap<String, String>();
            try {
                PlayerInput.describeTarget(mc, mc.objectMouseOver, target);
            } catch (RuntimeException unreadable) {
                // A modded block or entity that throws: the recording must not end the game.
                target.put("target", "unreadable");
            }
            for (Map.Entry<String, String> field : target.entrySet()) {
                record.add(field.getKey(), field.getValue());
            }
            ItemStack held = mc.player.getHeldItemMainhand();
            ResourceLocation item = held.isEmpty() ? null : held.getItem().getRegistryName();
            record.add("heldSlot", mc.player.inventory.currentItem)
                    .add("item", held.isEmpty() ? "empty" : String.valueOf(item));
            if (own) {
                record.add("toolkit", true);
            }
            if (keyCode < 0 || own) {
                ToolkitLog.write(record);
            } else {
                keyClicks.add(new KeyClick(record, line.lastKey()));
            }
        }
    }

    @SubscribeEvent
    public void onFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            frames++;
        }
    }

    @Override
    public void tickEnd(Minecraft mc) {
        boolean screen = mc.currentScreen != null;
        if (!line.isEmpty()) {
            write(mc, screen);
        }
        screenBefore = screen;
    }

    private void write(Minecraft mc, boolean screen) {
        InputLine.Text text = line.end(naming, screenBefore, screen);
        for (KeyClick click : keyClicks) {
            // The click would say which key it was, so it follows the key's own name.
            if (text.keyNamed[click.key]) {
                ToolkitLog.write(click.record);
            } else {
                lines.takeBack();
            }
        }
        keyClicks.clear();
        LogRecord record = lines.next(EventType.INPUT_TRACE);
        if (record == null) {
            return;
        }
        lines.omit(text.omitted);
        float yaw = mc.player.rotationYaw;
        float pitch = mc.player.rotationPitch;
        record.add("events", text.events).add("order", text.order).add("frames", frames)
                .addDecimal("yaw", yaw).addDecimal("pitch", pitch)
                .addDecimal("turnYaw", yaw - yawBefore).addDecimal("turnPitch", pitch - pitchBefore);
        if (text.omitted > 0) {
            record.add("omitted", text.omitted);
        }
        ToolkitLog.write(record);
        frames = 0;
        yawBefore = yaw;
        pitchBefore = pitch;
    }

    @Override
    public void finish(Minecraft mc) {
        ToolkitEvents.listen(null);
        if (mc.player != null && mc.world != null) {
            if (!line.isEmpty()) {
                write(mc, mc.currentScreen != null);
            }
            return;
        }
        // Nothing of this tick is written any more, so the count tells nothing about a key.
        for (int i = 0; i < keyClicks.size(); i++) {
            lines.takeBack();
        }
        lines.omit(keyClicks.size());
    }
}
