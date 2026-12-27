package com.mahghuuuls.agenttesttoolkit.land;

/**
 * A rectangle of land given by two block corners, and the chunks it touches.
 *
 * <p>Pure. Counts are long: a slipped digit makes a rectangle whose chunks no int can hold, and it
 * must be refused with its true size.
 */
public final class LandArea {

    private final int x1;
    private final int z1;
    private final int x2;
    private final int z2;

    /** The corners in any order. */
    public LandArea(int xa, int za, int xb, int zb) {
        x1 = Math.min(xa, xb);
        z1 = Math.min(za, zb);
        x2 = Math.max(xa, xb);
        z2 = Math.max(za, zb);
    }

    public int minChunkX() {
        return x1 >> 4;
    }

    public int minChunkZ() {
        return z1 >> 4;
    }

    public int maxChunkX() {
        return x2 >> 4;
    }

    public int maxChunkZ() {
        return z2 >> 4;
    }

    private long chunksWide() {
        return (long) maxChunkX() - minChunkX() + 1;
    }

    private long chunksDeep() {
        return (long) maxChunkZ() - minChunkZ() + 1;
    }

    /** The chunks the rectangle touches. */
    public long chunks() {
        return chunksWide() * chunksDeep();
    }

    /**
     * The chunks with one more on every side. The game finishes a chunk, and runs what flows or
     * grows at its edge, only when its neighbours are loaded.
     */
    public long chunksWithBorder() {
        return (chunksWide() + 2) * (chunksDeep() + 2);
    }

    public boolean containsChunk(int chunkX, int chunkZ) {
        return chunkX >= minChunkX() && chunkX <= maxChunkX() && chunkZ >= minChunkZ() && chunkZ <= maxChunkZ();
    }

    /** The {@code index}th chunk of the area with its border, x then z; row by row, so neighbours come together. */
    public int[] borderChunk(long index) {
        long wide = chunksWide() + 2;
        return new int[] {(int) (minChunkX() - 1 + index % wide), (int) (minChunkZ() - 1 + index / wide)};
    }

    /** {@code x1,z1..x2,z2} in blocks, as asked, low corner first. */
    @Override
    public String toString() {
        return x1 + "," + z1 + ".." + x2 + "," + z2;
    }
}
