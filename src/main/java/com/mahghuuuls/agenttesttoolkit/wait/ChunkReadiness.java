package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.common.DimensionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Waits until every chunk in a region of one dimension is loaded.
 *
 * <p>Observes and never loads. The check is {@code chunkExists}, one map lookup per chunk,
 * which answers "loaded now" and nothing more; asking the provider for the chunk instead
 * would generate it, which is a world mutation a diagnostic command must not perform. A
 * region nobody is near never becomes ready, and the timeout is what catches that.
 *
 * <p>The dimension is fixed when the wait starts. If the sender leaves it, the wait is
 * cancelled rather than silently following them: the region was named in the coordinates of
 * one world and means nothing in another.
 */
public final class ChunkReadiness implements WaitCondition {

    public static final String KIND = "chunks";
    static final String CAUSE_TOO_FAR = "beyondViewDistance";

    private final MinecraftServer server;
    private final ChunkRegion region;
    private final int dimension;
    /** The waiting player, or null for a sender that cannot change dimension. */
    private final UUID player;

    /** Also wait until the chunks are decorated, and the ones that decorate into them. */
    private final boolean populated;

    private String firstUnloaded;
    private long loadedCount;
    private ChunkPopulation.Result population;

    /** Whether something keeps a chunk of the dimension loaded without a player. */
    public interface Held {
        boolean isHeld(int chunkX, int chunkZ);
    }

    private final Held held;
    /** The last look found land missing, so the wait may end by its time. */
    private boolean pending;

    /**
     * @param player    the sender's UUID when the sender is a player, so a dimension change can
     *                  be noticed; null for the console or a command block
     * @param populated also wait until the chunks are decorated for good ({@link ChunkPopulation})
     */
    public ChunkReadiness(MinecraftServer server, ChunkRegion region, int dimension, UUID player, boolean populated,
                          Held held) {
        if (server == null || region == null) {
            throw new IllegalArgumentException("server and region must not be null");
        }
        this.server = server;
        this.region = region;
        this.dimension = dimension;
        this.player = player;
        this.populated = populated;
        this.held = held;
    }

    @Override
    public Poll poll(int elapsedTicks) {
        pending = false;
        Poll poll = look();
        pending = poll.getStatus() == Status.PENDING;
        return poll;
    }

    private Poll look() {
        if (player != null) {
            EntityPlayerMP current = server.getPlayerList().getPlayerByUUID(player);
            if (current == null) {
                return Poll.cancelled("senderLost");
            }
            if (current.dimension != dimension) {
                return Poll.cancelled("dimensionChanged");
            }
        }

        // Asked of the dimension manager, not the server: the server's own lookup loads a
        // dimension that is not loaded, which is the one thing this condition must never do.
        WorldServer world = DimensionManager.getWorld(dimension);
        if (world == null) {
            return Poll.cancelled("dimensionUnloaded");
        }
        ChunkProviderServer provider = world.getChunkProvider();

        firstUnloaded = null;
        loadedCount = 0;
        for (int cx = region.getMinChunkX(); cx <= region.getMaxChunkX(); cx++) {
            for (int cz = region.getMinChunkZ(); cz <= region.getMaxChunkZ(); cz++) {
                if (provider.chunkExists(cx, cz)) {
                    loadedCount++;
                } else if (firstUnloaded == null) {
                    // Remembered rather than returned at once, so the count of loaded
                    // chunks in the record is complete and a reader can see progress.
                    firstUnloaded = cx + "," + cz;
                }
            }
        }
        if (!populated) {
            return firstUnloaded == null ? Poll.satisfied() : Poll.pending();
        }
        population = ChunkPopulation.check(region.getMinChunkX(), region.getMinChunkZ(),
                region.getMaxChunkX(), region.getMaxChunkZ(), flags(provider));
        return firstUnloaded == null && population.isReady() ? Poll.satisfied() : Poll.pending();
    }

    private static ChunkPopulation.Flags flags(final ChunkProviderServer chunks) {
        return new ChunkPopulation.Flags() {
            @Override
            public boolean isLoaded(int chunkX, int chunkZ) {
                return LoadedChunks.get(chunks, chunkX, chunkZ) != null;
            }

            @Override
            public boolean isDecorated(int chunkX, int chunkZ) {
                net.minecraft.world.chunk.Chunk chunk = LoadedChunks.get(chunks, chunkX, chunkZ);
                return chunk != null && chunk.isTerrainPopulated();
            }
        };
    }

    /**
     * How far land can become ready, when that is why the wait got no further: a missing chunk is
     * farther from every player, and nothing holds it. Null when waiting longer could have helped.
     */
    private Integer reachWhenTooFar() {
        WorldServer world = DimensionManager.getWorld(dimension);
        if (!pending || world == null || server.getPlayerList() == null) {
            return null;
        }
        List<int[]> players = new ArrayList<int[]>();
        for (EntityPlayer one : world.playerEntities) {
            // From where the game sends the land: it follows a player only after some steps, and rounds this way.
            boolean sent = one instanceof EntityPlayerMP;
            players.add(new int[] {(int) (sent ? ((EntityPlayerMP) one).managedPosX : one.posX) >> 4,
                    (int) (sent ? ((EntityPlayerMP) one).managedPosZ : one.posZ) >> 4});
        }
        int reach = LandReach.of(server.getPlayerList().getViewDistance(), populated);
        ChunkPopulation.Flags flags = flags(world.getChunkProvider());
        for (int cx = region.getMinChunkX(); cx <= region.getMaxChunkX(); cx++) {
            for (int cz = region.getMinChunkZ(); cz <= region.getMaxChunkZ(); cz++) {
                if (LandReach.isBeyond(cx, cz, players, reach) && !held.isHeld(cx, cz)
                        && !(populated ? ChunkPopulation.check(cx, cz, cx, cz, flags).isReady() : flags.isLoaded(cx, cz))) {
                    return reach;
                }
            }
        }
        return null;
    }

    /** Beside a timeout's key: land that is too far away does not come with more time. */
    @Override
    public String subject() {
        Integer reach = reachWhenTooFar();
        return reach == null ? null : "cause=" + CAUSE_TOO_FAR + " reach=" + reach;
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** Chunks are loaded and decorated as the world ticks around the player, so the world's ticks matter. */
    @Override
    public boolean dependsOnWorldTime() {
        return true;
    }

    @Override
    public void describe(LogRecord record) {
        record.add("dimension", dimension);
        record.add("chunks", region.bounds());
        record.add("chunkCount", region.chunkCount());
        record.add("loadedChunks", loadedCount);
        if (firstUnloaded != null) {
            record.add("firstUnloadedChunk", firstUnloaded);
        }
        if (populated) {
            record.add("populated", true);
            if (population != null) {
                record.add("populatedChunks", population.getDecoratedCount());
                record.add("populatedChecked", population.getCheckedCount());
                if (population.getFirstNotDecorated() != null) {
                    record.add("firstUnpopulatedChunk", population.getFirstNotDecorated());
                }
            }
        }
    }

    /**
     * The server's view distance, in chunks: chunks beyond it from every player are never loaded
     * by them, so a timeout on a far region is often explained here. In single player it follows
     * the client's render distance.
     */
    @Override
    public void describeTimeout(LogRecord record) {
        if (server.getPlayerList() != null) {
            record.add("viewDistance", server.getPlayerList().getViewDistance());
        }
        Integer reach = reachWhenTooFar();
        if (reach != null) {
            record.add("cause", CAUSE_TOO_FAR).add("reach", reach.intValue());
        }
    }

    /** Chunks found loaded on the most recent poll. */
    public long getLoadedCount() {
        return loadedCount;
    }

    /** The first chunk found missing on the most recent poll, or null when all were loaded. */
    public String getFirstUnloaded() {
        return firstUnloaded;
    }

    /** Whether this wait also asks for decorated chunks. */
    public boolean isPopulated() {
        return populated;
    }

    /** The decoration check of the most recent poll; null without {@code populated} or before a poll. */
    public ChunkPopulation.Result getPopulation() {
        return population;
    }

    public ChunkRegion getRegion() {
        return region;
    }

    public int getDimension() {
        return dimension;
    }
}
