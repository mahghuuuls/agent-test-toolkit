package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Waits until every picture of one {@code screenshots} command is settled: saved, failed, or its
 * player gone. It ends by its own ticks rather than by the run's limit, so a late picture is a
 * result of this command, with its own key and the other pictures beside it.
 *
 * <p>Writes one {@code SCREENSHOT_GROUP} record, and a line for each player, when it ends, however
 * it ends: a run that stops half way still says which pictures it has.
 */
public final class ScreenshotGroupWait implements WaitCondition {

    public static final String KIND = "screenshots";
    /** Not every picture of the group was saved. */
    public static final String KEY_INCOMPLETE = "devtool.screenshots.incomplete";

    private final String label;
    private final List<ClientReports.Picture> pictures;
    private final int limitTicks;
    private final Supplier<RecordContext.Snapshot> context;
    private boolean written;

    /**
     * @param pictures   the pictures asked, in the order the players were named
     * @param limitTicks when a picture not settled is late, counted from the wait's start
     * @param context    where and when the records are written, read as they are
     */
    public ScreenshotGroupWait(String label, List<ClientReports.Picture> pictures, int limitTicks,
                               Supplier<RecordContext.Snapshot> context) {
        this.label = label;
        this.pictures = new ArrayList<ClientReports.Picture>(pictures);
        this.limitTicks = limitTicks;
        this.context = context;
    }

    private static String outcome(ClientReports.Picture picture) {
        if (picture.saved != null) {
            return picture.saved.booleanValue() ? "saved" : "failed";
        }
        return picture.playerLeft ? "left" : "late";
    }

    private int count(String outcome) {
        int found = 0;
        for (ClientReports.Picture picture : pictures) {
            found += outcome(picture).equals(outcome) ? 1 : 0;
        }
        return found;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        if (count("saved") == pictures.size()) {
            return Poll.satisfied();
        }
        if (count("late") > 0 && elapsedTicks < limitTicks) {
            return Poll.pending();
        }
        StringBuilder detail = new StringBuilder("label=").append(label);
        for (ClientReports.Picture picture : pictures) {
            if (!"saved".equals(outcome(picture))) {
                detail.append(' ').append(picture.playerName).append('=').append(outcome(picture));
            }
        }
        return Poll.failed(KEY_INCOMPLETE, detail.toString());
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void describe(LogRecord record) {
        record.add("label", label).add("asked", pictures.size()).add("saved", count("saved"))
                .add("failed", count("failed")).add("missing", count("left") + count("late"));
    }

    @Override
    public void ended() {
        if (written) {
            return;
        }
        written = true;
        long first = Long.MAX_VALUE;
        long last = Long.MIN_VALUE;
        for (ClientReports.Picture picture : pictures) {
            if (picture.getFile() != null) {
                first = Math.min(first, picture.frameClientTick);
                last = Math.max(last, picture.frameClientTick);
            }
        }
        LogRecord group = stamped(EventType.SCREENSHOT_GROUP);
        describe(group);
        group.add("requestTick", pictures.get(0).requestTick);
        if (last >= first) {
            // Between the clients' own copies of the world's clock.
            group.add("tickSpread", last - first);
        }
        ToolkitLog.write(group);
        for (ClientReports.Picture picture : pictures) {
            LogRecord line = stamped(EventType.SCREENSHOT_GROUP_PLAYER).add("group", label)
                    .add("player", picture.playerName).add("label", picture.label).add("outcome", outcome(picture));
            if (picture.saved != null) {
                line.add("file", picture.file).add("frameClientTick", picture.frameClientTick)
                        .add("reason", picture.reason);
            }
            ToolkitLog.write(line);
        }
    }

    private LogRecord stamped(EventType type) {
        LogRecord record = RecordContext.stamp(LogRecord.of(type), context.get());
        SessionStamp.apply(record);
        return record;
    }
}
