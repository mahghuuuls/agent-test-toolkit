package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.client.screen.ClickRoute;
import com.mahghuuuls.agenttesttoolkit.client.screen.ConfigScreens;
import com.mahghuuuls.agenttesttoolkit.client.screen.HoverStep;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenClicker;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenReader;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenTargets;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenWait;
import com.mahghuuuls.agenttesttoolkit.client.screen.TypeStep;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraft.client.Minecraft;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Takes the steps on the open screen: describe it, click a slot, a button or a point, turn the
 * wheel over it, draw the tooltip of a slot of an open container, hover the game's pointer over a
 * point, park or let go of the pointer, type text or an editing key, and open a mod's config
 * screen. Each goes through the screen's own handling or the game's input queues, so the game,
 * Forge and other mods react as to a person, and each record names the route it drove; what
 * cannot be driven in the running game is refused.
 *
 * <p>The one entry for these steps in a world and at a menu: the client request channel's hover,
 * pointer, click, type and config come through {@link #takeAtMenu}, the server's steps through
 * {@link #take}, and both end in the same code with only their records apart.
 *
 * <p>A click goes through the mouse queue by default, with the pointer held at the point, and the
 * direct call into the screen's handlers when asked or when the queue cannot be used; typing goes
 * through the keyboard queue the same way. A step that uses the pointer or the queues, or opens a
 * screen, while a queued click or typing is under way waits for it, in order, so one step's
 * events never mix with another's; a running hover ends when another pointer step comes.
 *
 * <p>Client thread only, at a client tick end, after the common checks of {@link PlayerInput}.
 * A click is an action: the running holds were ended before it, by the common release rules.
 */
public final class ScreenSteps {

    /** How a step on the screen ended: the world's records and report, or the request channel's answer. */
    public interface Outcome {
        void finish(String result, String reason, String screen, String showing, Map<String, String> fields);
    }

    /**
     * The route of every screen step that acts on the screen: a click's or key's screen handler,
     * a container tooltip's drawing over the screen.
     */
    static final String ROUTE_SCREEN = "screen";
    /** A container tooltip is drawn at least this many ticks, about a second, as the inventory view's default. */
    static final int TOOLTIP_TICKS = 20;
    /** And this many ticks past a screenshot's delay, so the picture falls while it shows. */
    static final int TOOLTIP_PAST_SCREENSHOT = 10;

    /** {@code GuiScreen.renderToolTip(ItemStack, int, int)}, which a screen overrides to draw its own lines. */
    private static final String RENDER_TOOL_TIP = "func_146285_a";
    /** Another step that uses the pointer took over before a hover ran out. */
    static final String REASON_NEXT_ACTION = PlayerInput.REASON_REPLACED;

    private static boolean resolved;
    private static Method renderToolTip;

    private final HeldInputs.Records records;
    private final HeldInputs held;
    /** The game's pointer, which the hover, the park and a queued click hold; written again each tick and frame. */
    private final Pointer pointer = new Pointer();
    private final ScreenshotTaker screenshots;
    /** The hover under way, until it ends. */
    private HoverStep hover;
    /** The queued click under way, until its record is written. */
    private QueuedScreenClick click;
    /** A direct click's modifier keys while its call into the screen runs; null otherwise. */
    private ClickKeys directKeys;
    /** A finished queued click that lets the pointer go a tick later. */
    private QueuedScreenClick lettingGo;
    /** The typing under way through the keyboard queue, until its record is written. */
    private TypeStep typing;
    /** Steps that came while a queued click or typing was under way, taken in order once it is done. */
    private final WaitingSteps<Asked> waiting = new WaitingSteps<Asked>();
    /** The container tooltip being drawn, until its ticks run out or the screen changes. */
    private Drawn drawn;
    /** Takes the lines of the one tooltip draw the toolkit asks for. */
    private final TooltipCapture capture = new TooltipCapture();
    /** The screen wait under way, until a matching screen opens, its ticks run out, or another replaces it. */
    private PendingScreenWait screenWait;

    /** A screen wait under way: the step that asked it and its clock. */
    private static final class PendingScreenWait {
        final Asked asked;
        final ScreenWait clock;

        PendingScreenWait(Asked asked, ScreenWait clock) {
            this.asked = asked;
            this.clock = clock;
        }
    }

    /** A screen wait whose ticks ran out before a matching screen opened. */
    static final String REASON_TIMEOUT = "timeout";

    private static final class Drawn {
        final GuiContainer screen;
        final Slot slot;
        final boolean advanced;
        final int[] keys;
        int ticksLeft;
        /** The step whose record waits for the first draw, with its fields so far; null once written. */
        Asked pending;
        Map<String, String> fields;
        String screenName;
        /** The lines the screen's {@code getItemToolTip} built when the step was taken, and the keys read then. */
        List<String> built;
        String builtKeysSeen;

        Drawn(GuiContainer screen, Slot slot, boolean advanced, int[] keys, int ticks) {
            this.screen = screen;
            this.slot = slot;
            this.advanced = advanced;
            this.keys = keys;
            this.ticksLeft = ticks;
        }
    }

    ScreenSteps(HeldInputs.Records records, HeldInputs held, ScreenshotTaker screenshots) {
        this.records = records;
        this.held = held;
        this.screenshots = screenshots;
    }

    void take(Minecraft mc, Asked asked) {
        ScreenOptions options = asked.screenOptions();
        if (mc.world == null || mc.player == null) {
            refuse(mc, asked, PlayerActionGate.REASON_NO_WORLD, new LinkedHashMap<String, String>());
            return;
        }
        String step = options.getStep();
        if (inputBusy() && WaitingSteps.usesInput(step)) {
            if (!waiting.offer(asked)) {
                refuse(mc, asked, "busy", new LinkedHashMap<String, String>());
            }
            return;
        }
        Outcome outcome = outcomeOf(mc, asked);
        String stamp = String.valueOf(asked.requestTick());
        if (ScreenOptions.SCREEN.equals(step)) {
            describe(mc, asked);
        } else if (ScreenOptions.SCREEN_WAIT.equals(step)) {
            startScreenWait(mc, asked, options);
        } else if (ScreenOptions.SCROLL.equals(step)) {
            scroll(mc, asked, options);
        } else if (ScreenOptions.TOOLTIP.equals(step)) {
            tooltip(mc, asked, options);
        } else if (ScreenOptions.HOVER.equals(step)) {
            hover(mc, options, asked.requestTick(), true, "requestTick", stamp, outcome,
                    () -> hoverStarted(mc, asked, options));
        } else if (ScreenOptions.POINTER.equals(step)) {
            pointer(mc, options, "requestTick", stamp, outcome);
        } else if (ScreenOptions.TYPE.equals(step)) {
            type(mc, options, "requestTick", stamp, pictured(asked, outcome));
        } else if (ScreenOptions.CONFIG.equals(step)) {
            config(mc, options, "requestTick", stamp, pictured(asked, outcome));
        } else {
            click(mc, options, pictured(asked, outcome));
        }
    }

    /** A step's outcome with its picture asked first when it is done, as for the other acting steps. */
    private Outcome pictured(final Asked asked, final Outcome outcome) {
        return (result, reason, screen, showing, fields) -> {
            if ("done".equals(result)) {
                records.screenshotAfter(asked, fields);
            }
            outcome.finish(result, reason, screen, showing, fields);
        };
    }

    /**
     * The client request channel's {@code hover}, {@code pointer}, {@code click}, {@code type} and
     * {@code config} at a menu, through the same code as in a world. Its picture is numbered by the
     * wall clock, as the channel's pictures are.
     */
    public void takeAtMenu(Minecraft mc, ScreenOptions options, String requestId, Outcome outcome) {
        if (inputBusy() && WaitingSteps.usesInput(options.getStep())) {
            // The channel takes one step at a time, so only a step of the world left behind can be under way.
            outcome.finish("refused", "busy", PlayerInput.screenName(mc.currentScreen), null,
                    new LinkedHashMap<String, String>());
            return;
        }
        if (ScreenOptions.CLICK.equals(options.getStep())) {
            click(mc, options, outcome);
        } else if (ScreenOptions.HOVER.equals(options.getStep())) {
            // A menu's request is answered once, at the hover's end.
            hover(mc, options, System.currentTimeMillis(), false, "id", requestId, outcome, () -> { });
        } else if (ScreenOptions.POINTER.equals(options.getStep())) {
            pointer(mc, options, "id", requestId, outcome);
        } else if (ScreenOptions.TYPE.equals(options.getStep())) {
            type(mc, options, "id", requestId, outcome);
        } else if (ScreenOptions.CONFIG.equals(options.getStep())) {
            config(mc, options, "id", requestId, outcome);
        } else {
            outcome.finish("refused", PlayerInput.REASON_BAD_ARGUMENTS, PlayerInput.screenName(mc.currentScreen), null,
                    new LinkedHashMap<String, String>());
        }
    }

    /** A queued click or typing is under way, so a step that uses the input waits. */
    private boolean inputBusy() {
        return click != null || typing != null;
    }

    private Outcome outcomeOf(final Minecraft mc, final Asked asked) {
        return (result, reason, screen, showing, fields) -> records.finish(mc, asked, result, reason, screen, showing,
                fields);
    }

    /**
     * A client tick start, before the game reads its input: the pointer written again first, so the
     * queued click's events, which go in next, carry the held point.
     */
    void tickStart(Minecraft mc) {
        pointer.tickStart(mc);
        if (lettingGo != null) {
            lettingGo.tickStart();
            if (lettingGo.isOver()) {
                lettingGo = null;
            }
        }
        if (click != null) {
            click.tickStart();
            afterClick(mc);
        }
        if (typing != null) {
            typing.tickStart();
        }
        if (hover != null) {
            hover.keepKeys(mc, held.focused(), held.focusLosses());
        }
    }

    /**
     * A frame starts: the pointer is written again before the screen draws, and a hover's modifier
     * keys go up when it lost its screen or focus.
     */
    void renderStart(Minecraft mc) {
        pointer.renderStart(mc);
        if (hover != null) {
            hover.keepKeys(mc, held.focused(), held.focusLosses());
        }
    }

    /**
     * A screen is about to open: a pointer held over another screen lets go before the game can
     * take the mouse, and a hover's or a click's modifier keys are let go before the new screen
     * reads a key, or before closing the screen gives the game its focus back.
     */
    void screenOpening(GuiScreen opening) {
        pointer.screenOpening(opening);
        if (hover != null) {
            hover.screenOpening(opening);
        }
        if (click != null) {
            click.screenOpening(opening);
        }
        if (directKeys != null) {
            directKeys.screenOpening(opening);
        }
    }

    /** Once the queued click's record is written, the steps that waited for it are taken in order. */
    private void afterClick(Minecraft mc) {
        if (click == null || !click.isFinished()) {
            return;
        }
        lettingGo = click;
        click = null;
        takeWaiting(mc);
    }

    /** Once the typing's record is written, the steps that waited for it are taken in order. */
    private void afterTyping(Minecraft mc) {
        if (typing == null || !typing.isEnded()) {
            return;
        }
        typing = null;
        takeWaiting(mc);
    }

    private void takeWaiting(final Minecraft mc) {
        waiting.takeWhileFree(this::inputBusy, asked -> take(mc, asked));
    }


    /**
     * One tick of the drawn tooltip: it ends after its ticks, or once its screen is not the open
     * one. A record still waiting for a draw is written then, with the lines built at the step.
     */
    void tick(Minecraft mc) {
        // The hover first: one that a finished click's waiting steps start now has its first
        // tick at the next tick end, after a frame drawn at its point.
        if (hover != null) {
            hover.tick(mc);
            if (hover != null && hover.isEnded()) {
                hover = null;
            }
        }
        if (click != null) {
            click.tickEnd();
            afterClick(mc);
        }
        if (typing != null) {
            typing.tickEnd();
            afterTyping(mc);
        }
        if (screenWait != null) {
            checkScreenWait(mc, true);
        }
        if (drawn != null && (mc.currentScreen != drawn.screen || --drawn.ticksLeft <= 0)) {
            Drawn ended = drawn;
            drawn = null;
            if (ended.pending != null) {
                writeDrawn(mc, ended, TooltipCapture.choose(true, null, ended.built), ended.builtKeysSeen);
            }
        }
    }

    /**
     * {@code screenWait}: answered {@code done}, with the open screen's class, as soon as a screen is
     * open that is the class asked or a subclass (any screen when none is asked), at once when one
     * already is, else checked at each client tick's end until its ticks run out, then
     * {@code failed} with {@code timeout}. A newer screen wait replaces one under way, which is
     * refused as replaced. It watches only; it presses nothing and uses no input.
     */
    private void startScreenWait(Minecraft mc, Asked asked, ScreenOptions options) {
        if (screenWait != null) {
            PendingScreenWait replaced = screenWait;
            screenWait = null;
            records.finish(mc, replaced.asked, "refused", REASON_NEXT_ACTION, PlayerInput.screenName(mc.currentScreen),
                    null, new LinkedHashMap<String, String>());
        }
        screenWait = new PendingScreenWait(asked, new ScreenWait(options.getExpect(), options.getTicks()));
        checkScreenWait(mc, false);
    }

    /**
     * One look at the open screen for the screen wait under way, which ends it when it has an answer.
     *
     * @param tickEnd a client tick's end, which counts one more tick waited; false as the wait is taken
     */
    private void checkScreenWait(Minecraft mc, boolean tickEnd) {
        PendingScreenWait wait = screenWait;
        String screen = PlayerInput.screenName(mc.currentScreen);
        if (mc.world == null || mc.player == null) {
            // Its world is gone, and with it the screen it waited in.
            screenWait = null;
            records.finish(mc, wait.asked, "failed", PlayerActionGate.REASON_NO_WORLD, screen, null,
                    new LinkedHashMap<String, String>());
            return;
        }
        List<String> open = hierarchy(mc.currentScreen);
        ScreenTargets.WaitState state = tickEnd ? wait.clock.tickEnd(open) : wait.clock.taken(open);
        if (state == ScreenTargets.WaitState.WAITING) {
            return;
        }
        screenWait = null;
        if (state == ScreenTargets.WaitState.MATCHED) {
            records.finish(mc, wait.asked, "done", null, screen, null, new LinkedHashMap<String, String>());
        } else {
            records.finish(mc, wait.asked, "failed", REASON_TIMEOUT, screen, null, new LinkedHashMap<String, String>());
        }
    }

    /** A tooltip about to be drawn, with its final lines: kept when it is the one the toolkit asked for. */
    void tooltipEvent(RenderTooltipEvent.Pre event) {
        capture.offer(event.getLines());
        if (hover != null) {
            hover.tooltip(Minecraft.getMinecraft(), event.getStack(), event.getLines());
        }
    }

    /**
     * Draws the asked tooltip after the open container has drawn itself, at the slot's centre,
     * through the screen's own tooltip method, the way the game draws a hovered slot's tooltip, so
     * a screen's own lines and the tooltip events come as for a hover. The first draw writes the
     * step's record with the lines it drew.
     */
    void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        final Drawn d = drawn;
        if (d == null || event.getGui() != d.screen) {
            return;
        }
        final ItemStack stack = d.slot.getStack();
        if (stack.isEmpty()) {
            return;
        }
        final Minecraft mc = Minecraft.getMinecraft();
        final int x = d.screen.getGuiLeft() + d.slot.xPos + 8;
        final int y = d.screen.getGuiTop() + d.slot.yPos + 8;
        final Method method = tooltipMethod();
        final String[] seen = {""};
        List<String> drawnLines;
        try {
            drawnLines = ModifierKeys.holding(d.keys, new Callable<List<String>>() {
                @Override
                public List<String> call() throws Exception {
                    seen[0] = ModifierKeys.seen();
                    if (method == null) {
                        drawBuilt(mc, d, stack, x, y);
                        return null;
                    }
                    return drawThroughScreen(mc, method, d, stack, x, y);
                }
            });
        } catch (RuntimeException failure) {
            // Another mod's tooltip handler threw while drawing: the drawing stops rather than
            // throwing out of every frame, and a record still waiting says the step failed.
            drawn = null;
            if (d.pending != null) {
                Asked asked = d.pending;
                d.pending = null;
                records.finish(mc, asked, "failed", failure.getClass().getSimpleName(), d.screenName, null,
                        new LinkedHashMap<String, String>());
            }
            return;
        }
        if (d.pending != null && method != null) {
            writeDrawn(mc, d, TooltipCapture.choose(true, drawnLines, d.built), seen[0]);
        }
    }

    /**
     * Calls the screen's own tooltip method at the point, with the game's advanced setting as
     * asked, and hands back the lines Forge's tooltip event saw for that call, or null.
     */
    private List<String> drawThroughScreen(Minecraft mc, Method method, Drawn d, ItemStack stack, int x, int y)
            throws Exception {
        boolean was = mc.gameSettings.advancedItemTooltips;
        mc.gameSettings.advancedItemTooltips = d.advanced;
        List<String> lines;
        capture.arm();
        try {
            method.invoke(d.screen, stack, x, y);
        } catch (InvocationTargetException thrown) {
            // What the screen's or a mod's handler threw, not the reflection around it.
            Throwable cause = thrown.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException(cause);
        } finally {
            mc.gameSettings.advancedItemTooltips = was;
            lines = capture.disarm();
        }
        return lines;
    }

    /** The tooltip drawn from the built lines, as before the screen's method could be called. */
    private static void drawBuilt(Minecraft mc, Drawn d, ItemStack stack, int x, int y) {
        List<String> lines = linesOf(mc, d.screen, stack, d.advanced);
        FontRenderer font = stack.getItem().getFontRenderer(stack);
        GuiUtils.preItemToolTip(stack);
        GuiUtils.drawHoveringText(lines, x, y, d.screen.width, d.screen.height, -1,
                font == null ? mc.fontRenderer : font);
        GuiUtils.postItemToolTip();
    }

    /** The step's one record, with the chosen lines; the drawing goes on. */
    private void writeDrawn(Minecraft mc, Drawn d, TooltipCapture.Choice choice, String keysSeen) {
        Asked asked = d.pending;
        Map<String, String> fields = d.fields;
        d.pending = null;
        d.fields = null;
        finishTooltip(mc, asked, fields, choice, keysSeen, d.screenName);
    }

    private void finishTooltip(Minecraft mc, Asked asked, Map<String, String> fields, TooltipCapture.Choice choice,
            String keysSeen, String screenName) {
        fields.putAll(TooltipLines.fields(choice.lines));
        if (fields.containsKey("keys")) {
            fields.put("keysSeen", keysSeen);
        }
        if (choice.detail != null) {
            fields.put("detail", choice.detail);
        }
        records.finish(mc, asked, "done", null, screenName, null, fields);
    }

    /** The screen's tooltip method, found once by its name in the game's mappings; null when absent. */
    private static synchronized Method tooltipMethod() {
        if (!resolved) {
            resolved = true;
            try {
                renderToolTip = ObfuscationReflectionHelper.findMethod(GuiScreen.class, RENDER_TOOL_TIP, void.class,
                        ItemStack.class, int.class, int.class);
            } catch (RuntimeException notFound) {
                renderToolTip = null;
            }
        }
        return renderToolTip;
    }

    /** {@code SCREEN_INFO} and its buttons and slots; changes nothing. */
    private void describe(Minecraft mc, Asked asked) {
        ScreenReader.Info info = ScreenReader.read(mc, mc.currentScreen);
        ScreenReader.write(info, "requestTick", String.valueOf(asked.requestTick()));
        Map<String, String> fields = info.screen == null ? new LinkedHashMap<String, String>()
                : ScreenReader.summary(info);
        records.finish(mc, asked, "done", null, info.screenName(), null, fields);
    }

    /** The slot a step names by its number or its item; the fields get its number, or why there is none. */
    private static ScreenTargets.Pick<ScreenTargets.SlotView> pickSlot(List<ScreenTargets.SlotView> slots,
            ScreenOptions options, Map<String, String> fields) {
        int number = options.getSlot();
        if (!options.getSlotItem().isEmpty()) {
            ScreenTargets.ItemPick pick = ScreenTargets.slotWith(slots, options.getSlotItem(), options.getSlotDamage(),
                    options.getSlotIn(), options.getSlotNth());
            if (pick.refusal != null) {
                fields.putAll(pick.refusalState());
                return ScreenTargets.Pick.refused(pick.refusal);
            }
            number = pick.found.number;
        }
        fields.put("slot", String.valueOf(number));
        return ScreenTargets.slot(slots, number);
    }

    private void click(final Minecraft mc, ScreenOptions options, final Outcome outcome) {
        final ScreenReader.Info info = ScreenReader.read(mc, mc.currentScreen);
        final Map<String, String> fields = new LinkedHashMap<String, String>();
        String refusal = ScreenTargets.screenRefusal(info.hierarchy, options.getExpect());
        if (refusal != null) {
            refuse(mc, outcome, refusal, fields);
            return;
        }
        fields.put("target", options.getTarget());
        int x;
        int y;
        int button = ScreenOptions.RIGHT.equals(options.getMouse()) ? ScreenClicker.RIGHT : ScreenClicker.LEFT;
        Slot slot = null;
        if (ScreenOptions.SLOT.equals(options.getTarget())) {
            ScreenTargets.Pick<ScreenTargets.SlotView> pick = pickSlot(info.slots, options, fields);
            if (pick.refusal != null) {
                refuse(mc, outcome, pick.refusal, fields);
                return;
            }
            slot = ScreenReader.slot((GuiContainer) info.screen, pick.found.number);
            x = pick.found.centreX();
            y = pick.found.centreY();
            fields.put("mouse", ScreenOptions.KEY.equals(options.getMouse())
                    ? ScreenOptions.KEY + options.getHotbarKey() : options.getMouse());
        } else if (ScreenOptions.BUTTON.equals(options.getTarget())) {
            ScreenTargets.ButtonPick pick = ScreenTargets.button(info.buttons, options.getButtonId(),
                    options.getLabel());
            if (options.getLabel().isEmpty()) {
                fields.put("button", String.valueOf(options.getButtonId()));
            } else {
                fields.put("label", options.getLabel());
            }
            if (!info.buttonsRead) {
                fields.put("detail", "buttonListUnreadable");
                refuse(mc, outcome, RouteState.REASON_ROUTE_UNAVAILABLE, fields);
                return;
            }
            if (pick.refusal != null) {
                // A noButton says whether a hidden button is there; the report to a server older
                // than 1.13.0 leaves these fields out, as it does every newer field.
                fields.putAll(pick.refusalState());
                refuse(mc, outcome, pick.refusal, fields);
                return;
            }
            fields.put("button", String.valueOf(pick.found.id));
            fields.put("label", pick.found.label);
            x = pick.found.centreX();
            y = pick.found.centreY();
            button = ScreenClicker.LEFT;
        } else {
            x = options.getX();
            y = options.getY();
            fields.put("mouse", options.getMouse());
        }
        fields.put("x", String.valueOf(x));
        fields.put("y", String.valueOf(y));

        boolean shift = ScreenOptions.SHIFT.equals(options.getMouse());
        boolean key = ScreenOptions.KEY.equals(options.getMouse());
        int keyCode = 0;
        if (shift && !ModifierKeys.available()) {
            refuse(mc, outcome, PlayerActionGate.REASON_MODIFIER_UNAVAILABLE, fields);
            return;
        }
        // A button or point click's modifier keys; a slot click has none, its Shift being its mouse word.
        String keyWords = options.modifierKeys();
        if (!keyWords.isEmpty()) {
            // Named whether the click goes ahead or not, as a hover names its keys.
            fields.put("keys", keyWords);
            if (!HeldModifiers.available()) {
                refuse(mc, outcome, PlayerActionGate.REASON_MODIFIER_UNAVAILABLE, fields);
                return;
            }
        }
        final ClickKeys clickKeys = ClickKeys.of(keyWords, info.screen);
        if (key) {
            keyCode = mc.gameSettings.keyBindsHotbar[options.getHotbarKey() - 1].getKeyCode();
            if (keyCode <= 0) {
                // The hotbar key is unbound or on a mouse button: no key to type.
                refuse(mc, outcome, PlayerActionGate.REASON_UNBOUND, fields);
                return;
            }
        }
        final int code = keyCode;
        KeyQueue keys = KeyQueue.CHOICE.get();
        ClickRoute.Choice route = ClickRoute.choose(options.getRoute(), key, pointer.available(),
                MouseQueue.CHOICE.get() != null, keys != null && (!key || keys.reaches(code)), held.focusEmulatedLost());
        if (shift) {
            fields.put("keys", "shift");
        }
        final GuiScreen screen = info.screen;
        final Slot clicked = slot;
        if (ClickRoute.QUEUE.equals(route.route)) {
            Map<String, String> queued = new LinkedHashMap<String, String>(fields);
            queued.put("route", ClickRoute.QUEUE);
            endHover(mc);
            final int px = x;
            final int py = y;
            final int pressed = button;
            final int hotbarKey = options.getHotbarKey();
            click = QueuedScreenClick.start(mc, pointer, screen, x, y, button, key ? code : 0, shift, clickKeys,
                    queued, new QueuedScreenClick.Done() {
                        @Override
                        public void finished(String result, String reason, Map<String, String> out) {
                            finishClick(mc, outcome, info.screenName(), screen, clicked, result, reason, out);
                        }

                        @Override
                        public void notPressed(String fallback, String detail) {
                            // Nothing went in through the queue: the click goes the direct way now.
                            Map<String, String> direct = new LinkedHashMap<String, String>(fields);
                            if (detail != null) {
                                direct.put("detail", detail);
                            }
                            clickDirect(mc, outcome, info, clicked, px, py, pressed, shift, key, code, hotbarKey,
                                    clickKeys, fallback, direct);
                        }
                    });
            if (click != null) {
                return;
            }
            route = ClickRoute.pointerFailed();
        }
        clickDirect(mc, outcome, info, slot, x, y, button, shift, key, code, options.getHotbarKey(), clickKeys,
                route.fallback, fields);
    }

    /**
     * The click through the screen's own handlers, as before the queue existed: the handlers called
     * in this tick, with Shift or a button or point click's keys held for the call only, and a
     * number key typed over the slot set as the hovered one.
     *
     * @param keys a button or point click's modifier keys; null for none
     */
    private void clickDirect(Minecraft mc, Outcome outcome, ScreenReader.Info info, Slot slot, int x, int y, int button,
                             boolean shift, boolean key, int keyCode, int hotbarKey, ClickKeys keys, String fallback,
                             Map<String, String> fields) {
        if (!ScreenClicker.available()) {
            fields.put("detail", String.valueOf(ScreenClicker.failure()));
            refuse(mc, outcome, RouteState.REASON_ROUTE_UNAVAILABLE, fields);
            return;
        }
        if (key && !ScreenClicker.canHover()) {
            fields.put("detail", "noHoveredSlot");
            refuse(mc, outcome, RouteState.REASON_ROUTE_UNAVAILABLE, fields);
            return;
        }
        fields.put("route", ClickRoute.DIRECT);
        if (fallback != null) {
            fields.put("fallback", fallback);
        }
        GuiScreen screen = info.screen;
        try {
            if (key) {
                typeOver(mc, (GuiContainer) screen, slot, hotbarKey, keyCode);
            } else if (shift) {
                // Held for the call only: a modifier kept down across a tick could set off another
                // mod's own shortcut that reads the real keyboard.
                final int cx = x;
                final int cy = y;
                final GuiScreen target = screen;
                ModifierKeys.during(ModifierKeys.codes("shift"), new Callable<Void>() {
                    @Override
                    public Void call() throws Exception {
                        ScreenClicker.click(target, cx, cy, ScreenClicker.LEFT);
                        return null;
                    }
                });
            } else if (keys != null) {
                // The screen's handlers are this one call, so the keys are down for it alone and
                // go up right after, also when a handler throws, or as soon as it changes screens.
                final int cx = x;
                final int cy = y;
                final int pressed = button;
                final GuiScreen target = screen;
                // Known to the screen-opening hook while the call runs, so a screen the button
                // opens or closes finds the keys already up, as on the queued route.
                directKeys = keys;
                try {
                    keys.during(() -> {
                        ScreenClicker.click(target, cx, cy, pressed);
                        return null;
                    });
                } finally {
                    directKeys = null;
                }
            } else {
                ScreenClicker.click(screen, x, y, button);
            }
        } catch (Exception failure) {
            if (keys != null) {
                keys.putSeen(fields);
            }
            outcome.finish("failed", failure.getClass().getSimpleName(), info.screenName(),
                    PlayerInput.screenName(mc.currentScreen), fields);
            return;
        }
        if (keys != null) {
            keys.putSeen(fields);
        }
        finishClick(mc, outcome, info.screenName(), screen, slot, "done", null, fields);
    }

    /**
     * A click's record, either route: after a click that went ahead, the slot's item and the
     * stack on the cursor, as this client's copy of the game predicts them (the server's records
     * say what it kept); a world step's outcome then asks its picture.
     */
    private void finishClick(Minecraft mc, Outcome outcome, String screenName, GuiScreen screen, Slot slot,
                             String result, String reason, Map<String, String> fields) {
        if ("done".equals(result) && mc.player != null) {
            if (slot != null) {
                fields.put("item", ScreenReader.itemName(slot.getStack()));
                fields.put("count", String.valueOf(slot.getStack().isEmpty() ? 0 : slot.getStack().getCount()));
            }
            if (screen instanceof GuiContainer) {
                ItemStack cursor = mc.player.inventory.getItemStack();
                fields.put("cursor", ScreenReader.itemName(cursor));
                fields.put("cursorCount", String.valueOf(cursor.isEmpty() ? 0 : cursor.getCount()));
            }
        }
        outcome.finish(result, reason, screenName, PlayerInput.screenName(mc.currentScreen), fields);
    }

    /** A running hover ends as the next action took the pointer. */
    private void endHover(Minecraft mc) {
        if (hover != null) {
            HoverStep running = hover;
            hover = null;
            running.cutShort(mc, REASON_NEXT_ACTION);
        }
    }

    /**
     * Holds the game's pointer at a point of the open screen for its ticks, with its modifier keys
     * held throughout when it names any; the hover itself keeps what is drawn, takes the picture
     * and ends with its own record. Modifier keys this game's key state cannot hold are refused
     * {@code modifierUnavailable}, as a tooltip's are.
     *
     * @param reportPicture whether the picture is a world step's, which a server new enough is told of
     * @param started       run once the first frame was drawn with the pointer in place
     */
    private void hover(Minecraft mc, ScreenOptions options, long pictureStamp, boolean reportPicture,
                       String requestKey, String requestValue, final Outcome outcome, final Runnable started) {
        GuiScreen open = mc.currentScreen;
        Map<String, String> fields = new LinkedHashMap<String, String>();
        String refusal = ScreenTargets.screenRefusal(hierarchy(open), options.getExpect());
        if (refusal != null) {
            outcome.finish("refused", refusal, PlayerInput.screenName(open), null, fields);
            return;
        }
        if (!options.modifierKeys().isEmpty() && !HeldModifiers.available()) {
            fields.put("keys", options.modifierKeys());
            outcome.finish("refused", PlayerActionGate.REASON_MODIFIER_UNAVAILABLE, PlayerInput.screenName(open), null,
                    fields);
            return;
        }
        if (!pointer.available()) {
            putDetail(fields, pointer.takeFailureName());
            outcome.finish("refused", RouteState.REASON_ROUTE_UNAVAILABLE, PlayerInput.screenName(open), null, fields);
            return;
        }
        endHover(mc);
        final String screenName = PlayerInput.screenName(open);
        hover = HoverStep.start(mc, pointer, open, options, pictureStamp, reportPicture, screenshots,
                held.focused(), held.focusLosses(), requestKey, requestValue, new HoverStep.Done() {
                    @Override
                    public void started() {
                        started.run();
                    }

                    @Override
                    public void finished(String result, String reason, Map<String, String> out) {
                        outcome.finish(result, reason, screenName,
                                PlayerInput.screenName(Minecraft.getMinecraft().currentScreen), out);
                    }
                });
    }

    /**
     * The first answer of a hover in a world, which lets {@code wait=started} go on while the
     * hover lasts. Only for a server that takes two answers from a hover: an older one drops the
     * first.
     */
    private void hoverStarted(Minecraft mc, Asked asked, ScreenOptions options) {
        if (!records.serverIsAtLeast(ToolkitChannel.VERSION_1_15_0)) {
            return;
        }
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("x", String.valueOf(options.getX()));
        fields.put("y", String.valueOf(options.getY()));
        records.finish(mc, asked, "started", null, PlayerInput.screenName(mc.currentScreen), null, fields);
    }

    /**
     * Parks the pointer at the open screen's first free corner, where nothing listed draws a
     * tooltip or a highlight, or gives it back to the person's position.
     */
    private void pointer(Minecraft mc, ScreenOptions options, String requestKey, String requestValue,
                         Outcome outcome) {
        GuiScreen open = mc.currentScreen;
        String screenName = PlayerInput.screenName(open);
        Map<String, String> fields = new LinkedHashMap<String, String>();
        if (ScreenOptions.RELEASE.equals(options.getPointerAction())) {
            // Let go before a running hover ends, so this record names the hold it ended, the
            // hover's included; the hover then reads how its hold was let go.
            Boolean restored = pointer.release();
            endHover(mc);
            fields.put("wasHeld", String.valueOf(restored != null));
            fields.put("restored", String.valueOf(Boolean.TRUE.equals(restored)));
            writePointer("released", null, fields, requestKey, requestValue);
            outcome.finish("done", null, screenName, null, fields);
            return;
        }
        endHover(mc);
        if (open == null) {
            outcome.finish("refused", ScreenTargets.REASON_NO_SCREEN, screenName, null, fields);
            return;
        }
        if (!pointer.available()) {
            putDetail(fields, pointer.takeFailureName());
            outcome.finish("refused", RouteState.REASON_ROUTE_UNAVAILABLE, screenName, null, fields);
            return;
        }
        int[] corner = HoverStep.parkingPoint(mc, open);
        if (corner == null) {
            fields.put("parked", "false");
            writePointer("parked", ScreenTargets.REASON_NO_FREE_POINT, fields, requestKey, requestValue);
            outcome.finish("failed", ScreenTargets.REASON_NO_FREE_POINT, screenName, null, fields);
            return;
        }
        long id = pointer.hold(mc, open, corner[0], corner[1], true);
        fields.put("parked", String.valueOf(id != 0));
        fields.put("x", String.valueOf(corner[0]));
        fields.put("y", String.valueOf(corner[1]));
        if (id == 0) {
            putDetail(fields, pointer.takeFailureName());
            writePointer("parked", RouteState.REASON_ROUTE_UNAVAILABLE, fields, requestKey, requestValue);
            outcome.finish("failed", RouteState.REASON_ROUTE_UNAVAILABLE, screenName, null, fields);
            return;
        }
        writePointer("parked", null, fields, requestKey, requestValue);
        outcome.finish("done", null, screenName, null, fields);
    }

    /**
     * Types the step's text or editing key into the open screen: through the keyboard queue, one
     * character or key a tick, or through the screen's own key handling when asked or when the
     * queue cannot be used. The step writes its {@code TYPE} record when it ends.
     */
    private void type(final Minecraft mc, ScreenOptions options, final String requestKey, final String requestValue,
                      final Outcome outcome) {
        final GuiScreen open = mc.currentScreen;
        final String screenName = PlayerInput.screenName(open);
        Map<String, String> fields = new LinkedHashMap<String, String>();
        if (open == null) {
            outcome.finish("refused", ScreenTargets.REASON_NO_SCREEN, screenName, null, fields);
            return;
        }
        ClickRoute.Choice route = TypeStep.route(options.getRoute(), KeyQueue.CHOICE.get() != null,
                held.focusEmulatedLost());
        if (ClickRoute.DIRECT.equals(route.route) && !ScreenClicker.available()) {
            putDetail(fields, ScreenClicker.failure());
            outcome.finish("refused", RouteState.REASON_ROUTE_UNAVAILABLE, screenName, null, fields);
            return;
        }
        boolean text = options.getTypeKey().isEmpty();
        typing = TypeStep.start(new LiveTyping(mc, open), open, text ? options.getText() : null,
                options.getTypeKey(), options.getTimes(), route, (result, reason, out) -> {
                    LogRecord record = LogRecord.of(EventType.TYPE).add("side", "CLIENT").add("screen", screenName)
                            .add("result", result).add("reason", reason);
                    for (Map.Entry<String, String> field : out.entrySet()) {
                        record.add(field.getKey(), field.getValue());
                    }
                    ToolkitLog.write(record.add(requestKey, requestValue));
                    outcome.finish(result, reason, screenName, PlayerInput.screenName(mc.currentScreen), out);
                });
    }

    /**
     * Opens the config screen the mod offers, as its Config button in the Mods list does (see
     * {@link ConfigScreens#open}), and writes {@code CONFIG_SCREEN} once it showed.
     */
    private void config(final Minecraft mc, ScreenOptions options, String requestKey, String requestValue,
                        Outcome outcome) {
        String before = PlayerInput.screenName(mc.currentScreen);
        String modId = options.getModId();
        ConfigScreens.Opened opened = ConfigScreens.open(ConfigScreens.LOADED, modId, new ConfigScreens.Game() {
            @Override
            public GuiScreen currentScreen() {
                return mc.currentScreen;
            }

            @Override
            public boolean containerOpen() {
                return mc.currentScreen instanceof GuiContainer && mc.player != null;
            }

            @Override
            public void closeContainer() {
                mc.player.closeScreen();
            }

            @Override
            public void display(GuiScreen screen) {
                mc.displayGuiScreen(screen);
            }
        });
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("modid", modId);
        if (opened.closedContainer) {
            fields.put("closedContainer", "true");
        }
        if (opened.detail != null) {
            fields.put("detail", opened.detail);
        }
        String showing = opened.screen == null ? null : PlayerInput.screenName(mc.currentScreen);
        if ("done".equals(opened.result)) {
            // The screen made and the one showing differ when another mod replaced it as it opened.
            LogRecord record = LogRecord.of(EventType.CONFIG_SCREEN).add("side", "CLIENT").add("modid", modId)
                    .add("screen", opened.screen.getClass().getName()).add("parent", before).add("showing", showing);
            if (opened.closedContainer) {
                record.add("closedContainer", "true");
            }
            ToolkitLog.write(record.add(requestKey, requestValue));
        }
        outcome.finish(opened.result, opened.reason, before, showing, fields);
    }

    /** The running game for typing: the open screen, the keyboard queue, the screen's key handling. */
    private static final class LiveTyping implements TypeStep.Game {
        private final Minecraft mc;
        /** The screen typed into; its focused field is read only while it is still the open one. */
        private final GuiScreen screen;

        LiveTyping(Minecraft mc, GuiScreen screen) {
            this.mc = mc;
            this.screen = screen;
        }

        @Override
        public Object currentScreen() {
            return mc.currentScreen;
        }

        @Override
        public boolean reaches(int keyCode) {
            KeyQueue keys = KeyQueue.CHOICE.get();
            return keys != null && keys.reaches(keyCode);
        }

        @Override
        public boolean queueKey(final int keyCode, final char character, final boolean down) {
            return KeyQueue.CHOICE.add(queue -> queue.addTyped(keyCode, character, down));
        }

        @Override
        public String queueFailure() {
            return KeyQueue.CHOICE.state().takeFailureName();
        }

        @Override
        public void typeDirect(char character, int keyCode) throws Exception {
            ScreenClicker.type(mc.currentScreen, character, keyCode);
        }

        @Override
        public String fieldText() {
            return mc.currentScreen == screen ? ScreenReader.focusedFieldText(screen) : null;
        }
    }

    /** The {@code POINTER} record of a park or a release. */
    private static void writePointer(String action, String reason, Map<String, String> fields, String requestKey,
                                     String requestValue) {
        LogRecord record = LogRecord.of(EventType.POINTER).add("side", "CLIENT").add("action", action)
                .add("reason", reason);
        for (Map.Entry<String, String> field : fields.entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
        ToolkitLog.write(record.add(requestKey, requestValue));
    }

    private static void putDetail(Map<String, String> fields, String failure) {
        if (failure != null) {
            fields.put("detail", failure);
        }
    }

    private static List<String> hierarchy(GuiScreen screen) {
        return screen == null ? Collections.<String>emptyList() : ScreenReader.hierarchy(screen.getClass());
    }

    /** A number key over a slot: the slot set as the hovered one, then the key typed, as with the mouse over it. */
    private static void typeOver(Minecraft mc, GuiContainer screen, Slot slot, int hotbarKey, int keyCode)
            throws Exception {
        ScreenClicker.hover(screen, slot);
        ScreenClicker.type(screen, (char) ('0' + hotbarKey), keyCode);
    }

    /** The wheel, notch by notch, through the mouse library's queue: the screen reads it as a real wheel. */
    private void scroll(Minecraft mc, Asked asked, ScreenOptions options) {
        ScreenReader.Info info = ScreenReader.read(mc, mc.currentScreen);
        Map<String, String> fields = new LinkedHashMap<String, String>();
        String refusal = ScreenTargets.screenRefusal(info.hierarchy, options.getExpect());
        if (refusal != null) {
            refuse(mc, asked, refusal, fields);
            return;
        }
        MouseQueue queue = MouseQueue.CHOICE.get();
        if (queue == null) {
            String failure = MouseQueue.CHOICE.state().takeFailureName();
            if (failure != null) {
                fields.put("detail", failure);
            }
            refuse(mc, asked, RouteState.REASON_ROUTE_UNAVAILABLE, fields);
            return;
        }
        int notches = options.getAmount();
        int step = notches > 0 ? 1 : -1;
        try {
            for (int i = 0; i < Math.abs(notches); i++) {
                queue.wheel(step);
            }
        } catch (RuntimeException failure) {
            MouseQueue.CHOICE.failed(failure);
            records.finish(mc, asked, "failed", failure.getClass().getSimpleName(), info.screenName(), null, fields);
            return;
        }
        fields.put("route", HeldInputs.ROUTE_QUEUE);
        fields.put("notches", String.valueOf(notches));
        records.screenshotAfter(asked, fields);
        records.finish(mc, asked, "done", null, info.screenName(), null, fields);
    }

    /** The tooltip of a slot of the open container, drawn over it while the container stays open. */
    private void tooltip(Minecraft mc, Asked asked, ScreenOptions options) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        GuiScreen open = mc.currentScreen;
        String screenName = PlayerInput.screenName(open);
        if (!(open instanceof GuiContainer)) {
            if (options.getSlotItem().isEmpty()) {
                fields.put("slot", String.valueOf(options.getSlot()));
            }
            refuse(mc, asked, ScreenTargets.REASON_NO_SCREEN, fields);
            return;
        }
        GuiContainer container = (GuiContainer) open;
        ScreenReader.Info info = ScreenReader.read(mc, container);
        ScreenTargets.Pick<ScreenTargets.SlotView> pick = pickSlot(info.slots, options, fields);
        if (pick.refusal != null) {
            refuse(mc, asked, pick.refusal, fields);
            return;
        }
        if (pick.found.isEmpty()) {
            refuse(mc, asked, PlayerActionGate.REASON_EMPTY_SLOT, fields);
            return;
        }
        String keys = options.modifierKeys();
        if (!keys.isEmpty() && !ModifierKeys.available()) {
            refuse(mc, asked, PlayerActionGate.REASON_MODIFIER_UNAVAILABLE, fields);
            return;
        }
        final Slot slot = ScreenReader.slot(container, pick.found.number);
        final ItemStack stack = slot.getStack();
        final boolean advanced = options.isAdvanced();
        final GuiContainer screen = container;
        final Minecraft game = mc;
        int[] codes = ModifierKeys.codes(keys);
        fields.put("advanced", String.valueOf(advanced));
        if (!keys.isEmpty()) {
            fields.put("keys", keys);
        }
        fields.put("route", ROUTE_SCREEN);
        int ticks = Math.max(TOOLTIP_TICKS, asked.screenshotDelay() + TOOLTIP_PAST_SCREENSHOT);
        fields.put("showTicks", String.valueOf(ticks));
        final String[] seen = {""};
        List<String> lines;
        try {
            fields.put("item", ScreenReader.itemName(stack));
            fields.put("count", String.valueOf(stack.getCount()));
            lines = ModifierKeys.holding(codes, new Callable<List<String>>() {
                @Override
                public List<String> call() {
                    seen[0] = ModifierKeys.seen();
                    return linesOf(game, screen, stack, advanced);
                }
            });
        } catch (RuntimeException failure) {
            // Another mod's tooltip handler threw: nothing is drawn and the step failed.
            records.finish(mc, asked, "failed", failure.getClass().getSimpleName(), screenName, null,
                    new LinkedHashMap<String, String>());
            return;
        }
        Drawn d = new Drawn(container, slot, advanced, codes, ticks);
        records.screenshotAfter(asked, fields);
        if (drawn != null && drawn.pending != null) {
            // An earlier tooltip asked in the same tick, before any frame drew it.
            writeDrawn(mc, drawn, TooltipCapture.choose(true, null, drawn.built), drawn.builtKeysSeen);
        }
        drawn = d;
        if (tooltipMethod() == null) {
            finishTooltip(mc, asked, fields, TooltipCapture.choose(false, null, lines), seen[0], screenName);
            return;
        }
        // The record waits for the first draw, normally in the frame right after this tick, so
        // it carries the lines as the screen drew them, its own additions included.
        d.pending = asked;
        d.fields = fields;
        d.screenName = screenName;
        d.built = lines;
        d.builtKeysSeen = seen[0];
    }

    /**
     * The lines the open screen's {@code getItemToolTip} builds for the item, in the normal or the
     * advanced form as asked; the player's own F3+H setting comes back right after. A screen that
     * adds lines only while drawing them does not add them here.
     */
    private static List<String> linesOf(Minecraft mc, GuiScreen screen, ItemStack stack, boolean advanced) {
        boolean was = mc.gameSettings.advancedItemTooltips;
        mc.gameSettings.advancedItemTooltips = advanced;
        try {
            return screen.getItemToolTip(stack);
        } finally {
            mc.gameSettings.advancedItemTooltips = was;
        }
    }

    private void refuse(Minecraft mc, Asked asked, String reason, Map<String, String> fields) {
        records.finish(mc, asked, "refused", reason, PlayerInput.screenName(mc.currentScreen), null, fields);
    }

    private static void refuse(Minecraft mc, Outcome outcome, String reason, Map<String, String> fields) {
        outcome.finish("refused", reason, PlayerInput.screenName(mc.currentScreen), null, fields);
    }
}
