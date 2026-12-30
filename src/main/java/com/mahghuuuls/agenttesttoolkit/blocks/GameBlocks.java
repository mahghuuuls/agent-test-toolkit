package com.mahghuuuls.agenttesttoolkit.blocks;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/** The blocks of a loaded server world, read from the chunks it already holds. */
public final class GameBlocks implements BlockSource {

    private final WorldServer world;
    /** The chunk last read: a part asks for it 4,096 times. */
    private Chunk last;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    public GameBlocks(WorldServer world) {
        this.world = world;
    }

    /** The map lookup alone: the provider's own getter also takes a chunk off the unload list. */
    @Override
    public boolean isLoaded(int chunkX, int chunkZ) {
        last = world.getChunkProvider().loadedChunks.get(ChunkPos.asLong(chunkX, chunkZ));
        return last != null;
    }

    private Chunk chunk(int chunkX, int chunkZ) {
        if (last == null || last.x != chunkX || last.z != chunkZ) {
            isLoaded(chunkX, chunkZ);
        }
        return last;
    }

    @Override
    public boolean isAllAir(int chunkX, int chunkZ, int section) {
        ExtendedBlockStorage storage = chunk(chunkX, chunkZ).getBlockStorageArray()[section];
        // A section emptied by a fill is kept, but counts no blocks.
        return storage == Chunk.NULL_BLOCK_STORAGE || storage.isEmpty();
    }

    @Override
    public Object stateAt(int x, int y, int z) {
        return chunk(x >> 4, z >> 4).getBlockState(x, y, z);
    }

    @Override
    public int blockLight(int x, int y, int z) {
        return light(EnumSkyBlock.BLOCK, x, y, z);
    }

    @Override
    public int skyLight(int x, int y, int z) {
        // As the world answers it: a chunk alone says 15 above its blocks also where there is no sky.
        return world.provider.hasSkyLight() ? light(EnumSkyBlock.SKY, x, y, z) : 0;
    }

    private int light(EnumSkyBlock kind, int x, int y, int z) {
        return chunk(x >> 4, z >> 4).getLightFor(kind, at.setPos(x, y, z));
    }

    @Override
    public boolean isLightFinished(int chunkX, int chunkZ) {
        return chunk(chunkX, chunkZ).isLightPopulated();
    }

    @Override
    public Object air() {
        return Blocks.AIR.getDefaultState();
    }

    @Override
    public String nameOf(Object state) {
        return ((IBlockState) state).toString();
    }

    @Override
    public void update(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        // Told as if the block above changed, with the block that is there, as the game tells it.
        BlockPos above = pos.up();
        world.neighborChanged(pos, world.getBlockState(above).getBlock(), above);
    }

    @Override
    public int dimension() {
        return world.provider.getDimension();
    }

    @Override
    public long worldTick() {
        return world.getTotalWorldTime();
    }

    @Override
    public RecordContext.Snapshot context() {
        return RecordContext.snapshot(world);
    }
}
