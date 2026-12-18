package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.client.picture.Pictures;
import com.mahghuuuls.agenttesttoolkit.inbox.HideSet;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ScreenShotHelper;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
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
     * capture writes a file; more are refused with a record rather than queued without end.
     */
    static final int MAX_WAITING = 8;

    /** What became of a capture asked on this client; told to whoever asked, on the client thread. */
    public interface Taken {
        /**
         * @param saved  the file was written by this capture
         * @param file   the file, under the game folder ({@code screenshots/...}); null when none was tried
         * @param reason why it was not saved; null when it was
         */
        void taken(boolean saved, String file, String reason);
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
    /** The capture that frame was armed for, taken at the frame's end. */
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
        int remaining;

        Pending(ScreenshotRequest request, Taken local, Report reported) {
            this.request = request;
            this.local = local;
            this.reported = reported;
            this.remaining = request.getDelayTicks();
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
                    failed(p, "disconnected");
                }
            }
        }
        // Counted before the new arrivals join, so a delay of n waits n whole ticks.
        for (Pending p : pending) {
            if (p.remaining > 0) {
                p.remaining--;
            }
        }
        Pending arrived;
        while ((arrived = incoming.poll()) != null) {
            if (pending.size() >= MAX_WAITING) {
                failed(arrived, "queueFull");
            } else {
                pending.add(arrived);
            }
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            armFrame();
            return;
        }
        if (pending.isEmpty() && !frame.isArmed()) {
            return;
        }
        // One capture per frame: each is a synchronous file write. The capture armed at this
        // frame's start is the one taken, so what the frame left out is what the picture shows.
        Pending due = armedFor != null ? armedFor : firstDue();
        boolean hidOk = toastsHidden;
        try {
            // Only a capture still waiting is taken: one the world's end already failed is not
            // taken late, even if its frame was armed.
            if (due != null && pending.remove(due)) {
                capture(due, hidOk);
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

    /** The first waiting capture whose delay has run out; null when none is due. */
    private Pending firstDue() {
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (p.remaining <= 0) {
                return p;
            }
        }
        return null;
    }

    /** At a frame's start: when the capture due in it asks {@code hide}, the frame is drawn without that. */
    private void armFrame() {
        // A frame whose end never came (the game recovering from an error) is put back first.
        disarmFrame();
        Pending due = firstDue();
        if (due == null || ScreenshotRequest.HIDE_NONE.equals(due.request.getHide())) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.hideGUI = frame.arm(due.request.getHide(), mc.gameSettings.hideGUI);
        if (frame.hidesToasts()) {
            toastsHidden = toasts.hide(mc);
        }
        armedFor = due;
    }

    /** At the frame's end, after the capture: the player's own F1 state and the toasts come back. */
    private void disarmFrame() {
        if (frame.isArmed()) {
            Minecraft mc = Minecraft.getMinecraft();
            try {
                toasts.restore();
            } finally {
                mc.gameSettings.hideGUI = frame.disarm(mc.gameSettings.hideGUI);
            }
        }
        toastsHidden = false;
        armedFor = null;
    }

    private void failed(Pending p, String reason) {
        ToolkitLog.write(LogRecord.of(EventType.SCREENSHOT)
                .add("side", "CLIENT")
                .add("label", p.request.getLabel())
                .add("requestTick", p.request.getRequestTick())
                .add("action", "failed")
                .add("reason", reason));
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
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getConnection() == null || !p.reported.goesTo(server.connectedServerVersion())) {
            return;
        }
        ToolkitChannel.sendToServer(new ScreenshotReport(p.request.getLabel(), p.request.getRequestTick(), file,
                saved, frameTick, reason));
    }

    private void capture(Pending p, boolean toastsLeftOut) {
        ScreenshotRequest request = p.request;
        Minecraft mc = Minecraft.getMinecraft();
        String name = request.fileName();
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
        if (mc.currentScreen != null && (hidden || p.local != null)) {
            // An open screen is drawn whatever the frame leaves out; at a menu it is the picture.
            record.add("screen", mc.currentScreen.getClass().getName());
        }
        boolean saved = false;
        String file = null;
        String reason = null;
        boolean measured = !request.getOptions().isEmpty();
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
            if (numbers != null && Minecraft.getMinecraft().getConnection() != null
                    && ToolkitChannel.measuresPictures(server.connectedServerVersion())) {
                ToolkitChannel.sendToServer(numbers);
            }
            report(p, true, savedFile, null, frameTick);
        });
    }
}
