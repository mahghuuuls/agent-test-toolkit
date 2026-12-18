package com.mahghuuuls.agenttesttoolkit.client.record;

import net.minecraft.client.Minecraft;

/**
 * One kind of client recording: says whether it can work here, watches, and writes its lines.
 * {@link Recordings} owns everything the kinds share: the limits, the start and end records, and
 * registering this object, so a kind that is not recording hears nothing. A recorder is made for
 * one recording and used once. It only reads: it never cancels, changes or consumes what it watches.
 */
interface Recorder {

    /** Why this kind cannot work on this client now; null when it can. */
    String refusal(Minecraft mc);

    /** The most lines of one client tick; more are counted as omitted. */
    int linesPerTick();

    /** Whether the player sees a chat line when this kind starts and ends, whatever else is quiet. */
    default boolean tellsPlayer() {
        return false;
    }

    /** The recording starts; called before this object is registered. */
    void begin(Minecraft mc, Lines lines);

    /** The end of each client tick, for a kind that gathers a tick's events into one line. */
    void tickEnd(Minecraft mc);

    /** The recording ends, for a kind that writes a summary; the world may be gone already. */
    void finish(Minecraft mc);
}
