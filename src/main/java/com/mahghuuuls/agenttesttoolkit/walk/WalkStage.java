package com.mahghuuuls.agenttesttoolkit.walk;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;

/** The game around the owner's tour. */
public interface WalkStage {

    /** The owner pressed start: remembers where and how they are, which is how they get back. */
    void begin();

    /** Puts the owner at the place once and lets them go; they may fly from there. */
    void go(WalkPlace place);

    /** Shows the owner where the tour stands, or, when it is over, takes the panel away. */
    void show(WalkRun run);

    /** Why the tour cannot go on, such as {@code died}; null while it can. */
    String interrupted();

    /** @return whether the owner is back where they were at {@link #begin}; false for a dead one or one who is gone */
    boolean comeBack();

    /** Where the owner stands and looks at this moment, for the record of an answer. */
    Spot spot();

    /** Where the records say they were written. */
    RecordContext.Snapshot context();

    /** The owner's exact place, view and dimension. */
    final class Spot {
        public final int dimension;
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;

        public Spot(int dimension, double x, double y, double z, float yaw, float pitch) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }
}
