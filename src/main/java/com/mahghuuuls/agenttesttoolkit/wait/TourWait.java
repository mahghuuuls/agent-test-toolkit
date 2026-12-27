package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.tour.TourPicture;
import com.mahghuuuls.agenttesttoolkit.tour.TourRun;
import com.mahghuuuls.agenttesttoolkit.tour.Tours;

import java.util.UUID;

/** Holds a run until its picture tour is over; a run that ends first ends the tour, which brings the player back. */
public final class TourWait implements WaitCondition {

    public static final String KEY_INCOMPLETE = "devtool.tour.incomplete";

    private final UUID player;
    private final TourRun tour;

    public TourWait(UUID player, TourRun tour) {
        this.player = player;
        this.tour = tour;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        if (!tour.isOver()) {
            return Poll.pending();
        }
        return tour.isComplete() ? Poll.satisfied() : Poll.failed(KEY_INCOMPLETE, detail());
    }

    private String detail() {
        StringBuilder detail = new StringBuilder("label=").append(tour.getLabel()).append(" saved=")
                .append(tour.count(TourPicture.SAVED)).append(" of ").append(tour.getPlaces().size())
                .append(" returned=").append(tour.isReturned()).append(" endedBy=").append(tour.getEndedBy());
        for (int i = 0; i < tour.getPictures().size(); i++) {
            TourPicture picture = tour.getPictures().get(i);
            if (!TourPicture.SAVED.equals(picture.getOutcome()) && !TourPicture.NOT_REACHED.equals(picture.getOutcome())) {
                detail.append(' ').append(tour.getPlaces().get(i).getLabel()).append('=').append(picture.getReason());
            }
        }
        return detail.toString();
    }

    @Override
    public String kind() {
        return "tour";
    }

    @Override
    public void describe(LogRecord record) {
        Tours.describe(tour, record);
    }

    /** Only a tour that still goes on: the player may be on another one by now. */
    @Override
    public void ended() {
        if (!tour.isOver()) {
            Tours.end(player, TourRun.RUN_ENDED);
        }
    }
}
