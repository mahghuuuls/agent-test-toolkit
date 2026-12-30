package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.client.mouse.FreeMouseHelper;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import com.mahghuuuls.agenttesttoolkit.net.InputRequest;
import com.mahghuuuls.agenttesttoolkit.net.PlayerActionRequest;
import com.mahghuuuls.agenttesttoolkit.net.ScreenRequest;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.Display;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Takes the player actions, the input steps and the steps on the open screen a server asks for,
 * on the client's main thread.
 *
 * <p>A click is one press counted on the binding behind the key, which the game turns into its
 * own click on its next tick, through the code a mouse click reaches. So the game's and Forge's
 * events of the click itself fire as for a person, and what the click does is the game's
 * decision. By the binding route the raw mouse input events do not fire, since no mouse button
 * is pressed; the input steps' other routes add them (see {@link HeldInputs}).
 *
 * <p>What lasts across ticks: an action waiting out its delay, the held inputs and a turn (kept
 * by {@link HeldInputs}), the tooltip view, and an inventory whose screen is read a tick after
 * the key. Each ends with its own record, and each ends when the player leaves the world.
 *
 * <p>Client-only: registered through {@code ClientProxy} and never referenced from shared code.
 */
public final class PlayerInput implements ToolkitChannel.PlayerActionReceiver, ToolkitChannel.InputReceiver,
        ToolkitChannel.ScreenReceiver, HeldInputs.Records {

    /** The reason a waiting action ends when a newer action arrives. */
    static final String REASON_REPLACED = "nextAction";
    /** The tooltip view did not open: another mod cancelled or replaced it as it opened. */
    static final String REASON_VIEW_NOT_OPENED = "viewNotOpened";
    /** An input step whose words this client's parser does not accept, as from a newer server. */
    static final String REASON_BAD_ARGUMENTS = "badArguments";

    private final ConcurrentLinkedQueue<Asked> incoming = new ConcurrentLinkedQueue<Asked>();
    private final ClientActionExecutor executor;
    private final ScreenshotTaker screenshots;
    private final HeldInputs held = new HeldInputs(this);
    /** The test-only forced game focus, whose state every record carries in {@code forcedFocus}. */
    private final ForcedFocus forcedFocus = new ForcedFocus();
    private final InputSteps steps;
    private final ScreenSteps screens;

    /** Client thread only. The one action waiting out its delay, and the ticks left. */
    private Asked waiting;
    private int waitingTicks;
    /** Client thread only. The tooltip view showing, until it closes. */
    private Tooltip tooltip;
    /** Client thread only. An inventory opened this tick, whose screen is read on the next. */
    private Asked inventoryOpened;
    private Map<String, String> inventoryFields;

    private static final class Tooltip {
        final TooltipScreen view;
        final Asked asked;
        final Map<String, String> fields;
        int shown;

        Tooltip(TooltipScreen view, Asked asked, Map<String, String> fields) {
            this.view = view;
            this.asked = asked;
            this.fields = fields;
        }
    }

    /**
     * @param hudHeights the HUD heights' records, which {@code client hud on|off} switches
     * @param viewDistance how far the land is shown, which {@code client distance} sets
     * @param recordings the recordings that {@code client record} starts and ends
     */
    public PlayerInput(ClientActionExecutor executor, ScreenshotTaker screenshots, HudHeights hudHeights,
                       ViewDistance viewDistance, com.mahghuuuls.agenttesttoolkit.client.record.Recordings recordings) {
        this.executor = executor;
        this.screenshots = screenshots;
        this.steps = new InputSteps(held, this, hudHeights, viewDistance, recordings, forcedFocus);
        this.screens = new ScreenSteps(this, held, screenshots);
    }

    /** The steps on the open screen, which the client request channel also takes its hover and pointer through. */
    public ScreenSteps screenSteps() {
        return screens;
    }

    @Override
    public void receive(PlayerActionRequest request) {
        incoming.add(new Asked(request));
    }

    @Override
    public void receive(InputRequest request) {
        incoming.add(new Asked(request));
    }

    /** A step on the open screen: the same delay, release of holds and records as the other steps. */
    @Override
    public void receive(ScreenRequest request) {
        incoming.add(new Asked(request));
    }

    /** Before other mods' tick, so a key or button that goes down in this tick is down for them too. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onClientTickStart(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            Minecraft mc = Minecraft.getMinecraft();
            // First: a forced focus that ends now leaves the game's focus as the holds then read it.
            forcedFocus.tickStart(mc, held.holdsAttack(mc));
            screens.tickStart(mc);
            held.tickStart(mc);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        boolean worldOpen = mc.world != null && mc.player != null;
        if (inventoryOpened != null) {
            // The game opened its screen during this tick's key handling.
            Asked opened = inventoryOpened;
            Map<String, String> fields = inventoryFields;
            inventoryOpened = null;
            inventoryFields = null;
            finish(mc, opened, "done", null, "none", screenName(mc.currentScreen), fields);
        }
        // Before anything asked this tick: a press made now is let go at the next tick's end.
        held.tickEnd(mc);
        steps.tickEnd(mc);
        if (tooltip != null) {
            advanceTooltip(mc);
        }
        screens.tick(mc);
        if (waiting != null && !worldOpen) {
            // A delayed action belongs to the world it was asked in; it never acts in another.
            Asked gone = waiting;
            waiting = null;
            finish(mc, gone, "refused", PlayerActionGate.REASON_NO_WORLD, screenName(mc.currentScreen), null,
                    new LinkedHashMap<String, String>());
        }
        if (waiting != null && --waitingTicks <= 0) {
            Asked due = waiting;
            waiting = null;
            take(mc, due);
        }
        Asked asked;
        while ((asked = incoming.poll()) != null) {
            if (waiting != null && HoldRelease.replacesDelayed(asked.step())) {
                // A newer action of any kind takes the waiting one's place; a screen wait
                // and the view distance act on nothing and leave it to act.
                finish(mc, waiting, "refused", REASON_REPLACED, screenName(mc.currentScreen), null,
                        new LinkedHashMap<String, String>());
                waiting = null;
            }
            if (asked.delay() > 0) {
                waiting = asked;
                waitingTicks = asked.delay();
            } else {
                take(mc, asked);
            }
        }
    }

    /**
     * The mouse library refills its state once per frame; the held pointer is written again before
     * drawing.
     */
    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            screens.renderStart(Minecraft.getMinecraft());
        }
    }

    /** A container tooltip asked by a screen step is drawn after the container draws itself. */
    @SubscribeEvent
    public void onDrawScreen(GuiScreenEvent.DrawScreenEvent.Post event) {
        screens.draw(event);
    }

    /**
     * The final lines of a tooltip as it is drawn; kept only while the toolkit's own tooltip draw
     * runs. Last and also when cancelled, since the lines cannot be changed in this event.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onTooltipDrawn(RenderTooltipEvent.Pre event) {
        screens.tooltipEvent(event);
    }

    /**
     * A screen about to open, after every other listener chose it: the game's pointer lets go of
     * another screen before the game can take the mouse for play, and a forced focus ends before
     * the game opens the screen, so the game finds no focus to give up and leaves the real cursor
     * where it is. Heard also when cancelled, and then ignored: a cancelled opening leaves the open
     * screen, so the pointer stays on it.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onScreenOpening(net.minecraftforge.client.event.GuiOpenEvent event) {
        if (!event.isCanceled()) {
            forcedFocus.screenOpening(Minecraft.getMinecraft(), event.getGui());
            screens.screenOpening(event.getGui());
        }
    }

    /** Before any other listener of an input event: whether one of them takes a watched press. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void beforeInput(InputEvent event) {
        held.beforeInputEvent();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void afterInput(InputEvent event) {
        held.afterInputEvent();
    }

    /** After every listener, cancelled or not: a mod that cancels a queued click's mouse event took it. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void afterMouse(MouseEvent event) {
        held.mouseEvent(event);
    }

    /**
     * Closes the tooltip view after its ticks, or notes what closed it: a person (Escape, the
     * inventory key, or nothing showing any more), another screen that replaced it, the
     * player's death, or the leave of the world. Its one record is written then.
     */
    private void advanceTooltip(Minecraft mc) {
        Tooltip t = tooltip;
        String closed = null;
        if (mc.world == null || mc.player == null) {
            closed = "left";
        } else if (HeldInputs.died(mc)) {
            closed = "died";
        } else if (mc.currentScreen != t.view) {
            closed = mc.currentScreen == null ? "person" : "replaced";
        } else if (++t.shown >= t.asked.action.getTicks()) {
            // As the inventory closes: the game is told the player's container closed.
            mc.player.closeScreen();
            closed = "done";
        }
        if (closed == null) {
            return;
        }
        tooltip = null;
        t.fields.put("closed", closed);
        finish(mc, t.asked, "done", null, screenName(mc.currentScreen), null, t.fields);
    }

    /** Opens the tooltip view. Its record waits for the view to close. */
    private void openTooltip(Minecraft mc, Asked asked, String screen) {
        PlayerActionRequest request = asked.action;
        ItemStack stack = mc.player.inventory.getStackInSlot(request.getSlot());
        TooltipScreen view = new TooltipScreen(mc.player, request.getSlot(), request.isAdvanced(),
                ModifierKeys.codes(request.modifierKeys()));
        mc.displayGuiScreen(view);
        if (mc.currentScreen != view) {
            finish(mc, asked, "failed", REASON_VIEW_NOT_OPENED, screenName(mc.currentScreen), null,
                    new LinkedHashMap<String, String>());
            return;
        }
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("slot", String.valueOf(request.getSlot()));
        fields.put("advanced", String.valueOf(request.isAdvanced()));
        if (!request.modifierKeys().isEmpty()) {
            fields.put("keys", request.modifierKeys());
        }
        fields.put("showTicks", String.valueOf(request.getTicks()));
        try {
            ResourceLocation item = stack.getItem().getRegistryName();
            fields.put("item", item == null ? "unknown" : item.toString());
            fields.put("count", String.valueOf(stack.getCount()));
            fields.putAll(TooltipLines.fields(view.lines(stack)));
            if (!request.modifierKeys().isEmpty()) {
                fields.put("keysSeen", view.keysSeen());
            }
        } catch (RuntimeException failure) {
            // Another mod's tooltip handler threw: the view is closed again and the action failed.
            mc.player.closeScreen();
            finish(mc, asked, "failed", failure.getClass().getSimpleName(), screen, null,
                    new LinkedHashMap<String, String>());
            return;
        }
        screenshotAfter(asked, fields);
        tooltip = new Tooltip(view, asked, fields);
    }

    private void take(Minecraft mc, Asked asked) {
        if (!asked.parsed()) {
            // Words this build's parser does not accept, as from a server newer than this client.
            finish(mc, asked, "refused", REASON_BAD_ARGUMENTS, screenName(mc.currentScreen), null,
                    new LinkedHashMap<String, String>());
            return;
        }
        if (asked.ending() == HoldRelease.Ending.ALL_NEXT_ACTION) {
            // Another action starts: the held inputs are released first. The other endings are
            // the step's own, made once it may act.
            asked.ended(held.endForAction(mc));
        }
        String screen = screenName(mc.currentScreen);
        if (!ToolkitConfigLoader.get().isClientAllowActions()) {
            // The server checks the hello too; this holds if the setting changed since.
            finish(mc, asked, "refused", "notAllowed", screen, null, new LinkedHashMap<String, String>());
            return;
        }
        if (executor.isOnReconnect()) {
            finish(mc, asked, "refused", "busy", screen, null, new LinkedHashMap<String, String>());
            return;
        }
        if (asked.screen != null) {
            // A step on the open screen: an open screen is what it needs, not a refusal.
            screens.take(mc, asked);
            return;
        }
        // The inventory asked this tick opens on the next; until then it counts as open.
        boolean screenOpen = mc.currentScreen != null || inventoryOpened != null || tooltip != null;
        if (asked.input != null) {
            steps.take(mc, asked, screenOpen);
            return;
        }
        PlayerActionRequest request = asked.action;
        KeyBinding binding = binding(mc, request);
        boolean worldOpen = mc.world != null && mc.player != null;
        String refusal = PlayerActionGate.refusal(worldOpen, screenOpen, binding != null,
                binding == null ? 0 : binding.getKeyCode(),
                request.isTooltip() && worldOpen && mc.player.inventory.getStackInSlot(request.getSlot()).isEmpty(),
                request.isTooltip() && !request.modifierKeys().isEmpty() && !ModifierKeys.available());
        if (refusal != null) {
            finish(mc, asked, "refused", refusal, screen, null, new LinkedHashMap<String, String>());
            return;
        }

        if (request.isTooltip()) {
            openTooltip(mc, asked, screen);
            return;
        }
        Map<String, String> fields = new LinkedHashMap<String, String>();
        try {
            if (request.isSelect()) {
                fields.put("slot", String.valueOf(request.getSlot()));
                describeHeld(mc.player.inventory.getStackInSlot(request.getSlot()), fields);
            } else if (request.isHold()) {
                fields.put("input", request.getArgument());
                fields.put("ticks", String.valueOf(request.getTicks()));
                describeTarget(mc, mc.objectMouseOver, fields);
                describeHeld(mc.player.getHeldItemMainhand(), fields);
            } else if (request.isDrop()) {
                fields.put("all", String.valueOf(request.dropsAll()));
                describeHeld(mc.player.getHeldItemMainhand(), fields);
            } else if (!request.isInventory()) {
                // What the click will meet and with what, read before it is made.
                describeTarget(mc, mc.objectMouseOver, fields);
                describeHeld(mc.player.getHeldItemMainhand(), fields);
            }
        } catch (RuntimeException failure) {
            // Reading the target or the item threw, as a modded block or item can: nothing was
            // pressed, the action failed, and the client tick goes on.
            finish(mc, asked, "failed", failure.getClass().getSimpleName(), screen, null,
                    new LinkedHashMap<String, String>());
            return;
        }
        if (request.isSelect()) {
            // The game sends the held-slot packet itself on its next update, as for a number key.
            mc.player.inventory.currentItem = request.getSlot();
        } else if (request.isDrop()) {
            // What the drop key calls; the game sends the drop to the server.
            mc.player.dropItem(request.dropsAll());
        } else if (request.isHold()) {
            // As a mouse button going down: the key is down, and one press is counted.
            Map<String, String> releaseFields = new LinkedHashMap<String, String>();
            releaseFields.put("input", request.getArgument());
            held.hold(mc, asked, binding, request.getTicks(), false, false, releaseFields);
            screenshotAfter(asked, fields);
            finish(mc, asked, "started", null, screen, null, fields);
            return;
        } else {
            ToolkitEvents.pressed(binding.getKeyCode(), true);
            KeyBinding.onTick(binding.getKeyCode());
            ToolkitEvents.pressed(binding.getKeyCode(), false);
            if (request.isInventory()) {
                // Answered next tick, with the screen the game opened.
                screenshotAfter(asked, fields);
                inventoryOpened = asked;
                inventoryFields = fields;
                return;
            }
        }
        screenshotAfter(asked, fields);
        finish(mc, asked, "done", null, screen, null, fields);
    }

    /**
     * Asks this client's screenshot taker for the step's screenshot, by the screenshot
     * command's rules: the file is {@code screenshots/<label>-<requestTick>.png} and its
     * {@code SCREENSHOT} records follow. Taken only for a step that went ahead.
     */
    @Override
    public void screenshotAfter(Asked asked, Map<String, String> fields) {
        if (asked.screenshot().isEmpty()) {
            return;
        }
        fields.put("screenshot", asked.screenshot());
        // What the picture leaves out is on the server's request record and the client's
        // SCREENSHOT record; the report's fields are full for a long tooltip.
        screenshots.takeAfterStep(new ScreenshotRequest(asked.screenshot(), asked.screenshotDelay(), asked.requestTick(),
                asked.screenshotHide()));
        asked.pictureQueued();
    }

    @Override
    public boolean serverIsAtLeast(int[] version) {
        return ToolkitChannel.saidAtLeast(executor.connectedServerVersion(), version);
    }

    /** The key an action presses, or null for one that presses none. */
    private static KeyBinding binding(Minecraft mc, PlayerActionRequest request) {
        if (request.isUse() || (request.isHold() && request.holdsUse())) {
            return mc.gameSettings.keyBindUseItem;
        }
        if (request.isAttack() || request.isHold()) {
            return mc.gameSettings.keyBindAttack;
        }
        if (request.isInventory()) {
            return mc.gameSettings.keyBindInventory;
        }
        return null;
    }

    /**
     * What the crosshair is on: a block with its face, an entity, or nothing in reach. For an
     * entity, also whether it is alive as this client sees it (not dead, and for a living one health
     * above zero, so a mob in its death animation is not), and a living one's health.
     */
    public static void describeTarget(Minecraft mc, RayTraceResult hit, Map<String, String> fields) {
        if (hit == null || hit.typeOfHit == RayTraceResult.Type.MISS) {
            fields.put("target", "miss");
            return;
        }
        if (hit.typeOfHit == RayTraceResult.Type.ENTITY && hit.entityHit != null) {
            Entity entity = hit.entityHit;
            ResourceLocation type = EntityList.getKey(entity);
            fields.put("target", "entity");
            fields.put("entityId", String.valueOf(entity.getEntityId()));
            fields.put("entityType", type == null ? entity.getClass().getSimpleName() : type.toString());
            fields.put("entityUuid", entity.getUniqueID().toString());
            boolean living = entity instanceof EntityLivingBase;
            float health = living ? ((EntityLivingBase) entity).getHealth() : 0.0F;
            fields.put("alive", String.valueOf(!entity.isDead && (!living || health > 0.0F)));
            if (living) {
                fields.put("health", String.format(java.util.Locale.ROOT, "%.2f", health));
            }
            return;
        }
        BlockPos pos = hit.getBlockPos();
        fields.put("target", "block");
        fields.put("targetX", String.valueOf(pos.getX()));
        fields.put("targetY", String.valueOf(pos.getY()));
        fields.put("targetZ", String.valueOf(pos.getZ()));
        fields.put("face", hit.sideHit == null ? "none" : hit.sideHit.getName());
        ResourceLocation block = mc.world.getBlockState(pos).getBlock().getRegistryName();
        fields.put("targetBlock", block == null ? "unknown" : block.toString());
    }

    static void describeHeld(ItemStack held, Map<String, String> fields) {
        if (held == null || held.isEmpty()) {
            fields.put("held", "empty");
            return;
        }
        ResourceLocation item = held.getItem().getRegistryName();
        fields.put("held", item == null ? "unknown" : item.toString());
        fields.put("heldCount", String.valueOf(held.getCount()));
    }

    /** The open screen's class, bounded so a long modded name still fits a report. */
    static String screenName(GuiScreen screen) {
        if (screen == null) {
            return "none";
        }
        String name = screen.getClass().getName();
        return name.length() <= 128 ? name : name.substring(name.length() - 128);
    }

    /**
     * One record on the client, one report to the server, and whether the game window had
     * focus. The client's record has every field; the report has what fits it (a tooltip's first
     * lines). A player action comes only from a 1.7.0 server and an input step only from a 1.9.0
     * one, so the report's fields always reach a server that reads them. After a leave there is
     * no server to tell.
     */
    @Override
    public void finish(Minecraft mc, Asked asked, String result, String reason, String screen, String showing,
                       Map<String, String> fields) {
        if (asked.delay() > 0) {
            fields.put("delay", String.valueOf(asked.delay()));
        }
        String ended = asked.takeEnded();
        if (ended != null) {
            // Reported only to a 1.15.0 server, which reads it.
            fields.put("endedHold", ended);
        }
        fields.put("focus", String.valueOf(Display.isActive()));
        // Beside the window's focus: the game's own, which a mod reading its keys only while the
        // game has focus goes by, and whether the toolkit forced it. Reported only to a 1.13.0
        // server, which reads them.
        fields.put("gameFocus", String.valueOf(mc.inGameHasFocus));
        fields.put("forcedFocus", String.valueOf(forcedFocus.isForced()));
        // Whether the game has the person's mouse, which a focused game need not have. Reported
        // only to a 1.15.0 server, which reads it.
        fields.put("mouseHeld", String.valueOf(FreeMouseHelper.isMouseHeld()));
        boolean noPicture = asked.noPictureComing(result, fields);
        if (noPicture) {
            fields.put("picture", "notAsked");
        }
        LogRecord record = LogRecord.of(EventType.CLIENT_ACTION)
                .add("side", "CLIENT")
                // Only a step sent from another player's command carries a name, so this
                // client's record says whose command moved its player.
                .add("forwardedBy", asked.forwardedBy())
                .add("step", asked.step())
                .add("result", result)
                .add("reason", reason)
                .add("screen", screen)
                .add("showing", showing);
        for (Map.Entry<String, String> field : fields.entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
        record.add("requestTick", asked.requestTick());
        ToolkitLog.write(record);
        if (mc.getConnection() != null) {
            String serverVersion = executor.connectedServerVersion();
            executor.sendReport(new ClientActionReport(asked.step(), result, reason, screen, showing,
                    asked.token(), asked.requestTick()).withFields(reportedFields(asked.step(), fields, noPicture,
                    serverVersion)));
        }
    }

    /**
     * The fields of the report to a server that said hello with this version: only those it reads,
     * since an older one drops a report with a name it does not know, a long tooltip's lines cut to
     * fit, and the {@code picture=notAsked} this client added to a step that will take no picture
     * only for a 1.13.0 server or later, which keeps step pictures for its waits.
     *
     * @param addedNoPicture this client added {@code picture=notAsked} to the step's fields
     */
    static Map<String, String> reportedFields(Map<String, String> fields, boolean addedNoPicture,
                                              String serverVersion) {
        return reportedFields(null, fields, addedNoPicture, serverVersion);
    }

    /**
     * The same for a step of this name: a click on a button or a point reports its modifier keys
     * ({@code keys}, {@code keysSeen}) only to a 1.13.0 server, the first whose clicks take them; a
     * slot click's {@code keys=shift} goes to every server, as it always has.
     */
    static Map<String, String> reportedFields(String step, Map<String, String> fields, boolean addedNoPicture,
                                              String serverVersion) {
        Map<String, String> reported = fields;
        if (addedNoPicture && !ToolkitChannel.reportsStepPictures(serverVersion)) {
            reported = new LinkedHashMap<String, String>(fields);
            reported.remove("picture");
        }
        // The one rule that depends on the step as well as the field names: ClientActionReport.fieldsFor
        // owns the per-version field policy, but keys and keysSeen are fields every server reads,
        // new in 1.13.0 only on a button or point click, and a field list cannot tell clicks apart.
        if (isButtonOrPointClick(step, reported)
                && !ToolkitChannel.saidAtLeast(serverVersion, ToolkitChannel.VERSION_1_13_0)) {
            reported = new LinkedHashMap<String, String>(reported);
            reported.remove("keys");
            reported.remove("keysSeen");
        }
        // The fields this server does not read come out before a long tooltip's lines are cut to
        // fit, so an older server keeps every line it was sent before the newer fields existed.
        return TooltipLines.forReport(ClientActionReport.fieldsFor(serverVersion, reported),
                ClientActionReport.MAX_FIELDS);
    }

    /** A screen click whose record names a button or a point as its target, not a slot. */
    private static boolean isButtonOrPointClick(String step, Map<String, String> fields) {
        String target = fields.get("target");
        return ScreenOptions.CLICK.equals(step)
                && (ScreenOptions.BUTTON.equals(target) || ScreenOptions.AT.equals(target));
    }
}
