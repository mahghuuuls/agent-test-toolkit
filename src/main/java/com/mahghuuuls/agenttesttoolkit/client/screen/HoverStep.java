package com.mahghuuuls.agenttesttoolkit.client.screen;

import com.mahghuuuls.agenttesttoolkit.client.HeldModifiers;
import com.mahghuuuls.agenttesttoolkit.client.HoverKeys;
import com.mahghuuuls.agenttesttoolkit.client.Pointer;
import com.mahghuuuls.agenttesttoolkit.client.ScreenshotTaker;
import com.mahghuuuls.agenttesttoolkit.client.TooltipLines;
import com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One hover: the game's pointer held at a point of the open screen for some client ticks, so the
 * screen and other mods see that point as the mouse and draw what they draw there, with the
 * tooltip drawn during it kept, a picture at its last tick when asked, and the pointer given back
 * or parked at the end.
 *
 * <p>A tooltip is seen when it is drawn through Forge's tooltip drawing, whose first event,
 * {@code RenderTooltipEvent.Pre}, carries the stack and the final lines before they are wrapped
 * to the screen, also when another mod cancels the drawing to draw it its own way; one drawn
 * another way is not seen, and the record says {@code tooltip=notObserved}, never that there was
 * none. Nothing is decided before a frame was drawn with the pointer at the point. It writes one {@code HOVER} record and
 * tells its owner the outcome, the same for a step in a world and a request at a menu.
 *
 * <p>Client thread only: started at a client tick end, then advanced at each tick end.
 */
public final class HoverStep {

    /** How the hover ended, for its owner's own record and answer. */
    public interface Done {
        /** The first frame was drawn with the pointer in place; the hover goes on. Told at most once. */
        void started();

        void finished(String result, String reason, Map<String, String> fields);
    }

    /** The game's pointer cannot be written. */
    public static final String REASON_ROUTE_UNAVAILABLE = "routeUnavailable";
    /** A point outside the open screen. */
    public static final String REASON_BAD_ARGUMENTS = "badArguments";
    /** The longest wait, in client ticks, for the picture asked at the last tick to be saved or fail. */
    static final int PICTURE_WAIT_TICKS = 40;

    private final Pointer pointer;
    private final GuiScreen screen;
    private final String screenName;
    private final int x;
    private final int y;
    private final int ticks;
    private final String expectedItem;
    private final String picture;
    private final String pictureHide;
    private final long pictureStamp;
    private final boolean park;
    /** Compares what it saw with the expected item and records the match, never failing on it. */
    private final boolean probe;
    /** The picture is a world step's, so a server new enough is told how it went. */
    private final boolean reportPicture;
    /** The modifier keys, as written ({@code shift,ctrl,alt}); empty for none. */
    private final String keyWords;
    /** Those keys, held from the start to the end or until let go early; null for none. */
    private final HoverKeys keys;
    private final ScreenshotTaker screenshots;
    private final String requestKey;
    private final String requestValue;
    private final Done done;
    private long holdId;
    private int ticksLeft;
    private boolean ended;
    private boolean started;

    private boolean seen;
    private String seenItem = HoverDecision.NO_ITEM;
    private List<String> seenLines;

    private boolean pictureAsked;
    private int pictureWait;
    private int frameWait;
    /** {@code saved} or {@code failed}; also {@code notAsked} until a picture is asked; null while one is under way. */
    private String pictureOutcome = "notAsked";
    /** For a probe that ran its course, whether what it saw matched; null otherwise. */
    private Boolean matched;

    private HoverStep(Pointer pointer, GuiScreen screen, ScreenOptions options, long pictureStamp,
                      boolean reportPicture, ScreenshotTaker screenshots, String requestKey, String requestValue,
                      Done done) {
        this.pointer = pointer;
        this.screen = screen;
        this.screenName = screen.getClass().getName();
        this.x = options.getX();
        this.y = options.getY();
        this.ticks = options.getTicks();
        this.ticksLeft = ticks;
        this.expectedItem = options.getItem();
        this.picture = options.getScreenshot();
        this.pictureHide = options.getScreenshotHide();
        this.pictureStamp = pictureStamp;
        this.park = options.isPark();
        this.probe = options.isProbe();
        this.reportPicture = reportPicture;
        this.keyWords = options.modifierKeys();
        this.keys = HoverKeys.of(keyWords, screen);
        this.screenshots = screenshots;
        this.requestKey = requestKey;
        this.requestValue = requestValue;
        this.done = done;
    }

    /**
     * Starts a hover at a point of the open screen, which the caller has checked is open and is
     * the expected one, and whose modifier keys, when it names any, the caller has checked can be
     * held. A point outside the screen is refused {@code badArguments} through {@code done}, and a
     * pointer that cannot be written is ended at once with {@code placed=false}.
     *
     * @param options       the hover's words: its point, ticks, expected item, probe, park, picture
     *                      and modifier keys
     * @param pictureStamp  the number in the picture's file name: the request tick in a world, the
     *                      wall clock at a menu
     * @param reportPicture whether the picture is a world step's, which a 1.13.0 server is told of
     *                      so a bundle can wait for it; false at a menu
     * @param focused       whether the window has its focus now, and no step took it, which decides
     *                      whether a later loss of focus lets the modifier keys go
     * @param focusLosses   how many times {@code client focus lost} has run on this client
     * @param requestKey    the request's own field on the record: {@code requestTick} or {@code id}
     * @return the running hover; null when it ended at once
     */
    public static HoverStep start(Minecraft mc, Pointer pointer, GuiScreen screen, ScreenOptions options,
                                  long pictureStamp, boolean reportPicture, ScreenshotTaker screenshots,
                                  boolean focused, int focusLosses, String requestKey, String requestValue,
                                  Done done) {
        int x = options.getX();
        int y = options.getY();
        if (x < 0 || y < 0 || x >= screen.width || y >= screen.height) {
            Map<String, String> fields = new LinkedHashMap<String, String>();
            fields.put("x", String.valueOf(x));
            fields.put("y", String.valueOf(y));
            fields.put("detail", "outsideScreen:" + screen.width + "x" + screen.height);
            done.finished("refused", REASON_BAD_ARGUMENTS, fields);
            return null;
        }
        HoverStep hover = new HoverStep(pointer, screen, options, pictureStamp, reportPicture, screenshots,
                requestKey, requestValue, done);
        hover.holdId = pointer.hold(mc, screen, x, y, false);
        if (hover.holdId == 0) {
            hover.end(mc, "failed", REASON_ROUTE_UNAVAILABLE, pointer.takeFailureName(), false, false);
            return null;
        }
        if (hover.keys != null) {
            hover.keys.hold(focused, focusLosses);
        }
        return hover;
    }

    public boolean isEnded() {
        return ended;
    }

    /**
     * A client tick or a frame is about to start: the held modifier keys are written again, since
     * the keyboard library may have refilled its state, or let go for good once the hover's screen
     * is no longer the open one or focus was lost, by {@link HoverKeys}' rule.
     *
     * @param focused     whether the window has its focus, and no step took it
     * @param focusLosses how many times {@code client focus lost} has run on this client
     */
    public void keepKeys(Minecraft mc, boolean focused, int focusLosses) {
        if (keys != null && !ended) {
            keys.keep(mc.currentScreen, focused, focusLosses);
        }
    }

    /** A screen is about to open over or in place of the hover's: its modifier keys are let go at once. */
    public void screenOpening(Object opening) {
        if (keys != null) {
            keys.screenOpening(opening);
        }
    }

    /**
     * A tooltip about to be drawn, as {@code RenderTooltipEvent.Pre} gives it: kept while this hover
     * holds the pointer over its screen, the last one drawn winning.
     */
    public void tooltip(Minecraft mc, ItemStack stack, List<String> lines) {
        if (ended || !pointer.holds(holdId) || mc.currentScreen != screen || lines == null) {
            return;
        }
        seen = true;
        seenItem = stack == null || stack.isEmpty() ? HoverDecision.NO_ITEM : ScreenReader.itemName(stack);
        seenLines = new ArrayList<String>(lines);
    }

    /**
     * One client tick end: the hover ends when its screen is gone, when the pointer could not be
     * written again, or once its ticks ran out and its picture, when asked, is saved or failed.
     */
    public void tick(Minecraft mc) {
        if (ended) {
            return;
        }
        if (mc.currentScreen != screen) {
            end(mc, "failed", ScreenTargets.REASON_SCREEN_CHANGED, null, true, false);
            return;
        }
        if (!pointer.holds(holdId)) {
            // A library that failed names its exception; otherwise the pointer was let go while
            // this screen stayed, as when a screen about to open was then not opened.
            String failure = pointer.takeFailureName();
            end(mc, "failed", REASON_ROUTE_UNAVAILABLE, failure != null ? failure : HoverDecision.DETAIL_POINTER_LET_GO,
                    true, false);
            return;
        }
        if (!started && pointer.frames() >= 1) {
            started = true;
            done.started();
        }
        if (ticksLeft > 0 && --ticksLeft > 0) {
            return;
        }
        if (pointer.frames() < 1) {
            frameWait++;
        }
        if (HoverDecision.waitsForFrame(pointer.frames(), frameWait)) {
            return;
        }
        if (!picture.isEmpty() && !pictureAsked) {
            askPicture();
            return;
        }
        if (pictureOutcome == null && ++pictureWait < PICTURE_WAIT_TICKS) {
            return;
        }
        HoverDecision.Verdict verdict = HoverDecision.judge(expectedItem, seen, seenItem, probe);
        matched = verdict.matched;
        end(mc, verdict.result, verdict.reason, HoverDecision.frameDetail(pointer.frames()), true, false);
    }

    /**
     * Another step takes the pointer, or lets it go, before this hover ran out: it ends now with
     * that reason, and never parks, so it does not undo what that step did.
     */
    public void cutShort(Minecraft mc, String reason) {
        if (!ended) {
            end(mc, "failed", reason, null, true, true);
        }
    }

    /** The picture of the last tick, taken in the next frame, with the pointer still held. */
    private void askPicture() {
        pictureAsked = true;
        pictureOutcome = null;
        ScreenshotRequest request = new ScreenshotRequest(picture, 0, pictureStamp, pictureHide);
        ScreenshotTaker.Taken taken = new ScreenshotTaker.Taken() {
            @Override
            public void taken(boolean saved, String file, String why) {
                if (pictureOutcome == null) {
                    pictureOutcome = saved ? "saved" : "failed";
                }
            }
        };
        if (reportPicture) {
            screenshots.takeForStep(request, taken);
        } else {
            screenshots.takeLocal(request, taken);
        }
    }

    /**
     * Lets the modifier keys go, gives the pointer back, or parks it when asked; writes the
     * {@code HOVER} record and tells the owner. A picture still under way when the hover ends is
     * {@code failed} in the record, since nothing waits for it any more; a hover that asked no
     * picture has no {@code picture} field.
     */
    private void end(Minecraft mc, String result, String reason, String detail, boolean placed, boolean cut) {
        ended = true;
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("x", String.valueOf(x));
        fields.put("y", String.valueOf(y));
        if (keys != null) {
            // What the game read just before the keys are let go: whether the hold reached it.
            fields.put("keys", keyWords);
            fields.put("keysSeen", HeldModifiers.seen());
            keys.release();
        }
        fields.put("placed", String.valueOf(placed));
        fields.put("tooltip", seen ? "drawn" : "notObserved");
        if (seen) {
            fields.put("item", seenItem);
            fields.putAll(TooltipLines.fields(seenLines));
        }
        if (!picture.isEmpty()) {
            fields.put("picture", pictureOutcome == null ? "failed" : pictureOutcome);
            fields.put("screenshot", picture);
        }
        HoverDecision.putJudgedFields(fields, probe, matched);
        // The parking point goes on the record only. The report to the server keeps within its
        // field limit by the owner's report rule, which drops tooltip lines past what fits.
        int[] parkedAt = placed ? putEnd(mc, fields, cut) : null;
        if (detail != null) {
            fields.put("detail", detail);
        }
        LogRecord record = LogRecord.of(EventType.HOVER).add("side", "CLIENT").add("screen", screenName)
                .add("result", result).add("reason", reason).add("ticks", ticks);
        if (!expectedItem.isEmpty()) {
            record.add("expectItem", expectedItem);
        }
        for (Map.Entry<String, String> field : fields.entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
        if (parkedAt != null) {
            record.add("parkX", parkedAt[0]).add("parkY", parkedAt[1]);
        }
        ToolkitLog.write(record.add(requestKey, requestValue));
        done.finished(result, reason, fields);
    }

    /**
     * {@code restored}, or {@code parked} when a park was asked; a park with no free corner gives
     * the pointer back instead. The parking point when parked; null otherwise.
     */
    private int[] putEnd(Minecraft mc, Map<String, String> fields, boolean cut) {
        if (HoverDecision.parksAtEnd(park, cut, pointer.holds(holdId), mc.currentScreen == screen)) {
            int[] corner = parkingPoint(mc, screen);
            long parked = corner == null ? 0 : pointer.hold(mc, screen, corner[0], corner[1], true);
            fields.put("parked", String.valueOf(parked != 0));
            if (parked != 0) {
                return corner;
            }
        }
        Boolean restored = pointer.release(holdId);
        fields.put("restored", String.valueOf(Boolean.TRUE.equals(restored)));
        return null;
    }

    /** The open screen's parking point, from the buttons and slots it lists; null when none is free. */
    public static int[] parkingPoint(Minecraft mc, GuiScreen screen) {
        ScreenReader.Info info = ScreenReader.read(mc, screen);
        return ScreenTargets.freeCorner(screen.width, screen.height, info.buttons, info.slots);
    }
}
