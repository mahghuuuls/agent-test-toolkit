package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The {@code pose} step: the angles a player's model was drawn with, read right after the world
 * draws that player, while the model still holds them. The model is one object shared by all
 * players, so there is no other moment to read it. Listens to frames only while a step waits, and
 * writes nothing to the model.
 */
final class PoseReader {

    static final String REASON_NOT_DRAWN = "notDrawn";
    /** How long a step waits for a frame that draws the player. */
    static final int WAIT_TICKS = 20;

    private static final String[] VIEWS = {"first", "back", "front"};

    /** One step waiting for its frame. */
    private static final class Waiting {
        final Asked asked;
        /** Empty for this client's own player. */
        final String name;
        int ticks;

        Waiting(Asked asked, String name) {
            this.asked = asked;
            this.name = name;
        }

        boolean isFor(Minecraft mc, EntityPlayer player) {
            return name.isEmpty() ? player == mc.player : name.equalsIgnoreCase(player.getName());
        }
    }

    private final HeldInputs.Records records;
    private final List<Waiting> waiting = new ArrayList<Waiting>();
    /** Between a frame's start and the end of its world: a screen draws the player too, posed for itself. */
    private boolean worldDrawing;

    PoseReader(HeldInputs.Records records) {
        this.records = records;
    }

    void ask(Asked asked, String name) {
        if (waiting.isEmpty()) {
            worldDrawing = false;
            MinecraftForge.EVENT_BUS.register(this);
        }
        waiting.add(new Waiting(asked, name));
    }

    /** The end of a client tick: a step that waited long enough, or whose world is gone, is refused. */
    void tickEnd(Minecraft mc) {
        if (waiting.isEmpty()) {
            return;
        }
        boolean worldOpen = mc.world != null && mc.player != null;
        for (Iterator<Waiting> all = waiting.iterator(); all.hasNext(); ) {
            Waiting one = all.next();
            if (worldOpen && ++one.ticks <= WAIT_TICKS) {
                continue;
            }
            all.remove();
            Map<String, String> fields = new LinkedHashMap<String, String>();
            fields.put("poseOf", one.name.isEmpty() && worldOpen ? mc.player.getName() : one.name);
            if (worldOpen) {
                fields.put("detail", whyNotDrawn(mc, one));
            }
            records.finish(mc, one.asked, "refused", worldOpen ? REASON_NOT_DRAWN : PlayerActionGate.REASON_NO_WORLD,
                    PlayerInput.screenName(mc.currentScreen), null, fields);
        }
        listenWhileWaiting();
    }

    private static String whyNotDrawn(Minecraft mc, Waiting one) {
        boolean here = false;
        for (EntityPlayer player : mc.world.playerEntities) {
            here |= one.isFor(mc, player);
        }
        if (!here) {
            return "playerNotInThisWorld";
        }
        if (one.isFor(mc, mc.player)) {
            if (mc.getRenderViewEntity() != mc.player) {
                return "viewIsNotYourOwn";
            }
            if (mc.gameSettings.thirdPersonView == 0) {
                return "firstPersonDoesNotDrawYou";
            }
        }
        return "outOfView";
    }

    private void listenWhileWaiting() {
        if (waiting.isEmpty()) {
            MinecraftForge.EVENT_BUS.unregister(this);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onFrame(TickEvent.RenderTickEvent event) {
        worldDrawing = event.phase == TickEvent.Phase.START;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onWorldDrawn(RenderWorldLastEvent event) {
        worldDrawing = false;
    }

    /**
     * After every other listener, so an animation mod's last word is in the angles. Not the player
     * event of the same name: the game sends that one also when it left the model out, such as while
     * the view is another entity's, and the shared model then still has another player's angles.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrawn(RenderLivingEvent.Post<EntityLivingBase> event) {
        if (!worldDrawing || !(event.getEntity() instanceof EntityPlayer)
                || !(event.getRenderer().getMainModel() instanceof ModelBiped)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = (EntityPlayer) event.getEntity();
        ModelBiped model = (ModelBiped) event.getRenderer().getMainModel();
        for (Iterator<Waiting> all = waiting.iterator(); all.hasNext(); ) {
            Waiting one = all.next();
            if (!one.isFor(mc, player)) {
                continue;
            }
            all.remove();
            write(mc, player, model, one.asked.requestTick(), event.getPartialRenderTick());
            Map<String, String> fields = new LinkedHashMap<String, String>();
            fields.put("poseOf", player.getName());
            records.finish(mc, one.asked, "done", null, PlayerInput.screenName(mc.currentScreen), null, fields);
        }
        listenWhileWaiting();
    }

    private static void write(Minecraft mc, EntityPlayer player, ModelBiped model, long requestTick,
                              float partialTicks) {
        LogRecord record = LogRecord.of(EventType.POSE).add("side", "CLIENT")
                .add("clientTick", mc.world.getTotalWorldTime())
                .add("player", player.getName()).add("playerUuid", player.getUniqueID().toString());
        part(record, "head", model.bipedHead);
        part(record, "body", model.bipedBody);
        part(record, "rightArm", model.bipedRightArm);
        part(record, "leftArm", model.bipedLeftArm);
        part(record, "rightLeg", model.bipedRightLeg);
        part(record, "leftLeg", model.bipedLeftLeg);
        record.add("rightArmPose", String.valueOf(model.rightArmPose))
                .add("leftArmPose", String.valueOf(model.leftArmPose))
                .addDecimal("swing", model.swingProgress)
                .add("sneaking", player.isSneaking())
                .add("riding", player.isRiding())
                .add("mainHand", item(player.getHeldItemMainhand()))
                .add("offHand", item(player.getHeldItemOffhand()));
        float head = BodyAngles.between(player.prevRotationYawHead, player.rotationYawHead, partialTicks);
        float body = BodyAngles.between(player.prevRenderYawOffset, player.renderYawOffset, partialTicks);
        Entity mount = player.getRidingEntity();
        if (mount instanceof EntityLivingBase && mount.shouldRiderSit()) {
            EntityLivingBase living = (EntityLivingBase) mount;
            body = BodyAngles.onMount(BodyAngles.between(living.prevRenderYawOffset, living.renderYawOffset,
                    partialTicks), head);
        }
        // The world's directions; the parts above are turned within them.
        record.addDecimal("bodyYaw", tidy(MathHelper.wrapDegrees(body)))
                .addDecimal("headYaw", tidy(MathHelper.wrapDegrees(head)));
        int view = mc.gameSettings.thirdPersonView;
        ToolkitLog.write(record.add("view", view >= 0 && view < VIEWS.length ? VIEWS[view] : String.valueOf(view))
                .add("requestTick", requestTick));
    }

    /** A part's turn around x, y and z in degrees, and the point it turns around, in the model's own units. */
    private static void part(LogRecord record, String name, ModelRenderer part) {
        record.add(name, three(Math.toDegrees(part.rotateAngleX), Math.toDegrees(part.rotateAngleY),
                        Math.toDegrees(part.rotateAngleZ)))
                .add(name + "Pivot", three(part.rotationPointX, part.rotationPointY, part.rotationPointZ));
    }

    private static String three(double x, double y, double z) {
        return String.format(Locale.ROOT, "%.2f,%.2f,%.2f", tidy(x), tidy(y), tidy(z));
    }

    /** Two places, and no zero with a minus sign. */
    private static double tidy(double value) {
        return Math.round(value * 100) / 100.0 + 0.0;
    }

    private static String item(ItemStack stack) {
        return stack.isEmpty() ? "empty" : String.valueOf(stack.getItem().getRegistryName());
    }
}
