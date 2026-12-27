package com.mahghuuuls.agenttesttoolkit.tour;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One tour: the player goes to each place in order, waits there for the picture, and comes back.
 *
 * <p>Every way a tour can end goes through {@link #end}, which brings the player back exactly once.
 * No other method may finish a tour, so there is no ending that leaves the player away.
 */
public final class TourRun {

    public static final String DONE = "done";
    public static final String STOPPED = "stop";
    public static final String RUN_ENDED = "runEnded";
    public static final String LEFT = "left";
    public static final String SESSION_STOPPED = "sessionStopped";
    public static final String SERVER_STOPPING = "serverStopping";
    public static final String ERROR = "error";
    /** The client did not say what became of a picture in the time it had. */
    static final String LATE = "late";

    private final String label;
    private final String player;
    private final List<TourPlace> places;
    private final TourStage stage;
    private final int limitTicks;
    private final Consumer<TourRun> whenOver;
    private final List<TourPicture> pictures = new ArrayList<TourPicture>();

    private String notAsked;
    private int waited;
    private int visited;
    private boolean ending;
    private boolean returned;
    private String endedBy;
    private RuntimeException problem;

    /**
     * @param limitTicks how long one picture may take, its wait for land included
     * @param whenOver   told once, after the player came back
     */
    public TourRun(String label, String player, List<TourPlace> places, TourStage stage, int limitTicks,
                   Consumer<TourRun> whenOver) {
        if (places.isEmpty()) {
            throw new IllegalArgumentException("a tour needs a place");
        }
        this.label = label;
        this.player = player;
        this.places = new ArrayList<TourPlace>(places);
        this.stage = stage;
        this.limitTicks = limitTicks;
        this.whenOver = whenOver;
    }

    /** Goes to the first place. */
    void start() {
        try {
            visit();
        } catch (RuntimeException broken) {
            fail(broken);
        }
    }

    /** Looks once a tick at the picture and the player, after the holds of the tick are judged. */
    void tick() {
        if (ending) {
            return;
        }
        try {
            step();
        } catch (RuntimeException broken) {
            fail(broken);
        }
    }

    private void step() {
        TourPicture picture = notAsked != null ? TourPicture.failed(notAsked) : stage.picture();
        if (picture == null && ++waited >= limitTicks) {
            picture = TourPicture.failed(LATE);
        }
        if (picture != null) {
            pictures.add(picture);
        }
        // After the picture, which was taken before the player went, and before the next place, so a
        // player who died or was taken away is never moved on.
        String interrupted = stage.interrupted();
        if (interrupted != null) {
            end(interrupted);
        } else if (picture != null) {
            if (pictures.size() == places.size()) {
                end(DONE);
            } else {
                visit();
            }
        }
    }

    private void visit() {
        waited = 0;
        visited++;
        notAsked = stage.visit(places.get(pictures.size()));
    }

    private void fail(RuntimeException broken) {
        problem = broken;
        end(ERROR);
    }

    /** Ends the tour and brings the player back. Does nothing when it already ended. */
    void end(String why) {
        if (ending) {
            return;
        }
        ending = true;
        endedBy = why;
        if (pictures.size() < visited) {
            // The player was at this place, and its picture was not settled.
            pictures.add(TourPicture.failed(why));
        }
        while (pictures.size() < places.size()) {
            pictures.add(TourPicture.UNREACHED);
        }
        try {
            returned = stage.comeBack();
        } catch (RuntimeException broken) {
            problem = problem == null ? broken : problem;
        }
        whenOver.accept(this);
    }

    public String getLabel() {
        return label;
    }

    /** The name of the player on the tour. */
    public String getPlayer() {
        return player;
    }

    public List<TourPlace> getPlaces() {
        return places;
    }

    /** One for each place, once the tour is over; before, one for each settled place. */
    public List<TourPicture> getPictures() {
        return pictures;
    }

    public int count(String outcome) {
        int found = 0;
        for (TourPicture picture : pictures) {
            found += picture.getOutcome().equals(outcome) ? 1 : 0;
        }
        return found;
    }

    public boolean isOver() {
        return endedBy != null;
    }

    /** Null while the tour goes on. */
    public String getEndedBy() {
        return endedBy;
    }

    public boolean isReturned() {
        return returned;
    }

    /** Every picture is saved and the player is back. */
    public boolean isComplete() {
        return isOver() && returned && count(TourPicture.SAVED) == places.size();
    }

    /** What broke the tour from inside; null when nothing did. */
    RuntimeException getProblem() {
        return problem;
    }

    TourStage getStage() {
        return stage;
    }
}
