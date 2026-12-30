package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mahghuuuls.agenttesttoolkit.client.ClientActionExecutor;
import com.mahghuuuls.agenttesttoolkit.client.PauseNote;
import com.mahghuuuls.agenttesttoolkit.client.ScreenSteps;
import com.mahghuuuls.agenttesttoolkit.client.ScreenshotTaker;
import com.mahghuuuls.agenttesttoolkit.client.WorldLeave;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenClicker;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenReader;
import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;
import com.mahghuuuls.agenttesttoolkit.inbox.HeldRequests;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxFiles;
import com.mahghuuuls.agenttesttoolkit.inbox.RequestForms;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiWorldSelection;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.storage.WorldSummary;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.client.FMLClientHandler;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.io.File;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.util.Arrays;
import com.mahghuuuls.agenttesttoolkit.client.screen.ScreenTargets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The client request channel: a folder an agent drops request files into to drive the client
 * where no world, and so no command inbox, is open.
 *
 * <p>Reads {@code config/devtool/client-inbox/} every 10 client ticks while
 * {@code client.requestChannel} is true, and takes one step at a time on the client thread: at a
 * menu, the menu steps, a description or a picture of the screen, a mod's entry in the Mods
 * list, and a hover of the game's pointer or its park, a click, typing and a mod's config screen, through
 * the world's own screen steps; in a world, leaving to the title screen, quitting, which leaves the
 * world first (see {@link WorldQuit}), and, while a screen pauses single player, closing it and the
 * same screen steps in it, except a mod's config screen. Any other request while a
 * world is open is answered {@code inWorld}, one while a step or a toolkit reconnect is under way
 * {@code busy}. The requests waiting at the first read of a launch were placed before this launch
 * and are refused. Client-only: registered from {@code ClientProxy}, the one place the client
 * classes are referenced, so a dedicated server never loads them.
 */
public final class MenuChannel {

    /** The button state a {@code noButton} refusal carries, in the world record's order. */
    private static final String[] BUTTON_STATE = {"present", "visible", "enabled", "matches"};
    private static final String[] SLOT_STATE = {"matches"};
    private static final String[] NO_STATE = {};

    static final int INTERVAL_TICKS = 10;
    /** How long a step may take: to put the player in the world, or to take its picture. */
    static final long STEP_DEADLINE_MS = 60000L;
    /** And how much longer while an integrated server is starting: a large world loads slowly. */
    static final long WORLD_LOAD_EXTRA_MS = 240000L;
    /** A create or open with no integrated server and no world this many ticks later was aborted. */
    static final int LOAD_ABORT_TICKS = 40;
    static final int DEFAULT_PORT = 25565;
    /** A step not finished by its deadline. */
    static final String REASON_TIMEOUT = "timeout";
    /** The world never started: its start ended back at a menu. */
    public static final String REASON_LOAD_ABORTED = "loadAborted";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    /** The Disconnected screen's title, in the obfuscated game; the helper maps it in a development game. */
    private static final String DISCONNECT_TITLE = "field_146306_a";
    /** The Disconnected screen's message, likewise. */
    private static final String DISCONNECT_MESSAGE = "field_146304_f";
    private static Field disconnectTitle;
    private static Field disconnectMessage;
    private static boolean disconnectFieldsResolved;

    private final ClientActionExecutor actions;
    private final ScreenshotTaker screenshots;
    private final PauseNote pause;
    /** The world's screen steps, which take the channel's hover and pointer the same way. */
    private final ScreenSteps screens;
    private final QuestionWatch questions = new QuestionWatch();
    private int ticks;
    private boolean started;
    /** The key as last seen, so turning it off and on again restarts the channel cleanly. */
    private Boolean lastKey;
    private long startedAtMillis;

    /** The one step under way, or null. */
    private Step step;
    /** A quit was answered: the game is closing. */
    private boolean quitting;
    /** The quit from a world under way, until it has answered. */
    private WorldQuit worldQuit;
    /** Reused ids already said once this launch. */
    private final java.util.Set<String> reportedDuplicates = new java.util.HashSet<String>();
    private static final String STATUS_FILE = "status.json";
    /** The requests that another program holds. */
    private final HeldRequests held = new HeldRequests();
    /** File names already said to be no request. */
    private final InboxFiles.SaidNames refusedNames = new InboxFiles.SaidNames();

    private static final class Step {
        final MenuRequest request;
        final long startedAtMillis = System.currentTimeMillis();
        /** A create, open or connect: done once the player's join has ended ({@link JoinEnded}). */
        final boolean joins;
        /** The step's player joined a world; the answer waits for the joining screens to close. */
        boolean joinSeen;
        /** The join seen was into the world the step asked for, not another one. */
        boolean joinExpected;
        String folder;
        ServerData server;
        /** For {@code connect}: the number to connect to, resolved once, and its port. */
        String literal;
        int port;
        /** For {@code connect}: its attempts, over which this one step stays open; null for any other step. */
        ConnectAttempts attempts;
        /** When the attempt under way began: the step's own start for its first. */
        long attemptAtMillis = startedAtMillis;
        /** When the next attempt begins; 0 while none is waited for. */
        long retryAtMillis;
        int idleTicks;
        /** For {@code mods}: the list being driven. */
        ModListDriver driver;

        Step(MenuRequest request, boolean joins) {
            this.request = request;
            this.joins = joins;
        }
    }

    public MenuChannel(ClientActionExecutor actions, ScreenshotTaker screenshots, PauseNote pause,
                       ScreenSteps screens) {
        this.actions = actions;
        this.screenshots = screenshots;
        this.pause = pause;
        this.screens = screens;
    }

    /** The folder, beside the command inbox's; null before configuration loads. */
    public static File directory() {
        File config = ToolkitConfigLoader.getConfigDirectory();
        return config == null ? null : new File(config, "client-inbox");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        questions.tick(mc);
        if (step != null) {
            advance(mc);
        }
        if (worldQuit != null) {
            worldQuit.tick();
            if (worldQuit.isOver()) {
                worldQuit = null;
            }
        }
        if (++ticks < INTERVAL_TICKS) {
            return;
        }
        ticks = 0;
        File directory = directory();
        if (directory == null) {
            return;
        }
        boolean key = ToolkitConfigLoader.get().isClientRequestChannel();
        if (lastKey == null || lastKey.booleanValue() != key) {
            // A status file from an earlier launch, or from before the key changed, would say
            // something untrue. A channel turned on again starts as at launch.
            lastKey = Boolean.valueOf(key);
            started = false;
            removeStatus(directory);
        }
        if (!key) {
            return;
        }
        InboxFiles files = new InboxFiles(directory);
        if (!started) {
            start(files);
            return;
        }
        poll(mc, files);
    }

    /** The Mods list's details settle over frames, so its picture waits on them. */
    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END && step != null && step.driver != null) {
            step.driver.frame(Minecraft.getMinecraft());
        }
    }

    /** Last of all listeners, so a question is seen as the screen that really opens. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onGuiOpen(GuiOpenEvent event) {
        questions.onGuiOpen(event);
    }

    /** The first read of a launch: everything already waiting was placed before it. */
    private void start(InboxFiles files) {
        started = true;
        startedAtMillis = System.currentTimeMillis();
        refusedNames.clear();
        held.clear();
        files.ensureDirectory();
        for (String id : files.pendingIds()) {
            InboxFiles.Claim claim = files.claim(id);
            if (claim == null) {
                if (!files.isAlreadyClaimed(id)) {
                    held.addLeftover(id);
                }
                reportDuplicate(files, id);
                continue;
            }
            MenuRequest request = MenuRequest.parse(claim.getId(), claim.getContent());
            record("claimed", request, null, null, null);
            refuse(files, request, "placedBeforeStart");
        }
        writeStatus(files.getDirectory());
    }

    private void poll(Minecraft mc, InboxFiles files) {
        List<String> pending = files.pendingIds();
        held.keepOnly(pending);
        reportRefusedNames(files);
        for (String id : pending) {
            if (quitting) {
                // The game is closing: the rest stay unread, and the next launch refuses them.
                return;
            }
            InboxFiles.Claim claim = files.claim(id);
            if (claim == null) {
                reportDuplicate(files, id);
                if (!files.isAlreadyClaimed(id) && held.refused(id, System.currentTimeMillis())) {
                    // It still waits and has no answer.
                    ToolkitLog.write(LogRecord.of(EventType.MENU_STEP).add("side", "CLIENT").add("action", "waiting")
                            .add("id", id).add("reason", HeldRequests.REASON));
                }
                continue;
            }
            MenuRequest request = MenuRequest.parse(claim.getId(), claim.getContent());
            record("claimed", request, null, null, null);
            if (held.taken(id)) {
                refuse(files, request, "placedBeforeStart");
                continue;
            }
            String kind = request.getStep();
            ChannelAnswer.Answer answer = ChannelAnswer.of(kind, step != null,
                    actions.isOnReconnect() || worldQuit != null, mc.world != null, isJoining(mc.currentScreen),
                    ChannelAnswer.pausedSinglePlayer(mc.world != null, mc.getIntegratedServer() != null,
                            pause.isPaused()));
            if (!request.isAccepted()) {
                refuse(files, request, request.getRefusal(), request.getDetail());
            } else if (answer == ChannelAnswer.Answer.BUSY) {
                refuse(files, request, "busy");
            } else if (answer == ChannelAnswer.Answer.CLOSE) {
                // A person's Esc on a screen that pauses the game, which stops the command
                // inbox's own reading.
                close(mc, files, request);
            } else if (answer == ChannelAnswer.Answer.LEAVE_WORLD) {
                leaveWorld(mc, files, request);
            } else if (answer == ChannelAnswer.Answer.NOT_IN_WORLD) {
                refuse(files, request, "notInWorld", "screen=" + screenName(mc.currentScreen));
            } else if (answer == ChannelAnswer.Answer.PAUSED_SCREEN) {
                // The paused game runs no bundle step and no inbox request: the channel works on
                // the screen that pauses it, as on a menu.
                takeScreenStep(mc, files, request, true);
            } else if (answer == ChannelAnswer.Answer.IN_WORLD) {
                // In a world the command inbox is the channel. The detail says whether a screen
                // pauses the game, which is why a command-inbox request may get no answer.
                refuse(files, request, "inWorld", pauseDetail(mc));
            } else if (MenuRequest.CLOSE.equals(kind)) {
                refuse(files, request, ConfirmScreens.REASON_NOT_PAUSED, pauseDetail(mc));
            } else if (MenuRequest.MODS.equals(kind) && !ModListDriver.isLoaded(request.getArgs().get(0))) {
                refuse(files, request, ModListDriver.REASON_NOT_FOUND);
            } else if (isShown(kind) ? !canShow(mc) : !isAtMenu(mc)) {
                refuse(files, request, "busy");
            } else if (MenuRequest.MODS.equals(kind) && !(mc.currentScreen instanceof GuiMainMenu)) {
                refuse(files, request, ModListDriver.REASON_NOT_TITLE_SCREEN, "screen=" + screenName(mc.currentScreen));
            } else {
                begin(mc, files, request);
            }
        }
    }

    /**
     * The steps that only read, picture or point at the screen, which may also be taken on the old
     * save's question.
     */
    private static boolean isShown(String kind) {
        return MenuRequest.SCREEN.equals(kind) || MenuRequest.SCREENSHOT.equals(kind)
                || MenuRequest.HOVER.equals(kind) || MenuRequest.POINTER.equals(kind);
    }

    /** A connecting, loading or terrain screen: a world is being joined, as right after a join. */
    static boolean isJoining(GuiScreen screen) {
        return screen instanceof GuiConnecting || screen instanceof net.minecraft.client.gui.GuiScreenWorking
                || screen instanceof net.minecraft.client.gui.GuiDownloadTerrain;
    }

    /**
     * A quit or a leave while a world is open: the toolkit's own leave, the answer once the world
     * is left, then, for a quit, the game closes. After a leave the next request is read as at any
     * menu. The game stays open when the leave cannot start or runs out of time.
     */
    private void leaveWorld(final Minecraft mc, final InboxFiles files, final MenuRequest request) {
        final boolean paused = mc.isGamePaused();
        worldQuit = WorldQuit.start(MenuRequest.QUIT.equals(request.getStep()), new WorldQuit.Game() {
            @Override
            public long nowMillis() {
                return System.currentTimeMillis();
            }

            @Override
            public boolean startLeave(WorldLeave.Left left) {
                return actions.startChannelLeave(mc, left);
            }

            @Override
            public void cancelLeave() {
                actions.cancelChannelLeave();
            }

            @Override
            public void answer(String outcome, String reason, Map<String, String> fields) {
                Map<String, String> all = new LinkedHashMap<String, String>(fields);
                all.put("paused", String.valueOf(paused));
                record(outcome, request, reason, null, all);
                MenuResult result = "done".equals(outcome) ? MenuResult.done(request)
                        : MenuResult.failed(request, reason);
                for (Map.Entry<String, String> field : all.entrySet()) {
                    result.with(field.getKey(), field.getValue());
                }
                result.writeTo(files.getDirectory());
            }

            @Override
            public String screen() {
                return mc.currentScreen == null ? null : mc.currentScreen.getClass().getName();
            }

            @Override
            public void shutdown() {
                quitting = true;
                removeStatus(files.getDirectory());
                mc.shutdown();
            }
        });
        if (worldQuit == null) {
            // Another of the toolkit's steps on this client holds the world: said, and the agent asks again.
            refuse(files, request, "busy");
            return;
        }
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("paused", String.valueOf(paused));
        record("started", request, null, null, fields);
    }

    /** Whether the game is paused, and the screen open, for a refusal's detail. */
    private String pauseDetail(Minecraft mc) {
        return "paused=" + mc.isGamePaused()
                + (mc.currentScreen == null ? "" : " screen=" + mc.currentScreen.getClass().getName());
    }

    /** Says once per start of the channel that a file here is no request, as the inboxes do. */
    private void reportRefusedNames(InboxFiles files) {
        for (String name : files.refusedNames()) {
            if (refusedNames.first(name)) {
                ToolkitLog.write(LogRecord.of(EventType.MENU_STEP)
                        .add("side", "CLIENT")
                        .add("action", "ignored")
                        .add("file", name)
                        .add("reason", InboxFiles.SaidNames.REASON)
                        .add("limitReached", refusedNames.limitReached() ? "true" : null));
            }
        }
    }

    /**
     * As the command inbox: a reused id never runs, and is said once per launch, with no result
     * file, which would overwrite the earlier answer.
     */
    private void reportDuplicate(InboxFiles files, String id) {
        if (files.isAlreadyClaimed(id) && reportedDuplicates.add(id)) {
            ToolkitLog.write(LogRecord.of(EventType.MENU_STEP)
                    .add("side", "CLIENT")
                    .add("action", "refused")
                    .add("id", id)
                    .add("reason", "duplicateId"));
        }
    }

    /**
     * No world, no integrated server, no connection, and a screen that is a menu: not one of
     * connecting or loading, and not one of the questions a world asks as it opens, which wait
     * for a person. Unlike the reconnect's rejoin, the screen of a lost connection counts as a
     * menu here: it stays until someone clicks, and the channel must not wait on it.
     */
    static boolean isAtMenu(Minecraft mc) {
        if (!isOutsideWorld(mc) || mc.currentScreen == null) {
            return false;
        }
        Class<?> screen = mc.currentScreen.getClass();
        if (GuiDisconnected.class.isAssignableFrom(screen)) {
            return true;
        }
        return ClientActionExecutor.isMenuScreen(screen) && !ConfirmScreens.isQuestion(ScreenReader.hierarchy(screen));
    }

    /**
     * Where a screen may be read or pictured: at a menu, and also on the old save's question,
     * an ordinary screen where the game keeps ticking and drawing while it waits for a person.
     */
    private static boolean canShow(Minecraft mc) {
        return isAtMenu(mc) || (isOutsideWorld(mc) && mc.currentScreen != null
                && ConfirmScreens.isOldSave(ScreenReader.hierarchy(mc.currentScreen.getClass())));
    }

    /** No world, no integrated server and no connection. */
    private static boolean isOutsideWorld(Minecraft mc) {
        return mc.world == null && mc.getIntegratedServer() == null && mc.getConnection() == null;
    }

    private void begin(Minecraft mc, InboxFiles files, MenuRequest request) {
        String kind = request.getStep();
        if (MenuRequest.QUIT.equals(kind)) {
            quitting = true;
            Map<String, String> fields = new LinkedHashMap<String, String>();
            fields.put("leftWorld", "false");
            record("done", request, null, null, fields);
            MenuResult.done(request).with("leftWorld", "false").writeTo(files.getDirectory());
            removeStatus(files.getDirectory());
            mc.shutdown();
            return;
        }
        if (takeScreenStep(mc, files, request, false)) {
            return;
        }
        if (MenuRequest.MODS.equals(kind)) {
            mods(mc, request);
        } else if (MenuRequest.CREATE.equals(kind)) {
            create(mc, files, request);
        } else if (MenuRequest.OPEN.equals(kind)) {
            open(mc, files, request);
        } else {
            connect(mc, files, request);
        }
    }

    /**
     * A step on the open screen (a description, a picture, a hover, the pointer, a click, typing, a
     * config screen), at a menu or, with {@code paused}, on the screen that pauses single player,
     * where every answer and record of it adds {@code paused=true}; false for another step.
     */
    private boolean takeScreenStep(Minecraft mc, InboxFiles files, MenuRequest request, boolean paused) {
        String kind = request.getStep();
        if (MenuRequest.SCREEN.equals(kind)) {
            describe(mc, files, request, paused);
        } else if (MenuRequest.HOVER.equals(kind) || MenuRequest.POINTER.equals(kind) || MenuRequest.CLICK.equals(kind)
                || MenuRequest.TYPE.equals(kind) || MenuRequest.CONFIG.equals(kind)) {
            screenStep(mc, files, request, paused);
        } else if (MenuRequest.SCREENSHOT.equals(kind)) {
            picture(mc, request, paused);
        } else {
            return false;
        }
        return true;
    }

    /** {@code SCREEN_INFO} and its buttons and slots, then the answer; changes nothing. */
    private void describe(Minecraft mc, InboxFiles files, MenuRequest request, boolean paused) {
        ScreenReader.Info info = ScreenReader.read(mc, mc.currentScreen);
        ScreenReader.write(info, "id", request.getId());
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("screen", info.screenName());
        if (info.screen != null) {
            fields.putAll(ScreenReader.summary(info));
        }
        ChannelAnswer.markPaused(fields, paused);
        record("done", request, null, null, fields);
        MenuResult result = MenuResult.done(request);
        for (Map.Entry<String, String> field : fields.entrySet()) {
            result.with(field.getKey(), field.getValue());
        }
        result.writeTo(files.getDirectory());
    }

    /**
     * A picture of the menu on screen, by the screenshot command's rules; its file is numbered
     * by the wall clock, since no world tick runs here. The answer waits for the capture.
     */
    private void picture(Minecraft mc, MenuRequest request, boolean paused) {
        final Step s = new Step(request, false);
        step = s;
        final Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("screen", screenName(mc.currentScreen));
        ChannelAnswer.markPaused(fields, paused);
        record("started", request, null, null, fields);
        ScreenshotRequest picture = new ScreenshotRequest(request.getArgs().get(0), 0, System.currentTimeMillis(),
                request.getHide());
        screenshots.takeLocal(picture, new ScreenshotTaker.Taken() {
            @Override
            public void taken(boolean saved, String file, String reason) {
                if (step != s) {
                    return;
                }
                if (file != null) {
                    fields.put("file", file);
                }
                finish(s, saved ? "done" : "failed", saved ? null : reason, fields);
            }
        });
    }

    /**
     * A hover, the pointer's park or release, a click, typing, or a mod's config screen, through
     * the world's own screen steps; the answer comes when the step ends, a hover's after its ticks,
     * a queued click's after its release and typing's after its last character.
     */
    private void screenStep(Minecraft mc, final InboxFiles files, final MenuRequest request, final boolean paused) {
        final Step s = new Step(request, false);
        step = s;
        screens.takeAtMenu(mc, request.getScreenOptions(), request.getId(), new ScreenSteps.Outcome() {
            @Override
            public void finish(String result, String reason, String screen, String showing,
                               Map<String, String> fields) {
                if (step != s) {
                    return;
                }
                Map<String, String> out = new LinkedHashMap<String, String>();
                out.put("screen", screen);
                if (showing != null) {
                    out.put("showing", showing);
                }
                out.putAll(fields);
                ChannelAnswer.markPaused(out, paused);
                if ("refused".equals(result)) {
                    step = null;
                    refuse(files, request, reason, out.get("detail"), paused, refusedState(reason, out));
                    return;
                }
                MenuChannel.this.finish(s, "done".equals(result) ? "done" : "failed", reason, out);
            }
        });
        if (step == s) {
            Map<String, String> started = new LinkedHashMap<String, String>();
            ChannelAnswer.markPaused(started, paused);
            // Still under way, as a hover is for its ticks, a queued click until its release and
            // typing for its characters; a park, a release, a config screen, a direct click or a
            // refusal has answered already.
            record("started", request, null, null, started);
        }
    }

    /** A mod's entry in the Mods list; the driver answers once it is back at the title screen. */
    private void mods(Minecraft mc, MenuRequest request) {
        final Step s = new Step(request, false);
        step = s;
        record("started", request, null, null, null);
        s.driver = new ModListDriver(request, screenshots, new ModListDriver.Done() {
            @Override
            public void finished(String outcome, String reason, Map<String, String> fields) {
                if (step == s) {
                    finish(s, outcome, reason, fields);
                }
            }
        });
        s.driver.open(mc);
    }

    /**
     * Esc on a screen that pauses single player, as a person's key: the screen's own key handler
     * with Esc, so a screen that does something of its own on Esc does it. A screen that asks a
     * person to decide is left for them.
     */
    private void close(Minecraft mc, InboxFiles files, MenuRequest request) {
        GuiScreen screen = mc.currentScreen;
        List<String> hierarchy = screen == null ? Collections.<String>emptyList()
                : ScreenReader.hierarchy(screen.getClass());
        String refusal = ConfirmScreens.closeRefusal(pause.isPaused(), hierarchy, request.getArgs().get(0));
        if (refusal != null) {
            refuse(files, request, refusal, pauseDetail(mc));
            return;
        }
        if (!ScreenClicker.available()) {
            // Said as the screen steps say it, rather than failing on a handler that is not there.
            refuse(files, request, ConfirmScreens.REASON_ROUTE_UNAVAILABLE, String.valueOf(ScreenClicker.failure()));
            return;
        }
        String before = screenName(screen);
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("screen", before);
        try {
            ScreenClicker.type(screen, (char) 0, ScreenClicker.KEY_ESCAPE);
        } catch (Exception failure) {
            fields.put("showing", screenName(mc.currentScreen));
            String reason = failure.getClass().getSimpleName();
            record("failed", request, reason, null, fields);
            MenuResult.failed(request, reason).with("screen", before).with("showing", fields.get("showing"))
                    .writeTo(files.getDirectory());
            return;
        }
        fields.put("showing", screenName(mc.currentScreen));
        record("done", request, null, null, fields);
        MenuResult.done(request).with("screen", before).with("showing", fields.get("showing"))
                .writeTo(files.getDirectory());
    }

    private void create(Minecraft mc, InboxFiles files, MenuRequest request) {
        String name = request.getArgs().get(0);
        WorldOptions options = WorldOptions.parse(request.getArgs().subList(1, request.getArgs().size()));
        String unknown = options.checkRegistry(id -> Block.REGISTRY.containsKey(new ResourceLocation(id)),
                biome -> net.minecraft.world.biome.Biome.getBiome(biome) != null);
        if (unknown != null) {
            refuse(files, request, MenuRequest.REASON_BAD_ARGUMENTS, unknown);
            return;
        }
        String folder = SaveFolders.folderFor(name);
        File saves = new File(mc.gameDir, "saves");
        if (!SaveFolders.isFree(folder, f -> new File(saves, f).exists())) {
            refuse(files, request, "exists", null);
            return;
        }
        WorldType type = WorldType.byName(options.getType());
        GameType mode = GameType.getByName(options.getMode());
        if (type == null || mode == null) {
            // Checked by WorldOptions; said rather than created as something else.
            refuse(files, request, MenuRequest.REASON_BAD_ARGUMENTS, "unknownTypeOrMode");
            return;
        }
        Long seed = options.seed();
        WorldSettings settings = new WorldSettings(seed == null ? new Random().nextLong() : seed.longValue(),
                mode, options.isStructures(), false, type);
        if (options.getFlat() != null) {
            settings.setGeneratorOptions(options.getFlat());
        }
        if (options.isCheats()) {
            settings.enableCommands();
        }
        if (options.isBonusChest()) {
            settings.enableBonusChest();
        }
        step = new Step(request, true);
        step.folder = folder;
        record("started", request, null, folder, null);
        // As the Create button does: the world type's own hook, then the launch.
        try {
            type.onGUICreateWorldPress();
            mc.launchIntegratedServer(folder, name, settings);
        } catch (net.minecraftforge.fml.common.StartupQuery.AbortedException e) {
            // FML aborts a start this way; the open path catches the same inside FML. Anything
            // else is a real crash and goes on to the game's crash report.
            finish(step, "failed", REASON_LOAD_ABORTED, abortFields());
        }
    }

    private void open(Minecraft mc, InboxFiles files, MenuRequest request) {
        String folder = request.getArgs().get(0);
        WorldSummary summary = null;
        try {
            if (mc.getSaveLoader().canLoadWorld(folder)) {
                for (WorldSummary candidate : mc.getSaveLoader().getSaveList()) {
                    if (folder.equals(candidate.getFileName())) {
                        summary = candidate;
                        break;
                    }
                }
            }
        } catch (Exception unreadable) {
            summary = null;
        }
        if (summary == null) {
            refuse(files, request, "notFound", null);
            return;
        }
        if (summary.askToOpenWorld()) {
            refuse(files, request, "newerVersion", null);
            return;
        }
        final Step s = new Step(request, true);
        step = s;
        s.folder = folder;
        record("started", request, null, folder, null);
        // Armed for this one open: a question it shows is reported or answered as it asks.
        questions.arm(request, new QuestionWatch.Owner() {
            @Override
            public void reported(String kind, String text) {
                if (step == s) {
                    Map<String, String> fields = new LinkedHashMap<String, String>();
                    fields.put("question", kind);
                    fields.put("text", text);
                    finish(s, "failed", QuestionWatch.REASON_QUESTION, fields);
                }
            }

            @Override
            public void cancelled(String kind) {
                if (step == s) {
                    Map<String, String> fields = new LinkedHashMap<String, String>();
                    fields.put("question", kind);
                    finish(s, "failed", QuestionWatch.REASON_CANCELLED, fields);
                }
            }
        });
        FMLClientHandler.instance().tryLoadExistingWorld(new GuiWorldSelection(new GuiMainMenu()), summary);
    }

    private void connect(Minecraft mc, InboxFiles files, MenuRequest request) {
        String[] hostPort = splitHostPort(request.getArgs().get(0));
        if (hostPort == null) {
            refuse(files, request, MenuRequest.REASON_BAD_ARGUMENTS, null);
            return;
        }
        List<InetAddress> addresses;
        try {
            // Resolved once, here; the connection goes to this number, so no later lookup counts.
            addresses = Arrays.asList(InetAddress.getAllByName(hostPort[0]));
        } catch (UnknownHostException | SecurityException e) {
            refuse(files, request, "unknownHost", null);
            return;
        }
        if (!LocalAddresses.allLocal(addresses)) {
            refuse(files, request, "notLocal", null);
            return;
        }
        int port = Integer.parseInt(hostPort[1]);
        String literal = addresses.get(0).getHostAddress();
        step = new Step(request, true);
        step.attempts = new ConnectAttempts(request.getRetries());
        step.literal = literal;
        step.port = port;
        String shown = literal.indexOf(':') >= 0 ? "[" + literal + "]" : literal;
        step.server = new ServerData(hostPort[0], shown + ":" + port, false);
        record("started", request, null, null, null);
        attempt(mc, step);
    }

    /** One attempt of a connect: the game's own connecting screen. */
    private static void attempt(Minecraft mc, Step s) {
        mc.displayGuiScreen(new GuiConnecting(new GuiMultiplayer(new GuiMainMenu()), mc, s.literal, s.port));
        // After the screen's own loadWorld(null), which clears it: a later reconnect needs it.
        mc.setServerData(s.server);
    }

    /**
     * A connect between two attempts: the Disconnected screen of the last one stays until the pause
     * is over. When a person has left that screen, they decided for themselves, so the step ends as
     * a cancelled connection does.
     */
    private void awaitRetry(Minecraft mc, Step s) {
        if (!(mc.currentScreen instanceof GuiDisconnected)) {
            finish(s, "failed", "connectAborted", null);
        } else if (System.currentTimeMillis() >= s.retryAtMillis) {
            s.retryAtMillis = 0L;
            s.idleTicks = 0;
            s.attemptAtMillis = System.currentTimeMillis();
            s.attempts.next();
            attempt(mc, s);
        }
    }

    /**
     * The Disconnected screen came: a connect whose login got no answer waits for its next attempt
     * while it has one, and everything else ends the step.
     */
    private void disconnected(Step s, GuiDisconnected screen) {
        long now = System.currentTimeMillis();
        String title = readText(screen, true);
        boolean noAnswer = s.attempts != null && ConnectAttempts.isNoAnswer(
                net.minecraft.client.resources.I18n.format(ConnectAttempts.TITLE_KEY).equals(title), messageKey(screen));
        if (s.attempts != null && s.attempts.ended(noAnswer, now - s.attemptAtMillis)) {
            s.retryAtMillis = now + ConnectAttempts.PAUSE_MS;
            return;
        }
        Map<String, String> fields = disconnectFields(title, readText(screen, false), now - s.startedAtMillis);
        if (noAnswer) {
            fields.put("cause", ConnectAttempts.CAUSE_NO_ANSWER);
        }
        finish(s, "failed", s.folder == null ? "connectFailed" : "loadFailed", fields);
    }

    /** {@code host}, {@code host:port} or {@code [v6]:port} into host and port, or null. */
    static String[] splitHostPort(String address) {
        String host;
        String port = String.valueOf(DEFAULT_PORT);
        if (address.startsWith("[")) {
            int end = address.indexOf(']');
            if (end < 0) {
                return null;
            }
            host = address.substring(1, end);
            String rest = address.substring(end + 1);
            if (!rest.isEmpty()) {
                if (!rest.startsWith(":")) {
                    return null;
                }
                port = rest.substring(1);
            }
        } else {
            int colon = address.indexOf(':');
            if (colon >= 0) {
                if (address.indexOf(':', colon + 1) >= 0) {
                    return null;
                }
                host = address.substring(0, colon);
                port = address.substring(colon + 1);
            } else {
                host = address;
            }
        }
        if (host.isEmpty() || port.isEmpty()) {
            return null;
        }
        int number;
        try {
            number = Integer.parseInt(port);
        } catch (NumberFormatException e) {
            return null;
        }
        if (number < 1 || number > 65535) {
            return null;
        }
        return new String[] {host, String.valueOf(number)};
    }

    /**
     * The player in a world: only marks the join seen, and whether it was into the world the step
     * asked for. The game fires this inside its join handling, before the terrain screen opens, so
     * the answer is left to {@link #advance}, once the join has ended.
     */
    @SubscribeEvent
    public void onJoinWorld(EntityJoinWorldEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (step == null || !step.joins || step.joinSeen || mc.player == null || event.getEntity() != mc.player) {
            return;
        }
        Step s = step;
        if (s.folder != null) {
            s.joinExpected = mc.getIntegratedServer() != null
                    && s.folder.equals(mc.getIntegratedServer().getFolderName());
        } else {
            s.joinExpected = mc.getIntegratedServer() == null && mc.getCurrentServerData() == s.server;
        }
        s.joinSeen = true;
    }

    private void advance(Minecraft mc) {
        Step s = step;
        // Each attempt of a connect has the step's whole time; any other step is one attempt.
        long elapsed = System.currentTimeMillis() - s.attemptAtMillis;
        if (s.driver != null) {
            s.driver.tick(mc);
            if (step != s) {
                return;
            }
        }
        if (!s.joins) {
            if (elapsed > STEP_DEADLINE_MS) {
                if (s.driver != null) {
                    // Through the driver, which puts the title screen back before it answers.
                    s.driver.end(mc, REASON_TIMEOUT);
                } else {
                    finish(s, "failed", REASON_TIMEOUT, null);
                }
            }
            return;
        }
        boolean worldLoading = s.folder != null && mc.getIntegratedServer() != null;
        if (s.joinSeen && !s.joinExpected) {
            // Joined some other world: said at once, as nothing this step asked for can follow.
            finish(s, "failed", "joinedElsewhere", null);
        } else if (s.retryAtMillis != 0L) {
            awaitRetry(mc, s);
        } else if (JoinEnded.hasEnded(s.joinSeen, mc.world != null, mc.player != null, isJoining(mc.currentScreen))) {
            // Only now: a quit sent on this answer meets a world with no joining screen, so it is
            // not refused busy.
            finish(s, "done", null, null);
        } else if (mc.currentScreen instanceof GuiDisconnected) {
            disconnected(s, (GuiDisconnected) mc.currentScreen);
        } else if (mc.world == null && isAtMenu(mc) && ++s.idleTicks >= LOAD_ABORT_TICKS) {
            // Back at a menu with nothing starting: the world never started, a Forge question
            // was answered with cancel, or the connection was cancelled.
            if (s.folder == null) {
                finish(s, "failed", "connectAborted", null);
            } else {
                finish(s, "failed", REASON_LOAD_ABORTED, abortFields());
            }
        } else if (elapsed > STEP_DEADLINE_MS + (worldLoading ? WORLD_LOAD_EXTRA_MS : 0L)) {
            // Said; a world or a connection still under way may yet finish, so the agent reads
            // the client's state before the next step.
            finish(s, "failed", REASON_TIMEOUT, null);
        }
    }

    /**
     * What the Disconnected screen said and how long the step waited for it, for the record and
     * the result file: {@code disconnectTitle}, {@code disconnectMessage} and {@code waitedMs}.
     * A text that could not be read, or is empty, is left out rather than guessed.
     */
    static Map<String, String> disconnectFields(String title, String message, long waitedMs) {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        if (title != null && !title.isEmpty()) {
            fields.put("disconnectTitle", title);
        }
        if (message != null && !message.isEmpty()) {
            fields.put("disconnectMessage", message);
        }
        fields.put("waitedMs", Long.toString(waitedMs));
        return fields;
    }

    /**
     * The Disconnected screen's title or message as shown, without colour codes; null when this
     * game's screen does not have the field or it cannot be read.
     */
    private static String readText(GuiDisconnected screen, boolean title) {
        Object value = readField(screen, title);
        if (value instanceof net.minecraft.util.text.ITextComponent) {
            return ((net.minecraft.util.text.ITextComponent) value).getUnformattedText();
        }
        return value instanceof String ? (String) value : null;
    }

    /** The translation key of the Disconnected screen's message; null when it has none or cannot be read. */
    private static String messageKey(GuiDisconnected screen) {
        Object value = readField(screen, false);
        return value instanceof net.minecraft.util.text.TextComponentTranslation
                ? ((net.minecraft.util.text.TextComponentTranslation) value).getKey() : null;
    }

    /**
     * The Disconnected screen's title or message as the screen holds it. The screen keeps both
     * private and offers no getter, so they are read by name, once looked up; null when it cannot be.
     */
    private static Object readField(GuiDisconnected screen, boolean title) {
        synchronized (MenuChannel.class) {
            if (!disconnectFieldsResolved) {
                disconnectFieldsResolved = true;
                disconnectTitle = findField(DISCONNECT_TITLE);
                disconnectMessage = findField(DISCONNECT_MESSAGE);
            }
        }
        Field field = title ? disconnectTitle : disconnectMessage;
        if (field == null) {
            return null;
        }
        try {
            return field.get(screen);
        } catch (IllegalAccessException | RuntimeException unreadable) {
            return null;
        }
    }

    private static Field findField(String name) {
        try {
            return ObfuscationReflectionHelper.findField(GuiDisconnected.class, name);
        } catch (RuntimeException notFound) {
            return null;
        }
    }

    /** What an aborted world start is explained with; null when there is nothing to say. */
    private static Map<String, String> abortFields() {
        String detail = abortDetail();
        return detail == null ? null : Collections.singletonMap("detail", detail);
    }

    /**
     * The detail of {@link #REASON_LOAD_ABORTED}, the same wherever a world's start ends with it:
     * Forge's launch setting when the game has one, else null.
     */
    public static String abortDetail() {
        return QuestionAnswers.launchSetting();
    }

    /**
     * The step's record and answer. Also called from a question's listener while the world's
     * start holds the client thread, where no tick would come to write it.
     */
    private void finish(Step s, String outcome, String reason, Map<String, String> fields) {
        step = null;
        if (s.joins) {
            questions.disarm();
        }
        if (s.attempts != null) {
            Map<String, String> all = new LinkedHashMap<String, String>();
            if (fields != null) {
                all.putAll(fields);
            }
            all.putAll(s.attempts.fields(System.currentTimeMillis() - s.attemptAtMillis));
            fields = all;
        }
        record(outcome, s.request, reason, s.folder, fields);
        MenuResult result = "done".equals(outcome) ? MenuResult.done(s.request) : MenuResult.failed(s.request, reason);
        result.with("folder", s.folder);
        if (fields != null) {
            for (Map.Entry<String, String> field : fields.entrySet()) {
                result.with(field.getKey(), field.getValue());
            }
        }
        result.writeTo(directory());
    }

    private void refuse(InboxFiles files, MenuRequest request, String reason) {
        refuse(files, request, reason, null);
    }

    private void refuse(InboxFiles files, MenuRequest request, String reason, String detail) {
        refuse(files, request, reason, detail, false);
    }

    /** A refusal; with {@code paused}, of a step taken on the screen that pauses single player. */
    private void refuse(InboxFiles files, MenuRequest request, String reason, String detail, boolean paused) {
        refuse(files, request, reason, detail, paused, Collections.<String, String>emptyMap());
    }

    /**
     * The fields of a screen step's refusal that say why a click found nothing. For a button: whether a
     * button matched at all and, when one did, whether it was visible and enabled and how many
     * matched. They are what the same refusal carries in a world, so a click at the title screen
     * is as easy to diagnose. For a slot by its item: how many matched. Empty for any other refusal.
     */
    static Map<String, String> refusedState(String reason, Map<String, String> fields) {
        Map<String, String> state = new LinkedHashMap<String, String>();
        String[] names = ScreenTargets.REASON_NO_BUTTON.equals(reason) ? BUTTON_STATE
                : ScreenTargets.REASON_SEVERAL_SLOTS.equals(reason) || ScreenTargets.REASON_NO_ITEM.equals(reason)
                ? SLOT_STATE : NO_STATE;
        for (String name : names) {
            String value = fields.get(name);
            if (value != null) {
                state.put(name, value);
            }
        }
        return state;
    }

    private void refuse(InboxFiles files, MenuRequest request, String reason, String detail, boolean paused,
                        Map<String, String> state) {
        if (detail == null && MenuRequest.REASON_BAD_ARGUMENTS.equals(reason)) {
            // Words found wrong only while the step ran, such as a port out of range.
            detail = RequestForms.forChannel(request.getStep());
        }
        LogRecord record = LogRecord.of(EventType.MENU_STEP)
                .add("side", "CLIENT")
                .add("action", "refused")
                .add("id", request.getId())
                .add("step", request.getStep())
                .add("request", request.getLine())
                .add("reason", reason)
                .add("detail", detail);
        for (Map.Entry<String, String> e : state.entrySet()) {
            record.add(e.getKey(), e.getValue());
        }
        if (paused) {
            record.add("paused", "true");
        }
        ToolkitLog.write(record);
        refusedResult(request, reason, detail, paused, state).writeTo(files.getDirectory());
    }

    /** A refusal's answer file, {@code paused=true} for a step taken on the screen that pauses single player. */
    static MenuResult refusedResult(MenuRequest request, String reason, String detail, boolean paused) {
        return refusedResult(request, reason, detail, paused, Collections.<String, String>emptyMap());
    }

    /** A refusal's answer file with a button click's state after its detail (see {@link #refusedState}). */
    static MenuResult refusedResult(MenuRequest request, String reason, String detail, boolean paused,
                                    Map<String, String> state) {
        MenuResult result = MenuResult.refused(request, reason).with("detail", detail);
        for (Map.Entry<String, String> e : state.entrySet()) {
            result = result.with(e.getKey(), e.getValue());
        }
        return paused ? result.with("paused", "true") : result;
    }

    private static void record(String action, MenuRequest request, String reason, String folder,
                               Map<String, String> fields) {
        LogRecord record = LogRecord.of(EventType.MENU_STEP)
                .add("side", "CLIENT")
                .add("action", action)
                .add("id", request.getId())
                .add("step", request.getStep())
                .add("request", request.getLine())
                .add("reason", reason)
                .add("folder", folder);
        if (fields != null) {
            for (Map.Entry<String, String> field : fields.entrySet()) {
                record.add(field.getKey(), field.getValue());
            }
        }
        ToolkitLog.write(record);
    }

    private static String screenName(GuiScreen screen) {
        return screen == null ? "none" : screen.getClass().getName();
    }

    /** Present while the channel listens, with the launch's start, so an agent knows when to write. */
    private void writeStatus(File directory) {
        JsonObject status = new JsonObject();
        status.addProperty("schemaVersion", MenuResult.SCHEMA_VERSION);
        status.addProperty("listening", true);
        status.addProperty("startedAtMillis", startedAtMillis);
        FileKeeper.keepLatest(new File(directory, STATUS_FILE),
                new GsonBuilder().setPrettyPrinting().create().toJson(status).getBytes(UTF8),
                "Client request channel status could not be written");
    }

    private static void removeStatus(File directory) {
        FileKeeper.remove(new File(directory, STATUS_FILE), "Client request channel status could not be removed");
    }
}
