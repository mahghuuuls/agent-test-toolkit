package com.mahghuuuls.agenttesttoolkit.land;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.work.ServerWork;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** The land of a loaded server world. */
public final class GameGround implements Ground {

    /** By its id and never the world itself, since a watch outlives a dimension that unloads. */
    private final int dimension;
    /** Null for a watch, which keeps nothing. */
    private final LandTickets tickets;

    private GameGround(WorldServer world, LandTickets tickets) {
        this.dimension = world.provider.getDimension();
        this.tickets = tickets;
    }

    /** Connects the held and watched land to the game, once at mod start. */
    public static void install(Object mod) {
        LandTickets.install(mod);
        Lands.install(new Lands.Listening() {
            private final UnloadListener listener = new UnloadListener();
            private boolean on;

            @Override
            public void listen(boolean wanted) {
                if (wanted == on) {
                    return;
                }
                on = wanted;
                if (wanted) {
                    MinecraftForge.EVENT_BUS.register(listener);
                } else {
                    MinecraftForge.EVENT_BUS.unregister(listener);
                }
            }
        }, () -> {
            net.minecraft.server.MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            return server == null ? 0L : server.getTickCounter();
        }, ServerWork::start);
    }

    public static Ground toWatch(WorldServer world) {
        return new GameGround(world, null);
    }

    /** What Forge allows for this area now. */
    public static LandLimit limit(WorldServer world, LandArea area, String modId) {
        return LandTickets.limit(world, area.chunksWithBorder(), modId);
    }

    /** The world with its tickets taken; null when Forge gave fewer than its limits said. */
    public static Ground toHold(WorldServer world, LandLimit limit, String modId) {
        LandTickets taken = LandTickets.take(world, limit.tickets(), LandTickets.chunksPerTicket(modId));
        return taken == null ? null : new GameGround(world, taken);
    }

    @Override
    public boolean loadAndKeep(int chunkX, int chunkZ) {
        WorldServer world = DimensionManager.getWorld(dimension);
        if (world == null) {
            throw new IllegalStateException("dimension " + dimension + " was unloaded");
        }
        ChunkProviderServer provider = world.getChunkProvider();
        // Loading answers null for a chunk that is in no file, which is what tells new land from old.
        boolean isNew = provider.loadChunk(chunkX, chunkZ) == null;
        if (isNew) {
            provider.provideChunk(chunkX, chunkZ);
        }
        tickets.keep(chunkX, chunkZ);
        return isNew;
    }

    /** The map lookup alone: the provider's own getter also takes a chunk off the unload list. */
    private Chunk loaded(int chunkX, int chunkZ) {
        WorldServer world = DimensionManager.getWorld(dimension);
        return world == null ? null : world.getChunkProvider().loadedChunks.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    @Override
    public boolean isLoaded(int chunkX, int chunkZ) {
        return loaded(chunkX, chunkZ) != null;
    }

    @Override
    public boolean isDecorated(int chunkX, int chunkZ) {
        Chunk chunk = loaded(chunkX, chunkZ);
        return chunk != null && chunk.isTerrainPopulated();
    }

    @Override
    public void letGo() {
        if (tickets != null) {
            tickets.giveBack();
        }
    }

    @Override
    public boolean letGoOne() {
        return tickets != null && tickets.giveBackOne();
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public RecordContext.Snapshot context() {
        // Every dimension shares the overworld's time, which is there also after this one unloaded.
        return RecordContext.snapshot(DimensionManager.getWorld(0));
    }

    /** On the event bus only while land is held or watched. */
    public static final class UnloadListener {
        @SubscribeEvent
        public void onChunkUnload(ChunkEvent.Unload event) {
            if (!event.getWorld().isRemote) {
                Lands.chunkUnloaded(event.getWorld().provider.getDimension(), event.getChunk().x, event.getChunk().z);
            }
        }
    }
}
