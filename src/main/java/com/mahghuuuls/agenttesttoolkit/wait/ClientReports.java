package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the server remembers of the client steps and pictures a bundle run asked for, and what the
 * clients answered, so a step can wait on its answer without the server thread ever stopping.
 *
 * <p>Per player: the steps a run waits on or may wait on later (every hold, for
 * {@code client await}), by their token, and the latest token of each held input per run. Per
 * run: the latest picture asked under each label. Nothing outside a bundle run is kept, so a step
 * typed by a person costs nothing here.
 *
 * <p>Forgotten when the run ends, and a player's steps when that player logs out: a client that
 * comes back is a new connection and never answers a token from before, so a wait on one is
 * cancelled rather than left to time out. Server thread only; the methods are synchronized so a
 * stray call from elsewhere cannot corrupt the maps.
 */
public final class ClientReports {

    /** At most this many steps are remembered per player; the oldest are forgotten first. */
    public static final int MAX_STEPS = 64;

    /** One answer from the client: its result, its reason, the screen open as it answered, and its fields. */
    static final class Report {
        final String result;
        final String reason;
        /** The open screen's class as the client answered, {@code none} for no screen; null when not said. */
        final String screen;
        final Map<String, String> fields;

        Report(String result, String reason, String screen, Map<String, String> fields) {
            this.result = result;
            this.reason = reason == null || reason.isEmpty() ? null : reason;
            this.screen = screen == null || screen.isEmpty() ? null : screen;
            this.fields = fields == null ? Collections.<String, String>emptyMap()
                    : Collections.unmodifiableMap(new LinkedHashMap<String, String>(fields));
        }

        String field(String name) {
            String value = fields.get(name);
            return value == null || value.isEmpty() ? null : value;
        }
    }

    /** One step sent to a client in a run: what it was, and what the client has said about it. */
    static final class Step {
        final BundleExecution execution;
        /** The name of the player whose client the step went to, which a wait's record and failure name. */
        final String playerName;
        /** The step went to another player's client than the run's own, from {@code client for}. */
        final boolean forwarded;
        final String step;
        final long requestTick;
        /** The input a hold keeps down, {@code use}, {@code attack} or a binding name; null otherwise. */
        final String input;
        /** The entity the step expects under the crosshair; null for no expectation. */
        final String expectUuid;
        Report first;
        Report last;
        /** The latest answer that named what the crosshair was on. */
        Report target;

        Step(BundleExecution execution, String playerName, boolean forwarded, String step, long requestTick,
             String input, String expectUuid) {
            this.execution = execution;
            this.playerName = playerName;
            this.forwarded = forwarded;
            this.step = step;
            this.requestTick = requestTick;
            this.input = input;
            this.expectUuid = expectUuid;
        }
    }

    /** One picture asked in a run, and the client's report of it once it comes. */
    public static final class Picture {
        final UUID player;
        /** The name of the player whose client takes the picture, which the wait's record names. */
        final String playerName;
        /** The picture was asked of another player's client than the run's own player. */
        final boolean ofAnother;
        /**
         * Asked by a client step's {@code screenshot=} rather than {@code devtool screenshot}: a
         * client reports it only from a later version, which the wait's refusal names.
         */
        final boolean fromStep;
        /**
         * For a client step's picture, the key the step's answers are known by, so an answer saying
         * the step took no picture settles it as failed; null for {@code devtool screenshot}.
         */
        final String stepKey;
        final String label;
        final long requestTick;
        /** Null until the client reports. */
        Boolean saved;
        String file;
        long frameClientTick;
        /** Why the client could not save it; null when saved or when it gave none. */
        String reason;
        /** The screen open in the picture's frame, or {@code none}; null when the client did not say. */
        String screen;
        /** The block the picture's camera stood in, or {@code none}; null when the client did not say. */
        String eyesInBlock;
        /** Whether a block covered the view; null when the client did not say. */
        Boolean viewCovered;
        /** The player the picture was asked of left before it was reported. */
        boolean playerLeft;
        /** What the client measured in it; null when nothing was asked, or not yet. */
        PictureReport measured;

        Picture(UUID player, String playerName, boolean ofAnother, String stepKey, String label, long requestTick) {
            this.player = player;
            this.playerName = playerName;
            this.ofAnother = ofAnother;
            this.fromStep = stepKey != null;
            this.stepKey = stepKey;
            this.label = label;
            this.requestTick = requestTick;
        }

        /** What the client measured, once the picture is reported saved; null before, or when it measured nothing. */
        public PictureReport getMeasured() {
            return Boolean.TRUE.equals(saved) ? measured : null;
        }

        /** The saved file, under the client's game folder; null while it is not saved. */
        public String getFile() {
            return Boolean.TRUE.equals(saved) ? file : null;
        }

        /** The screen open in the picture's frame, or {@code none}; null when the client did not say. */
        public String getScreen() {
            return screen;
        }

        /** The block the picture's camera stood in, or {@code none}; null when the client did not say. */
        public String getEyesInBlock() {
            return eyesInBlock;
        }

        /** Whether a block covered the picture's view; null when the client did not say. */
        public Boolean getViewCovered() {
            return viewCovered;
        }

        /** Whether the client saved the picture; null while it has not said. */
        public Boolean isSaved() {
            return saved;
        }

        /** Why the picture was not saved, in the client's own word; null when it was, or gave none. */
        public String getReason() {
            return reason;
        }

        /** The client's tick of the picture's frame. */
        public long getFrameClientTick() {
            return frameClientTick;
        }

        /** Whether the player left before the picture was settled, so it never will be. */
        public boolean isPlayerGone() {
            return playerLeft;
        }

        private boolean isAnsweredBy(UUID who, String asked, long tick) {
            return saved == null && player.equals(who) && label.equals(asked) && requestTick == tick;
        }

        /** The player whose client takes the picture. */
        public UUID getPlayer() {
            return player;
        }

        /** Whether a client step asked it, rather than {@code devtool screenshot}. */
        public boolean isFromStep() {
            return fromStep;
        }
    }

    private static final Map<UUID, LinkedHashMap<String, Step>> STEPS = new HashMap<UUID, LinkedHashMap<String, Step>>();
    /** Per player, per run, the latest token of each held input. */
    private static final Map<UUID, Map<BundleExecution, Map<String, String>>> HOLDS =
            new HashMap<UUID, Map<BundleExecution, Map<String, String>>>();
    private static final Map<BundleExecution, Map<String, Picture>> PICTURES =
            new IdentityHashMap<BundleExecution, Map<String, Picture>>();
    /** Pictures someone other than a run looks after, each until it is let go. */
    private static final Set<Picture> WATCHED_PICTURES =
            Collections.newSetFromMap(new IdentityHashMap<Picture, Boolean>());
    /** The runs already told to forget their entries when they end. */
    private static final Set<BundleExecution> WATCHED =
            Collections.newSetFromMap(new IdentityHashMap<BundleExecution, Boolean>());

    private ClientReports() {
    }

    /** Listens to the clients' reports. Called once at mod start. */
    public static void install() {
        ClientCapabilities.addReportListener(new ClientCapabilities.ReportListener() {
            @Override
            public void onReport(EntityPlayerMP player, ClientActionReport report) {
                // Known by the same key the step was kept under: its token, or for a lifecycle
                // step its step and request tick, since those answers carry no token.
                reported(player.getUniqueID(), ClientCapabilities.answerKey(report.getStep(),
                        report.getRequestTick(), report.getToken()), report.getResult(), report.getReason(),
                        report.getScreen(), report.getFields());
            }
        });
    }

    /**
     * Remembers a step as it is sent in a run, so the run can wait on its answer now or, for a
     * hold, later with {@code client await}.
     *
     * @param playerName the name of the player whose client the step went to: the sender's own,
     *                   or the player it was forwarded to
     * @param forwarded  whether it went to another player's client, with {@code client for}
     * @param token      the key the step's answers are known by ({@link ClientCapabilities#answerKey})
     * @param input      the input a hold keeps down; null for any other step
     * @param expectUuid the entity the step expects under the crosshair; null for none
     */
    public static synchronized void sent(BundleExecution execution, UUID player, String playerName, boolean forwarded,
                                         String token, String step, long requestTick, String input,
                                         String expectUuid) {
        watch(execution);
        LinkedHashMap<String, Step> steps = STEPS.get(player);
        if (steps == null) {
            steps = new LinkedHashMap<String, Step>();
            STEPS.put(player, steps);
        }
        steps.put(token, new Step(execution, playerName, forwarded, step, requestTick, input, expectUuid));
        while (steps.size() > MAX_STEPS) {
            steps.remove(steps.keySet().iterator().next());
        }
        if (input != null) {
            Map<BundleExecution, Map<String, String>> runs = HOLDS.get(player);
            if (runs == null) {
                runs = new IdentityHashMap<BundleExecution, Map<String, String>>();
                HOLDS.put(player, runs);
            }
            Map<String, String> latest = runs.get(execution);
            if (latest == null) {
                latest = new HashMap<String, String>();
                runs.put(execution, latest);
            }
            latest.put(input, token);
        }
    }

    /** The token of the latest hold of this input the run started for this player; null when none. */
    public static synchronized String latestHold(BundleExecution execution, UUID player, String input) {
        Map<BundleExecution, Map<String, String>> runs = HOLDS.get(player);
        Map<String, String> latest = runs == null ? null : runs.get(execution);
        String token = latest == null ? null : latest.get(input);
        // A token forgotten as one of the oldest is no longer one a wait can read.
        return token != null && step(player, token) != null ? token : null;
    }

    /** The step sent with this token, or null when it was never kept or has been forgotten. */
    static synchronized Step step(UUID player, String token) {
        Map<String, Step> steps = STEPS.get(player);
        return steps == null || token == null ? null : steps.get(token);
    }

    /**
     * Takes one of the client's answers. An answer to a token nobody kept is ignored: the step was
     * not in a run, or the run has ended. An answer saying the step took no picture first settles
     * the picture it asked, when a run keeps one, as failed.
     */
    static synchronized void reported(UUID player, String token, String result, String reason,
                                      Map<String, String> fields) {
        reported(player, token, result, reason, null, fields);
    }

    /** As above, with the open screen's class the client answered with, which a screen wait's record names. */
    static synchronized void reported(UUID player, String token, String result, String reason, String screen,
                                      Map<String, String> fields) {
        settleStepPicture(player, token, result, reason, fields);
        Step step = step(player, token);
        if (step == null) {
            return;
        }
        Report report = new Report(result, reason, screen, fields);
        if (step.first == null) {
            step.first = report;
        }
        step.last = report;
        if (report.field("target") != null) {
            step.target = report;
        }
    }

    /**
     * Remembers a picture {@code devtool screenshot} asked in a run, replacing an earlier one with
     * the same label.
     *
     * @param ofAnother whether it was asked of another player's client than the run's own player
     */
    public static synchronized void requestedPicture(BundleExecution execution, UUID player, String playerName,
                                                     boolean ofAnother, String label, long requestTick) {
        keepPicture(execution, new Picture(player, playerName, ofAnother, null, label, requestTick));
    }

    /**
     * Remembers a picture a client step asked with {@code screenshot=} in a run, under the step's
     * request tick, which the client's picture carries, replacing an earlier picture with the same
     * label from either source: the latest asked under a label is the one awaited. Kept also for a
     * client too old to report it, so the wait is refused at once with the versions rather than
     * left to time out.
     *
     * @param ofAnother whether the step went to another player's client than the run's own player
     * @param stepKey   the key the step's answers are known by ({@code ClientCapabilities.answerKey}),
     *                  so an answer saying it took no picture settles the picture as failed
     */
    public static synchronized void requestedStepPicture(BundleExecution execution, UUID player, String playerName,
                                                         boolean ofAnother, String stepKey, String label,
                                                         long requestTick) {
        keepPicture(execution, new Picture(player, playerName, ofAnother, stepKey, label, requestTick));
    }

    /**
     * Whether a picture asked of this player under this label and request tick is still kept by a
     * run: a second one would be written to the same file, and the first report would settle both,
     * so it is refused before it is asked.
     */
    public static synchronized boolean pictureAsked(UUID player, String label, long requestTick) {
        for (Map<String, Picture> pictures : PICTURES.values()) {
            Picture picture = pictures.get(label);
            if (picture != null && picture.player.equals(player) && picture.requestTick == requestTick) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a client step's answer says outright that its picture was not and will not be taken:
     * {@code picture=notAsked} (a step answered before its picture was handed to the screenshot
     * taker, a hover cut short before it) or {@code picture=failed}. The result alone never says
     * so: a key press or a queued click hands its picture over first and may still answer
     * refused or failed, and that picture is taken and reported all the same.
     */
    static boolean tookNoPicture(Map<String, String> fields) {
        String picture = fields == null ? null : fields.get("picture");
        return "notAsked".equals(picture) || "failed".equals(picture);
    }

    /**
     * Settles as failed the picture kept for the step this answer is to, when the answer says the
     * step took none, so the wait fails at once rather than timing out; a picture already settled
     * stays as it is. The reason names the step's result and its reason.
     */
    private static void settleStepPicture(UUID player, String stepKey, String result, String reason,
                                          Map<String, String> fields) {
        if (stepKey == null || !tookNoPicture(fields)) {
            return;
        }
        for (Map<String, Picture> pictures : PICTURES.values()) {
            for (Picture picture : pictures.values()) {
                if (stepKey.equals(picture.stepKey) && picture.player.equals(player) && picture.saved == null) {
                    picture.saved = Boolean.FALSE;
                    picture.reason = "step-" + result + (reason == null || reason.isEmpty() ? "" : ":" + reason);
                }
            }
        }
    }

    private static void keepPicture(BundleExecution execution, Picture picture) {
        watch(execution);
        Map<String, Picture> pictures = PICTURES.get(execution);
        if (pictures == null) {
            pictures = new HashMap<String, Picture>();
            PICTURES.put(execution, pictures);
        }
        pictures.put(picture.label, picture);
    }

    /** The latest picture this run asked under this label; null when it asked none. */
    public static synchronized Picture latestPicture(BundleExecution execution, String label) {
        Map<String, Picture> pictures = PICTURES.get(execution);
        return pictures == null ? null : pictures.get(label);
    }

    /**
     * Takes a client's report of a picture: it settles every kept request of that player, label and
     * request tick, so a report that arrives before the wait is asked still counts.
     */
    public static synchronized void pictureReported(UUID player, String label, long requestTick, boolean saved,
                                                    String file, long frameClientTick, String reason) {
        pictureReported(player, label, requestTick, saved, file, frameClientTick, reason, null);
    }

    /** As above, with the screen open in the picture's frame; null or empty when the client did not say. */
    public static synchronized void pictureReported(UUID player, String label, long requestTick, boolean saved,
                                                    String file, long frameClientTick, String reason, String screen) {
        pictureReported(player, label, requestTick, saved, file, frameClientTick, reason, screen, null, null);
    }

    /** As above, with the block the camera stood in and whether it covered the view; null when the client did not say. */
    public static synchronized void pictureReported(UUID player, String label, long requestTick, boolean saved,
                                                    String file, long frameClientTick, String reason, String screen,
                                                    String eyesInBlock, Boolean viewCovered) {
        for (Picture picture : kept()) {
            if (picture.isAnsweredBy(player, label, requestTick)) {
                picture.saved = Boolean.valueOf(saved);
                picture.file = file;
                picture.frameClientTick = frameClientTick;
                picture.reason = reason == null || reason.isEmpty() ? null : reason;
                picture.screen = screen == null || screen.isEmpty() ? null : screen;
                picture.eyesInBlock = eyesInBlock == null || eyesInBlock.isEmpty() ? null : eyesInBlock;
                picture.viewCovered = viewCovered;
            }
        }
    }

    /** Keeps what a client measured with the picture it belongs to; its own report follows. */
    public static synchronized void pictureMeasured(UUID player, PictureReport report) {
        for (Picture picture : kept()) {
            if (picture.isAnsweredBy(player, report.getLabel(), report.getRequestTick())) {
                picture.measured = report;
            }
        }
    }

    /** Forgets a player's steps, and marks the pictures asked of them as never to be reported. */
    public static synchronized void loggedOut(UUID player) {
        STEPS.remove(player);
        HOLDS.remove(player);
        for (Picture picture : kept()) {
            if (picture.player.equals(player) && picture.saved == null) {
                picture.playerLeft = true;
            }
        }
    }

    /**
     * Keeps a picture for something that is not a run, whoever asked it. {@link #dropPicture} must be
     * called for it once nobody waits for it any more.
     */
    public static synchronized Picture watchPicture(UUID player, String playerName, String label, long requestTick) {
        Picture picture = new Picture(player, playerName, false, null, label, requestTick);
        WATCHED_PICTURES.add(picture);
        return picture;
    }

    /** Lets a watched picture go; its own answer is then nobody's here. */
    public static synchronized void dropPicture(Picture picture) {
        WATCHED_PICTURES.remove(picture);
    }

    private static List<Picture> kept() {
        List<Picture> all = new ArrayList<Picture>(WATCHED_PICTURES);
        for (Map<String, Picture> pictures : PICTURES.values()) {
            all.addAll(pictures.values());
        }
        return all;
    }

    /** Forgets everything a run kept. Called when the run ends, however it ends. */
    static synchronized void forget(BundleExecution execution) {
        WATCHED.remove(execution);
        PICTURES.remove(execution);
        for (Map<BundleExecution, Map<String, String>> runs : HOLDS.values()) {
            runs.remove(execution);
        }
        for (LinkedHashMap<String, Step> steps : STEPS.values()) {
            Iterator<Step> it = steps.values().iterator();
            while (it.hasNext()) {
                if (it.next().execution == execution) {
                    it.remove();
                }
            }
        }
    }

    private static void watch(final BundleExecution execution) {
        if (WATCHED.add(execution)) {
            execution.addCompletionListener(new BundleExecution.CompletionListener() {
                @Override
                public void completed(BundleExecution ended, boolean discardedOnServerStop) {
                    forget(ended);
                }
            });
        }
    }

    /** For tests. */
    static synchronized void resetForTesting() {
        STEPS.clear();
        HOLDS.clear();
        PICTURES.clear();
        WATCHED_PICTURES.clear();
        WATCHED.clear();
    }

    /** Forgets a player's steps when they leave. Registered on the event bus at mod start. */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null) {
                loggedOut(event.player.getUniqueID());
            }
        }
    }
}
