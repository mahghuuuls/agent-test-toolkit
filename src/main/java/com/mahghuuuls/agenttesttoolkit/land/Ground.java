package com.mahghuuuls.agenttesttoolkit.land;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;

/** The land of one dimension, as a hold loads and keeps it. The game is behind it, so a hold is tested without one. */
public interface Ground {

    /** Loads the chunk, making it when it is new, and keeps it loaded. True when it was new. */
    boolean loadAndKeep(int chunkX, int chunkZ);

    boolean isLoaded(int chunkX, int chunkZ);

    /** Whether the generator has put its trees, ores and buildings in a loaded chunk. */
    boolean isDecorated(int chunkX, int chunkZ);

    /** Lets go of every chunk kept; the game then unloads them as it does any other. */
    void letGo();

    /** Gives back one chunk of what is kept; false when nothing is left to give back. */
    boolean letGoOne();

    int dimension();

    RecordContext.Snapshot context();
}
