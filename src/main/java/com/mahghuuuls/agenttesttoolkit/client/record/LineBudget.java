package com.mahghuuuls.agenttesttoolkit.client.record;

/**
 * Counts one recording's lines against its two limits: those of one client tick and those of the
 * whole recording. What a limit leaves out is counted, so a record can say so. Pure.
 */
final class LineBudget {

    private final int perTick;
    private final int total;
    private int thisTick;
    private int lines;
    private int omitted;

    LineBudget(int perTick, int total) {
        this.perTick = perTick;
        this.total = total;
    }

    /** Whether one more line may be written now; one that may not is counted as omitted. */
    boolean take() {
        if (isFull() || thisTick >= perTick) {
            omitted++;
            return false;
        }
        thisTick++;
        lines++;
        return true;
    }

    void omit(int entries) {
        omitted += entries;
    }

    void takeBack() {
        lines--;
    }

    void tickEnd() {
        thisTick = 0;
    }

    /** The whole recording's limit is reached: the recording ends. */
    boolean isFull() {
        return lines >= total;
    }

    int getLines() {
        return lines;
    }

    int getOmitted() {
        return omitted;
    }
}
