package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.client.picture.BurstRun;
import com.mahghuuuls.agenttesttoolkit.client.picture.CaptureCamera;
import com.mahghuuuls.agenttesttoolkit.client.picture.EyesInBlock;
import com.mahghuuuls.agenttesttoolkit.client.picture.LandInView;
import com.mahghuuuls.agenttesttoolkit.client.picture.Pictures;
import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.util.ScreenShotHelper;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderBlockOverlayEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Takes the screenshots the server asks for, the way F2 does, and the ones the client
 * request channel asks for at a menu.
 *
 * <p>Requests arrive on the network thread and wait in a queue; the delay is counted in client
 * ticks; the capture happens at the end of a render tick, on the main thread with the frame
 * just drawn, so an open GUI such as the inventory is in the picture. Client-only: registered
 * through {@code ClientProxy} and never referenced from shared code (rule 12).
 *
 * <p>A picture the server asked for with {@code devtool screenshot} is reported back after its
 * record, saved or failed, to a server that said hello with 1.10.0 or later, so a bundle can wait
 * for it. An older server has no handler for the report and would drop the connection on it. A
 * picture a client step took ({@code screenshot=}, or a hover's last-tick picture in a world) is
 * reported the same way, only to a server that said hello with 1.13.0 or later, which keeps such
 * pictures for its waits. Pictures taken at a menu are not reported.
 */
public final class ScreenshotTaker implements ToolkitChannel.ClientReceiver {

    /** Which server, if any, is told how a capture went. */
    enum Report {
        /** Asked on this client at a menu: nobody on a server waits for it. */
        NONE,
        /** Asked by the server's screenshot command: told to a 1.10.0 server or later. */
        COMMAND,
        /** Taken for a client step: told to a 1.13.0 server or later. */
        STEP;

        /**
         * Whether a server that said hello with this version is told: only one that has the
         * report's handler and keeps such pictures; null is no hello.
         */
        boolean goesTo(String serverVersion) {
            switch (this) {
                case COMMAND:
                    return ToolkitChannel.readsNoticesAndSendsReports(serverVersion);
                case STEP:
                    return ToolkitChannel.reportsStepPictures(serverVersion);
                default:
                    return false;
            }
        }
    }

    /**
     * At most this many waiting at once. Any server with the toolkit can send requests, and each
     * capture writes files; more are refused with a record rather than queued without end.
     */
    static final int MAX_WAITING = 8;
    private static final String REASON_DISCONNECTED = "disconnected";
    private static final String REASON_LAND = "landMissing";

    /** What became of a capture asked on this client; told to whoever asked, on the client thread. */
    public interface Taken {
        /**
         * @param saved  the file was written by this capture
         * @param file   the file, under the game folder ({@code screenshots/...}); null when none was tried
         * @param reason why it was not saved; null when it was
         */
        void taken(boolean saved, String file, String reason);

        /** Before {@link #taken}, for a frame that was drawn: where its camera stood; null at a menu. */
        default void seen(EyesInBlock.Seen seen) {
        }
    }

    /** Tells which server version this connection said hello with, for the picture reports. */
    private final ClientActionExecutor server;
    /** Whether the person keeps the chat history hidden; its lines are then left out of every frame. */
    private final ChatHistory history;
    private final ConcurrentLinkedQueue<Pending> incoming = new ConcurrentLinkedQueue<Pending>();
    /** Client thread only. */
    private final List<Pending> pending = new ArrayList<Pending>();
    /** The frame a capture with {@code hide} falls in; client thread only. */
    private final FrameHide frame = new FrameHide();
    private final ToastHide toasts = new ToastHide();
    private final Pictures pictures = new Pictures();
    /** The side a frame is drawn from when its capture asks {@code camera}; client thread only. */
    private final CaptureCamera camera = new CaptureCamera();
    private final EyesInBlock eyes = new EyesInBlock();
    /**
     * The one burst of this client, from its arrival until its last file is written: a second one
     * beside it would share the memory, the frames and the picture thread, and both would be late.
     */
    private BurstRun burst;
    /** The client ticks a burst counts in: those the game was not paused in. */
    private long playTicks;
    /** The capture due in the frame being drawn, taken at the frame's end. */
    private Pending armedFor;
    /** Whether the toasts asked out of that frame could be reached; a record says when they could not. */
    private boolean toastsHidden;
    /** Client thread only. */
    private int picturesSaved;

    private static final class Pending {
        final ScreenshotRequest request;
        /** Asked on this client, at a menu: not tied to a world, so a leave does not end it. */
        final Taken local;
        /** Which server is told how it went. */
        final Report reported;
        final PictureOptions options;
        /** The burst it started when it arrived; null for a single picture. */
        BurstRun burst;
        /** The land it waits for after its delay; null when it asks none. */
        final LandInView land;
        /** The connection it arrived on; null at a menu. What comes of it later is told to no other server. */
        NetHandlerPlayClient connection;
        int remaining;
        /** The screen open in the frame that was taken; null before. */
        String screen;
        /** Where the taken frame's camera stood; null before, and at a menu. */
        EyesInBlock.Seen seen;

        Pending(ScreenshotRequest request, Taken local, Report reported) {
            this.request = request;
            this.local = local;
            this.reported = reported;
            this.options = PictureOptions.parseText(request.getOptions());
            this.remaining = request.getDelayTicks();
            int[] chunks = options == null ? null : options.getLandChunks();
            this.land = chunks == null ? null : new LandInView(chunks, options.getLandTicks());
        }
    }

    public ScreenshotTaker(ClientActionExecutor server, ChatHistory history) {
        this.server = server;
        this.history = history;
    }

    /** A picture the server's screenshot command asked for; its outcome is reported back. */
    @Override
    public void receive(ScreenshotRequest request) {
        incoming.add(new Pending(request, null, Report.COMMAND));
    }

    /**
     * A picture a client step asked for after itself, under the step's label and request tick; its
     * record is written, and a 1.13.0 server is told how it went.
     */
    public void takeAfterStep(ScreenshotRequest request) {
        incoming.add(new Pending(request, null, Report.STEP));
    }

    /**
     * A capture asked on this client itself, where no world need be open, such as at the title
     * screen. Told to {@code taken} once it is saved or failed; no server is told.
     */
    public void takeLocal(ScreenshotRequest request, Taken taken) {
        incoming.add(new Pending(request, taken, Report.NONE));
    }

    /**
     * A capture a client step takes itself and waits for, such as a hover's at its last tick, under
     * the step's label and request tick: told to {@code taken} as {@link #takeLocal} is, and also
     * to a 1.13.0 server, as {@link #takeAfterStep} is.
     */
    public void takeForStep(ScreenshotRequest request, Taken taken) {
        incoming.add(new Pending(request, taken, Report.STEP));
    }

    /** How many pictures were saved since the game started, whoever asked. */
    public int picturesSaved() {
        return picturesSaved;
    }

    /** For tests: which server each capture asked and not yet taken in will be told of, in order. */
    List<Report> routesArriving() {
        List<Report> routes = new ArrayList<Report>();
        for (Pending p : incoming) {
            routes.add(p.reported);
        }
        return routes;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (Minecraft.getMinecraft().world == null) {
            // Left the world: a server's request for it must not fire at the menu or in the
            // next world. A capture asked here at a menu belongs to no world.
            Iterator<Pending> it = pending.iterator();
            while (it.hasNext()) {
                Pending p = it.next();
                if (p.local == null) {
                    it.remove();
                    if (p.burst != null) {
                        p.burst.stop(REASON_DISCONNECTED);
                    } else {
                        failed(p, REASON_DISCONNECTED);
                    }
                }
            }
        } else if (!Minecraft.getMinecraft().isGamePaused()) {
            playTicks++;
        }
        // Counted before the new arrivals join, so a delay of n waits n whole ticks.
        for (Pending p : new ArrayList<Pending>(pending)) {
            if (p.remaining > 0) {
                p.remaining--;
            } else if (p.land != null && !p.land.tick()) {
                pending.remove(p);
                landMissing(p);
            }
        }
        Pending arrived;
        while ((arrived = incoming.poll()) != null) {
            arrived.connection = Minecraft.getMinecraft().getConnection();
            if (pending.size() >= MAX_WAITING) {
                failed(arrived, "queueFull");
            } else if (arrived.options.getBurst() > 0 && burst != null) {
                failed(arrived, "burstRunning");
            } else {
                if (arrived.options.getBurst() > 0) {
                    burst = arrived.burst = pictures.burst(arrived.request, arrived.options, new BurstOutcome(arrived));
                }
                pending.add(arrived);
            }
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            eyes.frameStarts();
            armFrame();
            return;
        }
        if (armedFor == null) {
            return;
        }
        // One capture per frame: each has its own side and its own things left out, and copying a
        // frame takes time. The capture armed at this frame's start is the one taken, so what the
        // frame left out is what the picture shows.
        Pending due = armedFor;
        boolean hidOk = toastsHidden;
        try {
            // Only a capture still waiting is taken: one the world's end already failed is not
            // taken late, even if its frame was armed.
            if (due.land != null && !due.land.isReady()
                    && (Minecraft.getMinecraft().world == null || !due.land.frame(Minecraft.getMinecraft()))) {
                // Drawn as the picture would be, to see whether its land still waits; not taken.
                return;
            }
            EyesInBlock.Seen seen = eyes.read(Minecraft.getMinecraft(), event.renderTickTime);
            if (due.seen == null || seen != null && seen.isHidden() && !due.seen.isHidden()) {
                // The first frame's for a burst, or the first that a block hid: its one report stands for the whole.
                due.seen = seen;
            }
            if (due.burst != null) {
                // Starts the burst when its land came only in this frame.
                if (due.burst.isDue(playTicks) && Minecraft.getMinecraft().world != null) {
                    due.burst.take(Minecraft.getMinecraft(), started(due, hidOk, seen), playTicks, event.renderTickTime,
                            refusal(due, seen));
                    if (due.burst.isOver()) {
                        pending.remove(due);
                    }
                }
            } else if (pending.remove(due)) {
                if (due.local != null) {
                    due.local.seen(seen);
                }
                String refused = refusal(due, seen);
                if (refused == null) {
                    capture(due, hidOk);
                } else {
                    failed(due, refused);
                }
            }
        } finally {
            disarmFrame();
        }
    }

    /**
     * Leaves chat out of the frame being drawn while it is armed: for {@code chat}, and for
     * {@code hud}, which includes chat, also when an open screen keeps the HUD drawn. Also leaves
     * it out of every frame while the person keeps the chat history hidden, in play and behind
     * the open chat screen, which draws only the line being typed. The one handler for both, so
     * neither reason can undo the other. Forge's chat overlay returns before it ends its profiler
     * section when cancelled, which only shows in the F3 profiler.
     */
    @SubscribeEvent
    public void onChatOverlay(RenderGameOverlayEvent.Chat event) {
        if (frame.cancelsChat() || history.isHidden()) {
            event.setCanceled(true);
        }
    }

    /** After every other listener, so the side a picture asked for is the one the frame is drawn from. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCameraSetup(EntityViewRenderEvent.CameraSetup event) {
        camera.place(event);
    }

    /** After every other listener, so an overlay that a mod cancels does not count. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockOverlay(RenderBlockOverlayEvent event) {
        eyes.overlay(event);
    }

    /** Why the frame just drawn is not saved; null when it is. */
    private String refusal(Pending due, EyesInBlock.Seen seen) {
        String camera = cameraRefusal(due);
        return camera != null || !due.options.isRefuseInBlock() || seen == null || !seen.isHidden() ? camera
                : PictureOptions.REASON_IN_BLOCK;
    }

    private static LogRecord describe(LogRecord record, EyesInBlock.Seen seen) {
        return seen == null ? record : record.add("eyesInBlock", seen.getBlock()).add("viewCovered", seen.isCovered());
    }

    /** Why the frame just drawn is not from the side its picture asks; null when it is, or none was asked. */
    private String cameraRefusal(Pending due) {
        if (due.options.getCamera() == null || camera.isSet()) {
            return null;
        }
        if (isSleeping()) {
            return "sleeping";
        }
        return isOwnView() ? "worldNotDrawn" : "viewIsNotYourOwn";
    }

    private static boolean isSleeping() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.player != null && mc.player.isPlayerSleeping();
    }

    /** False while the player looks through another entity's eyes: the game then does not draw the player. */
    private static boolean isOwnView() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.getRenderViewEntity() == mc.player;
    }

    /** The first waiting capture whose delay has run out and whose land is there; null when none is due. */
    private Pending firstDue() {
        Pending waiting = null;
        for (Pending p : pending) {
            if (p.remaining > 0) {
                continue;
            }
            if (p.land != null && !p.land.isReady()) {
                // Looked at only when no other picture is due, and once its chunks are there.
                if (waiting == null && Minecraft.getMinecraft().world != null
                        && p.land.isThere(Minecraft.getMinecraft())) {
                    waiting = p;
                }
            } else if (p.burst == null || p.burst.isDue(playTicks)) {
                return p;
            }
        }
        return waiting;
    }

    /** At a frame's start: the capture due in it says what the frame leaves out and from which side it is drawn. */
    private void armFrame() {
        // A frame whose end never came (the game recovering from an error) is put back first.
        disarmFrame();
        Pending due = firstDue();
        if (due == null) {
            return;
        }
        armedFor = due;
        Minecraft mc = Minecraft.getMinecraft();
        if (!ScreenshotRequest.HIDE_NONE.equals(due.request.getHide())) {
            mc.gameSettings.hideGUI = frame.arm(due.request.getHide(), mc.gameSettings.hideGUI);
            if (frame.hidesToasts()) {
                toastsHidden = toasts.hide(mc);
            }
        }
        double[] side = due.options.getCamera();
        if (side != null && mc.world != null && !isSleeping() && isOwnView()) {
            camera.arm(mc, side);
        }
    }

    /** At the frame's end, after the capture: the player's own view, F1 state and the toasts come back. */
    private void disarmFrame() {
        Minecraft mc = Minecraft.getMinecraft();
        camera.disarm(mc);
        if (frame.isArmed()) {
            try {
                toasts.restore();
            } finally {
                mc.gameSettings.hideGUI = frame.disarm(mc.gameSettings.hideGUI);
            }
        }
        toastsHidden = false;
        armedFor = null;
    }

    /** What a burst says on its way: counted here and told to the server like a single picture. */
    private final class BurstOutcome implements BurstRun.Listener {
        private final Pending asked;

        BurstOutcome(Pending asked) {
            this.asked = asked;
        }

        @Override
        public void saved() {
            picturesSaved++;
        }

        @Override
        public void measured(PictureReport report) {
            tellMeasured(asked, report);
        }

        @Override
        public void ended(boolean whole, String file, String reason, long lastTick) {
            burst = null;
            report(asked, whole, file, reason, lastTick);
        }
    }

    private void tellMeasured(Pending p, PictureReport report) {
        if (isStillThere(p)
                && ToolkitChannel.measuresPictures(server.connectedServerVersion())) {
            ToolkitChannel.sendToServer(report);
        }
    }

    /** Whether the server that asked is still the one connected: files take a while, and the player may move on. */
    private static boolean isStillThere(Pending p) {
        return p.connection != null && p.connection == Minecraft.getMinecraft().getConnection();
    }

    private static LogRecord failure(Pending p, String reason) {
        return LogRecord.of(EventType.SCREENSHOT)
                .add("side", "CLIENT")
                .add("label", p.request.getLabel())
                .add("requestTick", p.request.getRequestTick())
                .add("action", "failed")
                .add("reason", reason);
    }

    /** The land a picture waited for did not come in time: no file is made. */
    private void landMissing(Pending p) {
        LogRecord record = failure(p, REASON_LAND);
        p.land.describeMissing(Minecraft.getMinecraft(), record);
        ToolkitLog.write(record);
        if (p.burst != null) {
            p.burst.stop(REASON_LAND);
        } else {
            report(p, false, null, REASON_LAND);
        }
    }

    private void failed(Pending p, String reason) {
        ToolkitLog.write(describe(failure(p, reason), p.seen));
        if (p.local != null) {
            p.local.taken(false, null, reason);
        }
        report(p, false, null, reason);
    }

    /**
     * Tells the server how a picture it asked for went, after the client's record: for its
     * screenshot command's requests to a server of this connection at 1.10.0 or later, and for a
     * client step's picture to one at 1.13.0 or later. The frame's tick is the client world's, as
     * the key steps' ticks are.
     */
    private void report(Pending p, boolean saved, String file, String reason) {
        report(p, saved, file, reason, frameTick());
    }

    private static long frameTick() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.world == null ? -1L : mc.world.getTotalWorldTime();
    }

    private void report(Pending p, boolean saved, String file, String reason, long frameTick) {
        if (!isStillThere(p) || !p.reported.goesTo(server.connectedServerVersion())) {
            return;
        }
        ScreenshotReport report = new ScreenshotReport(p.request.getLabel(), p.request.getRequestTick(), file,
                saved, frameTick, reason);
        if (ToolkitChannel.saidAtLeast(server.connectedServerVersion(), ToolkitChannel.VERSION_1_15_0)) {
            report.withScreen(p.screen);
        }
        if (p.seen != null && ToolkitChannel.saidAtLeast(server.connectedServerVersion(), ToolkitChannel.VERSION_1_17_0)) {
            report.withEyes(p.seen.getBlock(), p.seen.isCovered());
        }
        ToolkitChannel.sendToServer(report);
    }

    /** The record of a picture just taken: what it is of and how its frame was drawn, without its outcome. */
    private LogRecord started(Pending p, boolean toastsLeftOut, EyesInBlock.Seen seen) {
        ScreenshotRequest request = p.request;
        Minecraft mc = Minecraft.getMinecraft();
        LogRecord record = LogRecord.of(EventType.SCREENSHOT)
                .add("side", "CLIENT")
                .add("label", request.getLabel())
                .add("requestTick", request.getRequestTick());
        boolean hidden = !ScreenshotRequest.HIDE_NONE.equals(request.getHide());
        if (hidden) {
            record.add("hide", request.getHide());
            if (HideSet.has(request.getHide(), HideSet.TOASTS) && !toastsLeftOut) {
                // Said rather than claimed: the toasts could not be reached, so they may be in it.
                record.add("hideFailed", HideSet.TOASTS);
            }
        }
        // An open screen is drawn whatever the frame leaves out, so the record says which it is.
        String screen = PlayerInput.screenName(mc.currentScreen);
        record.add("screen", screen);
        if (p.screen == null) {
            // The first frame's, for a burst: its one report stands for the whole.
            p.screen = screen;
        }
        if (camera.isSet()) {
            record.add("camera", p.options.cameraText()).add("cameraInBlock", camera.isInBlock());
        }
        LandInView.describe(mc, record);
        return describe(record, seen);
    }

    private void capture(Pending p, boolean toastsLeftOut) {
        ScreenshotRequest request = p.request;
        Minecraft mc = Minecraft.getMinecraft();
        String name = request.fileName();
        LogRecord record = started(p, toastsLeftOut, p.seen);
        boolean hidden = !ScreenshotRequest.HIDE_NONE.equals(request.getHide());
        boolean saved = false;
        String file = null;
        String reason = null;
        boolean measured = p.options.measures();
        BufferedImage image;
        if (measured) {
            pictures.keepNext();
        }
        try {
            File target = new File(new File(mc.gameDir, "screenshots"), name);
            long before = target.isFile() ? target.lastModified() : -1L;
            net.minecraft.util.text.ITextComponent said = ScreenShotHelper.saveScreenshot(
                    mc.gameDir, name, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            if (said != null && mc.ingameGUI != null && !hidden && p.local == null) {
                // The player is told, as F2 tells them; not for a picture meant to be clean,
                // since the line would land in the next one, nor at a menu, where no one reads it.
                mc.ingameGUI.getChatGUI().printChatMessage(said);
            }
            file = "screenshots/" + name;
            // Checked rather than assumed: another mod's ScreenshotEvent can cancel or redirect
            // it, and a file left by an earlier run must not read as this capture.
            if (target.isFile() && target.lastModified() != before) {
                saved = true;
                record.add("action", "saved").add("file", file);
            } else {
                reason = "noFile";
                record.add("action", "failed").add("reason", reason).add("file", file);
            }
        } catch (RuntimeException e) {
            reason = e.getClass().getSimpleName();
            record.add("action", "failed").add("reason", reason);
        } finally {
            // Also when memory ran out, which the game survives: the listener must not stay.
            image = measured ? pictures.takeKept() : null;
        }
        ToolkitLog.write(record);
        if (saved) {
            picturesSaved++;
        }
        if (p.local != null) {
            p.local.taken(saved, file, reason);
        }
        if (!measured || !saved) {
            report(p, saved, file, reason);
            return;
        }
        // The numbers go first, so a wait that passes on the picture's report finds them.
        final long frameTick = frameTick();
        final String savedFile = file;
        pictures.measure(request, image, numbers -> {
            if (numbers != null) {
                tellMeasured(p, numbers);
            }
            report(p, true, savedFile, null, frameTick);
        });
    }
}
