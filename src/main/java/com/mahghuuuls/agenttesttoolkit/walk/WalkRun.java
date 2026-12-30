package com.mahghuuuls.agenttesttoolkit.walk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * One owner's tour from its first message to its end: the order of the places, the answers, and the
 * end that always comes once. The owner's keys come over the network, so each names the step it was
 * pressed for; one for an earlier step, such as the second half of a double press, does nothing. Only
 * the stop always counts: whoever wants to end it means the whole tour.
 */
public final class WalkRun {

    /** What a key means. Sent by its number: new ones go to the end. */
    public enum Press {
        /** On from the start, from a place without a new answer, and over the end. */
        NEXT,
        BACK,
        GOOD,
        /** With the picture's file, or why there is none. The owner stays, and may write a note. */
        WRONG,
        /** After {@link #WRONG}: on, with the owner's words or without. */
        NOTE,
        STOP
    }

    /** Where the tour stands. Sent by its number: new ones go to the end. */
    public enum Phase {
        /** Nobody was moved yet: the owner starts it. */
        READY,
        PLACE,
        /** After the last place: is it over? */
        ASK,
        OVER
    }

    public static final String DONE = "done";
    public static final String BY_PLAYER = "player";
    public static final String STOPPED = "stop";
    public static final String LIMIT = "limit";
    public static final String LEFT = "left";
    public static final String DIED = "died";
    public static final String SESSION_STOPPED = "sessionStopped";
    public static final String SERVER_STOPPING = "serverStopping";
    static final String ERROR = "error";

    /** Told of each answer as it is given, so none waits for the tour's end. */
    public interface Listener {
        void answered(WalkRun run, int index, WalkAnswer answer);
    }

    private final String label;
    private final String player;
    private final List<WalkPlace> places;
    private final WalkStage stage;
    private final int limitTicks;
    private final Listener listener;
    private final Consumer<WalkRun> whenOver;
    private final List<WalkAnswer> answers;

    private Phase phase = Phase.READY;
    private int index;
    private int step = 1;
    private int ticks;
    private boolean ending;
    private boolean returned;
    private String endedBy;
    private RuntimeException problem;

    public WalkRun(String label, String player, List<WalkPlace> places, WalkStage stage, int limitTicks,
                   Listener listener, Consumer<WalkRun> whenOver) {
        if (places.isEmpty()) {
            throw new IllegalArgumentException("a tour needs a place");
        }
        this.label = label;
        this.player = player;
        this.places = new ArrayList<WalkPlace>(places);
        this.stage = stage;
        this.limitTicks = limitTicks;
        this.listener = listener;
        this.whenOver = whenOver;
        this.answers = new ArrayList<WalkAnswer>(Collections.nCopies(places.size(), WalkAnswer.NONE));
    }

    /** One key of the owner. Out of place or out of date, it changes nothing. */
    void press(int forStep, Press press, String text, String file) {
        // A step this tour has not reached is of another tour with the same label.
        if (ending || (press == Press.STOP ? forStep > step : forStep != step)) {
            return;
        }
        try {
            apply(press, text, file);
        } catch (RuntimeException broken) {
            fail(broken);
        }
    }

    private void apply(Press press, String text, String file) {
        if (press == Press.STOP) {
            end(BY_PLAYER);
        } else if (phase == Phase.READY) {
            if (press == Press.NEXT) {
                stage.begin();
                visit(0);
            }
        } else if (phase == Phase.ASK) {
            if (press == Press.NEXT) {
                end(DONE);
            } else if (press == Press.BACK) {
                visit(places.size() - 1);
            }
        } else {
            atPlace(press, text, file);
        }
    }

    private void atPlace(Press press, String text, String file) {
        switch (press) {
            case GOOD:
                answer(new WalkAnswer(WalkAnswer.GOOD, null, null, null));
                next();
                break;
            case WRONG:
                answer(new WalkAnswer(WalkAnswer.WRONG, null, file.isEmpty() ? null : file,
                        file.isEmpty() ? text : null));
                // Shown, but no new step: the note the owner may be writing belongs to this one.
                stage.show(this);
                break;
            case NOTE:
                if (!WalkAnswer.WRONG.equals(answers.get(index).getAnswer())) {
                    return;
                }
                if (!text.isEmpty()) {
                    answer(answers.get(index).withNote(text));
                }
                next();
                break;
            case NEXT:
                next();
                break;
            case BACK:
                if (index > 0) {
                    visit(index - 1);
                }
                break;
            default:
                break;
        }
    }

    private void answer(WalkAnswer answer) {
        answers.set(index, answer);
        listener.answered(this, index, answer);
    }

    private void next() {
        if (index + 1 < places.size()) {
            visit(index + 1);
        } else {
            phase = Phase.ASK;
            step++;
            stage.show(this);
        }
    }

    private void visit(int next) {
        phase = Phase.PLACE;
        index = next;
        step++;
        stage.go(places.get(index));
        stage.show(this);
    }

    /** Shows the owner the start. */
    void open() {
        try {
            stage.show(this);
        } catch (RuntimeException broken) {
            fail(broken);
        }
    }

    void tick() {
        if (ending) {
            return;
        }
        String interrupted;
        try {
            interrupted = stage.interrupted();
        } catch (RuntimeException broken) {
            fail(broken);
            return;
        }
        if (interrupted != null) {
            end(interrupted);
        } else if (++ticks >= limitTicks) {
            end(LIMIT);
        }
    }

    private void fail(RuntimeException broken) {
        problem = broken;
        end(ERROR);
    }

    /** Ends the tour and brings the owner back. Does nothing when it already ended. */
    void end(String why) {
        if (ending) {
            return;
        }
        ending = true;
        // Before the start nobody was moved, so there is no way back to go.
        boolean moved = phase != Phase.READY;
        phase = Phase.OVER;
        endedBy = why;
        try {
            returned = !moved || stage.comeBack();
        } catch (RuntimeException broken) {
            problem = problem == null ? broken : problem;
        }
        try {
            stage.show(this);
        } catch (RuntimeException broken) {
            problem = problem == null ? broken : problem;
        }
        whenOver.accept(this);
    }

    public String getLabel() {
        return label;
    }

    public String getPlayer() {
        return player;
    }

    public List<WalkPlace> getPlaces() {
        return places;
    }

    public Phase getPhase() {
        return phase;
    }

    /** The place the owner was sent to last, from 0. */
    public int getIndex() {
        return index;
    }

    /** The number a key must name to count. */
    public int getStep() {
        return step;
    }

    public WalkAnswer getAnswer(int place) {
        return answers.get(place);
    }

    public int count(String answer) {
        int found = 0;
        for (WalkAnswer given : answers) {
            found += given.getAnswer().equals(answer) ? 1 : 0;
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

    /** The owner themselves ended it, after the last place or before. */
    public boolean isEndedByOwner() {
        return DONE.equals(endedBy) || BY_PLAYER.equals(endedBy);
    }

    RuntimeException getProblem() {
        return problem;
    }

    WalkStage getStage() {
        return stage;
    }
}
