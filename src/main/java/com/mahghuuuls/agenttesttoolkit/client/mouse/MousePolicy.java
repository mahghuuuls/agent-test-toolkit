package com.mahghuuuls.agenttesttoolkit.client.mouse;

/**
 * Who may take the person's mouse, and when it is given back, while the toolkit leaves the mouse
 * alone. Pure, so every case is tested without a game; {@link FreeMouseHelper} acts on the answers.
 *
 * <p>Only a person's own click takes the mouse. It is given back at once while the window is the
 * active one. While another window is in front it stays "due" until the window is active again:
 * the input library puts the mouse back where it was taken when it lets go, which would be a jump
 * for a person who is working in the other window. The operating system has freed the mouse there
 * already.
 */
final class MousePolicy {

    /** The library holds the mouse for the game: hidden, and kept in the window. */
    private boolean held;
    /** To be let go once the window is active again. */
    private boolean due;
    /** The game uses the toolkit's helper; false once another mod put its own in the place. */
    private boolean inPlace = true;

    /**
     * Whether the game still uses the toolkit's helper, asked before each click and tick. While it
     * does not, the other mod alone decides: a click takes nothing and a tick lets nothing go.
     */
    void inPlace(boolean inPlace) {
        this.inPlace = inPlace;
    }

    /**
     * A mouse button went down. True when the library must take the mouse now: a click by
     * {@link #takes}, unless the library holds it already. Taking it again would throw away the
     * clicks and releases still waiting in LWJGL 2's queue, so a button could stay down.
     *
     * @param libraryHolds the library holds the mouse for the game before this click
     */
    boolean click(boolean own, boolean worldOpen, boolean screenOpen, boolean windowActive, boolean libraryHolds) {
        if (!inPlace || !takes(own, worldOpen, screenOpen, windowActive)) {
            return false;
        }
        if (libraryHolds) {
            taken(true);
            return false;
        }
        return true;
    }

    /**
     * Whether a mouse button going down takes the mouse for play.
     *
     * @param own the toolkit made the click, so nobody asked for the mouse
     */
    static boolean takes(boolean own, boolean worldOpen, boolean screenOpen, boolean windowActive) {
        return !own && worldOpen && !screenOpen && windowActive;
    }

    /** A person's click was acted on; {@code really} is whether the library holds the mouse now. */
    void taken(boolean really) {
        held = really;
        due = false;
    }

    /** The game gives the mouse up. True when it must be let go now. */
    boolean giveBack(boolean windowActive) {
        if (!held) {
            return false;
        }
        if (!windowActive) {
            due = true;
            return false;
        }
        held = false;
        due = false;
        return true;
    }

    /**
     * One client tick, after the game read the tick's clicks, so a click that brought the window
     * back to the front keeps the mouse. True when it must be let go now.
     */
    boolean tick(boolean worldOpen, boolean screenOpen, boolean windowActive) {
        if (!inPlace || !held || windowActive && !due && worldOpen && !screenOpen) {
            return false;
        }
        return giveBack(windowActive);
    }

    /** Whether the mouse's movement turns the player: only while it is held for play. */
    boolean turnsPlayer() {
        return held && !due;
    }
}
