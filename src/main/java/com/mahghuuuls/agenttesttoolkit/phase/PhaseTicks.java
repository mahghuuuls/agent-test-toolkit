package com.mahghuuuls.agenttesttoolkit.phase;

import com.mahghuuuls.agenttesttoolkit.logging.Durations;

import java.util.Arrays;
import java.util.Locale;

/** What one phase measured: each tick with the game's own time for it and the chunks it brought. Pure. */
final class PhaseTicks {

    private final Durations times = new Durations();
    private long[] ticks = new long[1024];
    private int[] loaded = new int[1024];
    private int[] decorated = new int[1024];
    private int loadedNow;
    private int decoratedNow;
    private int loadedInAll;
    private int decoratedInAll;
    private int players;

    void chunkLoaded() {
        loadedNow++;
        loadedInAll++;
    }

    void chunkDecorated() {
        decoratedNow++;
        decoratedInAll++;
    }

    void tick(long worldTick, long nanos, int playersOnline) {
        int at = times.count();
        if (at == ticks.length) {
            ticks = Arrays.copyOf(ticks, at * 2);
            loaded = Arrays.copyOf(loaded, at * 2);
            decorated = Arrays.copyOf(decorated, at * 2);
        }
        ticks[at] = worldTick;
        loaded[at] = loadedNow;
        decorated[at] = decoratedNow;
        times.add(nanos);
        loadedNow = 0;
        decoratedNow = 0;
        players = Math.max(players, playersOnline);
    }

    Durations times() {
        return times;
    }

    /** The world tick of the longest one; only with at least one tick. */
    long longestTick() {
        return ticks[times.longest()];
    }

    int chunksLoaded() {
        return loadedInAll;
    }

    int chunksDecorated() {
        return decoratedInAll;
    }

    /** The most players that were online at the end of one of the ticks. */
    int players() {
        return players;
    }

    /** One line for each tick after the line of names. */
    String csv() {
        StringBuilder text = new StringBuilder("tick,ms,chunksLoaded,chunksDecorated\n");
        for (int i = 0; i < times.count(); i++) {
            text.append(ticks[i]).append(',').append(String.format(Locale.ROOT, "%.3f", times.millis(i))).append(',')
                    .append(loaded[i]).append(',').append(decorated[i]).append('\n');
        }
        return text.toString();
    }
}
