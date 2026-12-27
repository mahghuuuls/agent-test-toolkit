package com.mahghuuuls.agenttesttoolkit.blocks;

/** A box of blocks by two corners, both inside it, cut into the chunk sections it touches. Pure. */
public final class BlockBox {

    public final int x1;
    public final int y1;
    public final int z1;
    public final int x2;
    public final int y2;
    public final int z2;

    /** The corners in any order. */
    public BlockBox(int xa, int ya, int za, int xb, int yb, int zb) {
        x1 = Math.min(xa, xb);
        y1 = Math.min(ya, yb);
        z1 = Math.min(za, zb);
        x2 = Math.max(xa, xb);
        y2 = Math.max(ya, yb);
        z2 = Math.max(za, zb);
    }

    int sizeX() {
        return x2 - x1 + 1;
    }

    int sizeZ() {
        return z2 - z1 + 1;
    }

    /** Long, so a slipped digit is refused with its true size and does not wrap to a small one. */
    public long volume() {
        return (long) sizeX() * sizeZ() * (y2 - y1 + 1);
    }

    int chunksWide() {
        return (x2 >> 4) - (x1 >> 4) + 1;
    }

    int chunksDeep() {
        return (z2 >> 4) - (z1 >> 4) + 1;
    }

    public long chunks() {
        return (long) chunksWide() * chunksDeep();
    }

    int sectionsHigh() {
        return (y2 >> 4) - (y1 >> 4) + 1;
    }

    /** The parts of 16 x 16 x 16 the box touches; each is one unit of work. */
    long parts() {
        return chunks() * sectionsHigh();
    }

    /** One part cut to the box. Parts of one chunk follow each other, lowest first. */
    BlockBox part(long index) {
        int section = (y1 >> 4) + (int) (index % sectionsHigh());
        long chunk = index / sectionsHigh();
        int chunkX = (x1 >> 4) + (int) (chunk % chunksWide());
        int chunkZ = (z1 >> 4) + (int) (chunk / chunksWide());
        return new BlockBox(Math.max(x1, chunkX << 4), Math.max(y1, section << 4), Math.max(z1, chunkZ << 4),
                Math.min(x2, (chunkX << 4) + 15), Math.min(y2, (section << 4) + 15), Math.min(z2, (chunkZ << 4) + 15));
    }

    int chunkX() {
        return x1 >> 4;
    }

    int chunkZ() {
        return z1 >> 4;
    }

    /** Where a position is in a list of the whole box: x first, then z, then y. */
    int index(int x, int y, int z) {
        return x - x1 + sizeX() * (z - z1 + sizeZ() * (y - y1));
    }

    /** The box with {@code blocks} more on its four sides, not above or below. */
    BlockBox wider(int blocks) {
        return new BlockBox(x1 - blocks, y1, z1 - blocks, x2 + blocks, y2, z2 + blocks);
    }

    @Override
    public String toString() {
        return x1 + "," + y1 + "," + z1 + ".." + x2 + "," + y2 + "," + z2;
    }
}
