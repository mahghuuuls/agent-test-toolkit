package com.mahghuuuls.agenttesttoolkit.tour;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The tours of the server, at most one for a player, and the records each writes when it ends. */
public final class Tours {

    /** The player is on a tour already. */
    public static final String KEY_ACTIVE = "devtool.tour.active";

    private static final Map<UUID, TourRun> TOURS = new LinkedHashMap<UUID, TourRun>();

    private Tours() {
    }

    /** Starts a tour of a player who is not on one; the caller has refused every other. */
    public static TourRun start(final UUID player, String name, String label, List<TourPlace> places, TourStage stage,
                                int limitTicks) {
        if (TOURS.containsKey(player)) {
            throw new IllegalStateException("already on a tour: " + name);
        }
        TourRun run = new TourRun(label, name, places, stage, limitTicks, over -> {
            TOURS.remove(player);
            try {
                write(over);
            } catch (RuntimeException broken) {
                // The tour is over and the player is back: a record that cannot be written must be said
                // here, or a tour that ends by itself would lose its report without a word.
                ToolkitLog.error("The picture tour's records could not be written", label + ": " + broken);
            }
        });
        TOURS.put(player, run);
        run.start();
        return run;
    }

    public static boolean isOn(UUID player) {
        return TOURS.containsKey(player);
    }

    static boolean any() {
        return !TOURS.isEmpty();
    }

    static void tick() {
        for (TourRun run : running()) {
            run.tick();
        }
    }

    /** Ends this player's tour. @return the tour, now over; null when the player was on none */
    public static TourRun end(UUID player, String why) {
        TourRun run = TOURS.get(player);
        if (run != null) {
            run.end(why);
        }
        return run;
    }

    public static void endAll(String why) {
        for (TourRun run : running()) {
            run.end(why);
        }
    }

    /** Forgets tours of a server that ended without its stop: their players went with it. */
    public static void clear() {
        TOURS.clear();
    }

    private static List<TourRun> running() {
        return new ArrayList<TourRun>(TOURS.values());
    }

    private static void write(TourRun run) {
        if (run.getProblem() != null) {
            ToolkitLog.error("The picture tour broke", run.getLabel() + ": " + run.getProblem());
        }
        RecordContext.Snapshot context = run.getStage().context();
        LogRecord whole = stamped(EventType.PICTURE_TOUR, context);
        describe(run, whole);
        ToolkitLog.write(whole);
        int number = 0;
        for (TourPlace place : run.getPlaces()) {
            TourPicture picture = run.getPictures().get(number++);
            LogRecord line = stamped(EventType.PICTURE_TOUR_STOP, context).add("tour", run.getLabel())
                    .add("place", number);
            describe(place, picture, line);
            ToolkitLog.write(line);
        }
    }

    /** One place and what became of its picture; only a saved picture has a file and a tick. */
    static void describe(TourPlace place, TourPicture picture, LogRecord line) {
        line.add("label", place.getLabel()).add("outcome", picture.getOutcome()).add("file", picture.getFile());
        if (picture.getFrameClientTick() != null) {
            line.add("frameClientTick", picture.getFrameClientTick().longValue());
        }
        line.add("reason", picture.getReason());
        if (picture.getViewCovered() != null) {
            line.add("eyesInBlock", picture.getEyesInBlock()).add("viewCovered", picture.getViewCovered().booleanValue());
        }
        line.addDecimal("x", place.getX());
        line.addDecimal("y", place.getY());
        line.addDecimal("z", place.getZ());
        line.addDecimal("yaw", place.getYaw());
        line.addDecimal("pitch", place.getPitch());
    }

    /** The tour as a whole: how many pictures were asked, what became of them, and the way back. */
    public static void describe(TourRun run, LogRecord record) {
        record.add("label", run.getLabel()).add("player", run.getPlayer()).add("asked", run.getPlaces().size())
                .add("saved", run.count(TourPicture.SAVED)).add("failed", run.count(TourPicture.FAILED))
                .add("landMissing", run.count(TourPicture.LAND_MISSING))
                .add("notReached", run.count(TourPicture.NOT_REACHED));
        if (run.isOver()) {
            record.add("returned", run.isReturned()).add("endedBy", run.getEndedBy());
        }
    }

    private static LogRecord stamped(EventType type, RecordContext.Snapshot context) {
        LogRecord record = RecordContext.stamp(LogRecord.of(type), context);
        SessionStamp.apply(record);
        return record;
    }
}
