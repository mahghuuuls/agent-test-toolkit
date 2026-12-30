package com.mahghuuuls.agenttesttoolkit.client.look;

import com.mahghuuuls.agenttesttoolkit.client.CameraFields;
import com.mahghuuuls.agenttesttoolkit.client.ScreenshotTaker;
import com.mahghuuuls.agenttesttoolkit.client.ToolkitEvents;
import com.mahghuuuls.agenttesttoolkit.client.picture.EyesInBlock;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfig;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.InputOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

/**
 * The "look at this" key: a person who sees something wrong presses it, and the log says exactly where,
 * with a picture. All of it happens on this client, so it needs no session, no agent and nothing on the
 * server.
 */
public final class LookMarks {

    static final String KEY_NAME = "key.agenttesttoolkit.look";
    private static final String KEY_CATEGORY = "key.categories.agenttesttoolkit";
    private static final String REASON_LEFT = "disconnected";
    private static final int CHECK_TICKS = 20;

    private final ScreenshotTaker screenshots;
    /** Without a key of its own, so it takes none that a mod or a pack already uses. */
    private final KeyBinding key = new KeyBinding(KEY_NAME, KeyConflictContext.IN_GAME, Keyboard.KEY_NONE, KEY_CATEGORY);
    private final ShortLine line = new ShortLine();
    /** What the log last said of the key beside the Controls entry. */
    private String said = LookKey.choose(1, LookKey.NONE, false, name -> 0, code -> null).toString();
    private boolean pressed;
    private int ticks;
    private int number;

    public LookMarks(ScreenshotTaker screenshots) {
        this.screenshots = screenshots;
    }

    /** Once, at mod start. */
    public void start() {
        ClientRegistry.registerKeyBinding(key);
    }

    private LookKey besideControls() {
        ToolkitConfig config = ToolkitConfigLoader.get();
        return LookKey.choose(key.getKeyCode(), config.getClientLookKey(), config.isClientRequestChannel(),
                Keyboard::getKeyIndex, this::userOf);
    }

    private String userOf(int code) {
        for (KeyBinding other : Minecraft.getMinecraft().gameSettings.keyBindings) {
            if (other != key && other.getKeyCode() == code) {
                return other.getKeyDescription();
            }
        }
        return null;
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent event) {
        // The toolkit posts the event too, with no key behind it: the library would name the last real one.
        if (!ToolkitEvents.isSending() && Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent() && Keyboard.getEventKey() != LookKey.NO_KEY
                && Minecraft.getMinecraft().currentScreen == null
                && Keyboard.getEventKey() == besideControls().code) {
            pressed = true;
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        while (key.isPressed()) {
            pressed = true;
        }
        boolean mark = pressed && mc.world != null && mc.player != null && mc.currentScreen == null;
        pressed = false;
        if (mc.world != null && ticks++ % CHECK_TICKS == 0) {
            sayKey();
        }
        if (mark) {
            mark();
        }
    }

    /** One line whenever the key beside the Controls entry is another one, or is refused. */
    private void sayKey() {
        LookKey now = besideControls();
        if (now.toString().equals(said)) {
            return;
        }
        said = now.toString();
        ToolkitLog.write(LogRecord.of(EventType.CLIENT_OPTION).add("side", "CLIENT").add("option", "lookKey")
                .add("value", now.code == LookKey.NO_KEY ? LookKey.NONE : now.name).add("by", "config")
                .add("reason", now.reason).add("asked", now.reason == null ? null : now.name).add("usedBy", now.usedBy));
    }

    private void mark() {
        final int mine = ++number;
        ScreenshotRequest request = new ScreenshotRequest("look_" + mine, 0, System.currentTimeMillis(),
                HideSet.canonical("hud,toasts"));
        screenshots.takeLocal(request, new ScreenshotTaker.Taken() {
            private EyesInBlock.Seen eyes;

            @Override
            public void seen(EyesInBlock.Seen seen) {
                eyes = seen;
            }

            @Override
            public void taken(boolean saved, String file, String reason) {
                write(mine, saved, file, reason, eyes);
            }
        });
    }

    /** In the frame of the picture, so the block is the one in the middle of it. */
    private void write(int mine, boolean saved, String file, String reason, EyesInBlock.Seen eyes) {
        Minecraft mc = Minecraft.getMinecraft();
        Entity viewer = mc.getRenderViewEntity() == null ? mc.player : mc.getRenderViewEntity();
        boolean there = mc.world != null && viewer != null;
        boolean good = saved && there;
        LogRecord record = LogRecord.of(EventType.LOOK).add("side", "CLIENT").add("action", good ? "saved" : "failed")
                .add("number", mine).add("reason", good ? null : there ? reason : REASON_LEFT).add("file", file);
        if (there) {
            describe(mc, viewer, record);
            describeBlock(mc, viewer, record);
        }
        if (eyes != null) {
            record.add("eyesInBlock", eyes.getBlock()).add("viewCovered", eyes.isCovered());
        }
        ToolkitLog.write(record);
        line.show(good ? I18n.format("agenttesttoolkit.look.saved", mine) : I18n.format("agenttesttoolkit.look.failed", mine, reason), !good);
    }

    private static void describe(Minecraft mc, Entity viewer, LogRecord record) {
        float partial = mc.getRenderPartialTicks();
        Vec3d eyes = viewer.getPositionEyes(partial);
        int view = mc.gameSettings.thirdPersonView;
        record.add("dimension", mc.world.provider.getDimension());
        place(record, "pos", new Vec3d(eyes.x, eyes.y - viewer.getEyeHeight(), eyes.z));
        record.add("yaw", CameraFields.angle(viewer.rotationYaw)).add("pitch", CameraFields.angle(viewer.rotationPitch));
        place(record, "eye", eyes);
        record.add("view", view >= 0 && view < InputOptions.VIEWS.size() ? InputOptions.VIEWS.get(view)
                : String.valueOf(view));
    }

    /** The state as the world stores it, as {@code inspect block} names it. */
    private static void describeBlock(Minecraft mc, Entity viewer, LogRecord record) {
        float partial = mc.getRenderPartialTicks();
        Vec3d eyes = viewer.getPositionEyes(partial);
        RayTraceResult hit;
        try {
            hit = FarLook.from(mc.world, eyes, viewer.getLook(partial));
        } catch (RuntimeException broken) {
            // A modded block's shape may throw: the mark still has its place and its picture.
            record.add("block", "failed:" + broken.getClass().getSimpleName());
            return;
        }
        if (hit == null) {
            record.add("block", "none");
            return;
        }
        BlockPos at = hit.getBlockPos();
        IBlockState state = mc.world.getBlockState(at);
        record.add("block", String.valueOf(state.getBlock().getRegistryName()))
                .addBlockPos("block", at.getX(), at.getY(), at.getZ())
                .add("blockState", state.toString())
                .add("face", hit.sideHit.getName())
                .add("distance", CameraFields.position(hit.hitVec.distanceTo(eyes)));
    }

    private static void place(LogRecord record, String prefix, Vec3d at) {
        record.add(prefix + "X", CameraFields.position(at.x)).add(prefix + "Y", CameraFields.position(at.y))
                .add(prefix + "Z", CameraFields.position(at.z));
    }

    /** After every other listener, the picture taker among them, so the line is in no picture. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            line.draw(Minecraft.getMinecraft());
        }
    }
}
