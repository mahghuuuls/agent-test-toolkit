package com.mahghuuuls.agenttesttoolkit.client.record;

import java.util.HashSet;
import java.util.Set;

/**
 * How many different players each frame drew, from what the game says of every one before and
 * after it is drawn. A player drawn twice in a frame, as for a shadow, counts once; the player at
 * the computer is told apart, and so is one a mod drew in the game's place, for which the game
 * says nothing afterward.
 */
final class DrawnPlayers {

    private final int asked;
    private final Set<Integer> begun = new HashSet<Integer>();
    private final Set<Integer> drawn = new HashSet<Integer>();
    private boolean open;
    private int frames;
    private int min;
    private int max;
    private int takenOver;
    private int below;
    private boolean selfDrawn;

    /** @param asked how many other players each frame should draw; 0 when none are asked */
    DrawnPlayers(int asked) {
        this.asked = asked;
    }

    /** The start of a frame, which ends the one before. */
    void frameStart() {
        if (open) {
            int count = drawn.size();
            min = frames == 0 ? count : Math.min(min, count);
            max = Math.max(max, count);
            begun.removeAll(drawn);
            takenOver = Math.max(takenOver, begun.size());
            below += count < asked ? 1 : 0;
            frames++;
        }
        open = true;
        begun.clear();
        drawn.clear();
    }

    /** Another player is about to be drawn. */
    void begun(int id) {
        begun.add(id);
    }

    /** Another player was drawn. */
    void drawn(int id) {
        drawn.add(id);
    }

    void selfDrawn() {
        selfDrawn |= open;
    }

    /** The other players drawn since the last frame started. */
    int inLastFrame() {
        return drawn.size();
    }

    int frames() {
        return frames;
    }

    int min() {
        return min;
    }

    int max() {
        return max;
    }

    int takenOver() {
        return takenOver;
    }

    /** How many frames drew fewer than asked. */
    int below() {
        return below;
    }

    boolean isSelfDrawn() {
        return selfDrawn;
    }

    /** Whether every frame drew as many as asked, and there was one. */
    boolean isComplete() {
        return frames > 0 && below == 0;
    }
}
