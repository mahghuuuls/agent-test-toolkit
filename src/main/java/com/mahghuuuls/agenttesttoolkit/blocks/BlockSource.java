package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;

/** The blocks of one loaded dimension. The game is behind it, so the jobs are tested without one. */
public interface BlockSource {

    /** Never loads the chunk. */
    boolean isLoaded(int chunkX, int chunkZ);

    /**
     * Whether a loaded chunk holds nothing but air in this part of 16 blocks height, so its blocks need
     * no reading.
     */
    boolean isAllAir(int chunkX, int chunkZ, int section);

    /** The block's state in a loaded chunk: the same object for the same state, so it can be a key. */
    Object stateAt(int x, int y, int z);

    /** The state of air. */
    Object air();

    /** The state by registry name, such as {@code minecraft:stone[variant=granite]}. */
    String nameOf(Object state);

    /** The block light stored in a loaded chunk. */
    int blockLight(int x, int y, int z);

    /** The sky light stored in a loaded chunk; 0 in a dimension without a sky. */
    int skyLight(int x, int y, int z);

    /** Whether the game has finished the light of a loaded chunk. */
    boolean isLightFinished(int chunkX, int chunkZ);

    /** Gives the block one update, as a change of its neighbour does. */
    void update(int x, int y, int z);

    int dimension();

    long worldTick();

    RecordContext.Snapshot context();
}
