package com.mahghuuuls.agenttesttoolkit.walk;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The owners' tours of this server, the places prepared for the next ones, and their records. Server thread. */
public final class Walks {

    public static final String KEY_ACTIVE = "devtool.walk.active";
    public static final int MAX_PLACES = 64;

    private static final Map<UUID, WalkRun> RUNS = new LinkedHashMap<UUID, WalkRun>();
    /** By the tour's label, the places by their names, in the order they were first added. */
    private static final Map<String, Map<String, WalkPlace>> PREPARED = new HashMap<String, Map<String, WalkPlace>>();

    private Walks() {
    }

    /**
     * Adds a place, or gives one of the same name its new numbers and text, so a bundle that runs
     * again does not fail on its own places.
     *
     * @return how many places the tour has now; 0 when it is full and took no more
     */
    public static int prepare(String label, WalkPlace place) {
        Map<String, WalkPlace> places = PREPARED.computeIfAbsent(label, none -> new LinkedHashMap<String, WalkPlace>());
        if (places.size() >= MAX_PLACES && !places.containsKey(place.getName())) {
            return 0;
        }
        places.put(place.getName(), place);
        return places.size();
    }

    public static List<WalkPlace> prepared(String label) {
        Map<String, WalkPlace> places = PREPARED.get(label);
        return places == null ? new ArrayList<WalkPlace>() : new ArrayList<WalkPlace>(places.values());
    }

    /** Takes the prepared places on a tour. The caller has refused a player who is on one, and an empty tour. */
    public static WalkRun start(final UUID player, String name, String label, WalkStage stage, int limitTicks) {
        if (RUNS.containsKey(player)) {
            throw new IllegalStateException("already on a tour: " + name);
        }
        WalkRun run = new WalkRun(label, name, prepared(label), stage, limitTicks, Walks::writeAnswer, over -> {
            RUNS.remove(player);
            try {
                writeEnd(over);
            } catch (RuntimeException broken) {
                // The owner is back: a record that cannot be written must be said here, or be missed.
                ToolkitLog.error("The owner's tour could not be recorded", label + ": " + broken);
            }
        });
        PREPARED.remove(label);
        RUNS.put(player, run);
        ToolkitLog.write(whole(run, "ready").add("places", run.getPlaces().size()).add("limitTicks", limitTicks));
        run.open();
        return run;
    }

    /** A key from this player's own client. */
    public static void press(UUID player, String label, int step, WalkRun.Press press, String text, String file,
                             String keys, boolean keysTaken) {
        WalkRun run = RUNS.get(player);
        if (run == null || !run.getLabel().equals(label)) {
            return;
        }
        boolean waited = run.getPhase() == WalkRun.Phase.READY;
        run.press(step, press, text, file);
        if (waited && run.getPhase() == WalkRun.Phase.PLACE) {
            LogRecord record = whole(run, "started").add("keys", keys);
            if (keysTaken) {
                record.add("keysTaken", true);
            }
            ToolkitLog.write(record);
        }
    }

    public static boolean isOn(UUID player) {
        return RUNS.containsKey(player);
    }

    static void tick() {
        for (WalkRun run : running()) {
            run.tick();
        }
    }

    static boolean any() {
        return !RUNS.isEmpty();
    }

    /** Ends this player's tour. @return the tour, now over; null when the player was on none */
    public static WalkRun end(UUID player, String why) {
        WalkRun run = RUNS.get(player);
        if (run != null) {
            run.end(why);
        }
        return run;
    }

    /** Ends every tour and forgets the places prepared for others. */
    public static void endAll(String why) {
        for (WalkRun run : running()) {
            run.end(why);
        }
        PREPARED.clear();
    }

    /** For a new server: the players of the last one went with it. */
    public static void clear() {
        RUNS.clear();
        PREPARED.clear();
    }

    private static List<WalkRun> running() {
        return new ArrayList<WalkRun>(RUNS.values());
    }

    private static void writeAnswer(WalkRun run, int index, WalkAnswer answer) {
        LogRecord record = answer(run, index, answer, stamped(EventType.WALK_ANSWER, run.getStage().context()));
        WalkStage.Spot spot = run.getStage().spot();
        if (spot != null) {
            record.add("dimension", spot.dimension);
            record.addDecimal("posX", spot.x);
            record.addDecimal("posY", spot.y);
            record.addDecimal("posZ", spot.z);
            record.addDecimal("yaw", spot.yaw);
            record.addDecimal("pitch", spot.pitch);
        }
        ToolkitLog.write(record);
    }

    private static void writeEnd(WalkRun run) {
        if (run.getProblem() != null) {
            ToolkitLog.error("The owner's tour broke", run.getLabel() + ": " + run.getProblem());
        }
        RecordContext.Snapshot context = run.getStage().context();
        for (int i = 0; i < run.getPlaces().size(); i++) {
            WalkPlace place = run.getPlaces().get(i);
            LogRecord record = answer(run, i, run.getAnswer(i), stamped(EventType.WALK_PLACE, context));
            record.addDecimal("x", place.getX());
            record.addDecimal("y", place.getY());
            record.addDecimal("z", place.getZ());
            record.addDecimal("yaw", place.getYaw());
            record.addDecimal("pitch", place.getPitch());
            ToolkitLog.write(record);
        }
        LogRecord whole = whole(run, "ended");
        describe(run, whole);
        ToolkitLog.write(whole);
    }

    private static LogRecord answer(WalkRun run, int index, WalkAnswer answer, LogRecord record) {
        return record.add("label", run.getLabel()).add("player", run.getPlayer())
                .add("place", run.getPlaces().get(index).getName()).add("index", index + 1)
                .add("answer", answer.getAnswer()).add("note", answer.getNote()).add("file", answer.getFile())
                .add("pictureReason", answer.getPictureReason());
    }

    /** How many places have which answer, and how the tour ended when it did. */
    public static void describe(WalkRun run, LogRecord record) {
        record.add("good", run.count(WalkAnswer.GOOD)).add("wrong", run.count(WalkAnswer.WRONG))
                .add("notAnswered", run.count(WalkAnswer.NOT_ANSWERED));
        if (run.isOver()) {
            record.add("endedBy", run.getEndedBy()).add("returned", run.isReturned());
        }
    }

    private static LogRecord whole(WalkRun run, String action) {
        return stamped(EventType.WALK, run.getStage().context()).add("action", action).add("label", run.getLabel())
                .add("player", run.getPlayer());
    }

    private static LogRecord stamped(EventType type, RecordContext.Snapshot context) {
        LogRecord record = RecordContext.stamp(LogRecord.of(type), context);
        SessionStamp.apply(record);
        return record;
    }
}
