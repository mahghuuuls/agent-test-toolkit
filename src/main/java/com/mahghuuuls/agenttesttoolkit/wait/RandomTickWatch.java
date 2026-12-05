package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleExecution;
import com.mahghuuuls.agenttesttoolkit.bundle.WorldTickWatch;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.logging.filter.ArenaBounds;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Checks, once every {@link #CHECK_TICKS} ticks of a run's world-time wait, whether the watched
 * area gets random ticks ({@link RandomTickRule}), and at the wait's end writes one
 * {@code WORLD_TICKS} record when some check found a chunk without them.
 *
 * <p>The watched area is the arena's chunks when the run's dimension has an arena, else the chunk
 * the run's operator stands in; with neither, nothing is checked. Only public reads are used: the
 * Forge tickets, the server's map of who is sent which chunk, and the players' positions. Nothing
 * is loaded, and nothing in the world changes.
 */
public final class RandomTickWatch implements WorldTickWatch {

    /** Once a second: often enough to see a spectator who stays, rare enough to cost nothing. */
    public static final int CHECK_TICKS = 20;
    /** The most chunks one check reads; an arena is far smaller, this only bounds a mistake. */
    static final int MAX_CHUNKS = ChunkRegion.MAX_CHUNKS;

    private final MinecraftServer server;
    private final ArenaBounds arenas;
    /** The run's sender when it cannot leave (the console, a command block); null for a player. */
    private final ICommandSender fixedSender;
    /** The run's sender when it is a player, re-resolved each check so a player who left is never read. */
    private final UUID senderId;
    private final BundleExecution run;
    private final int index;
    private final String kind;

    private final RandomTickTally tally = new RandomTickTally();
    private RecordContext.Snapshot lastContext = RecordContext.Snapshot.NONE;

    private RandomTickWatch(MinecraftServer server, ArenaBounds arenas, ICommandSender fixedSender, UUID senderId,
                            BundleExecution run, int index, String kind) {
        this.server = server;
        this.arenas = arenas;
        this.fixedSender = fixedSender;
        this.senderId = senderId;
        this.run = run;
        this.index = index;
        this.kind = kind;
    }

    /**
     * The watches of a run started by this sender.
     *
     * @param senderId the sender's UUID when the sender is a player, else null
     * @param sender   the sender itself, read only when it is not a player
     * @param arenas   the arena of each dimension, read at each check
     */
    public static WorldTickWatch.Factory factory(final MinecraftServer server, final UUID senderId,
                                                 ICommandSender sender, final ArenaBounds arenas) {
        final ICommandSender fixed = senderId == null ? sender : null;
        return new WorldTickWatch.Factory() {
            @Override
            public WorldTickWatch start(BundleExecution run, int index, String kind) {
                return new RandomTickWatch(server, arenas, fixed, senderId, run, index, kind);
            }
        };
    }

    @Override
    public void tick(int elapsedTicks) {
        if (elapsedTicks <= 0 || elapsedTicks % CHECK_TICKS != 0) {
            return;
        }
        check();
    }

    private void check() {
        World senderWorld = senderWorld();
        if (senderWorld == null) {
            return;
        }
        int dimension = senderWorld.provider.getDimension();
        WorldServer world = DimensionManager.getWorld(dimension);
        if (world == null) {
            return;
        }
        String area;
        int minX;
        int minZ;
        int maxX;
        int maxZ;
        ArenaBounds.Box arena = arenas == null ? null : arenas.boundsFor(dimension);
        if (arena != null) {
            area = RandomTickTally.AREA_ARENA;
            minX = arena.getMinX() >> 4;
            minZ = arena.getMinZ() >> 4;
            maxX = arena.getMaxX() >> 4;
            maxZ = arena.getMaxZ() >> 4;
        } else {
            EntityPlayerMP operator = operator();
            if (operator == null || operator.dimension != dimension) {
                return;
            }
            area = RandomTickTally.AREA_OPERATOR;
            minX = maxX = ((int) Math.floor(operator.posX)) >> 4;
            minZ = maxZ = ((int) Math.floor(operator.posZ)) >> 4;
        }

        com.google.common.collect.ImmutableSetMultimap<ChunkPos, ForgeChunkManager.Ticket> forced =
                ForgeChunkManager.getPersistentChunksFor(world);
        int chunks = 0;
        int off = 0;
        String reason = null;
        for (int x = minX; x <= maxX && chunks < MAX_CHUNKS; x++) {
            for (int z = minZ; z <= maxZ && chunks < MAX_CHUNKS; z++) {
                chunks++;
                RandomTickRule.Verdict verdict = RandomTickRule.judge(x, z,
                        forced.containsKey(new ChunkPos(x, z)), watchers(world, x, z));
                if (verdict != RandomTickRule.Verdict.TICKED) {
                    off++;
                    reason = RandomTickTally.worse(reason, verdict.reason());
                }
            }
        }
        lastContext = RecordContext.snapshot(world);
        tally.check(area, dimension, chunks, off, reason);
    }

    /**
     * Every player the server counts as watching the chunk. Read through the entry's own match,
     * which walks the same list the game's tick rule walks; the entry's list getter hides the
     * players until the chunk has been sent, which the rule does not wait for.
     */
    private static List<RandomTickRule.Watcher> watchers(WorldServer world, int chunkX, int chunkZ) {
        final List<RandomTickRule.Watcher> found = new ArrayList<RandomTickRule.Watcher>();
        PlayerChunkMapEntry entry = world.getPlayerChunkMap().getEntry(chunkX, chunkZ);
        if (entry == null) {
            return found;
        }
        entry.hasPlayerMatching(new com.google.common.base.Predicate<EntityPlayerMP>() {
            @Override
            public boolean apply(EntityPlayerMP player) {
                if (player != null) {
                    found.add(new RandomTickRule.Watcher(player.posX, player.posZ, player.isSpectator()));
                }
                // Never a match, so every player is visited.
                return false;
            }
        });
        return found;
    }

    private World senderWorld() {
        if (senderId != null) {
            EntityPlayerMP player = online(senderId);
            return player == null ? null : player.world;
        }
        return fixedSender == null ? null : fixedSender.getEntityWorld();
    }

    private EntityPlayerMP operator() {
        UUID operator = run.getOperator();
        return operator == null ? null : online(operator);
    }

    private EntityPlayerMP online(UUID id) {
        return server == null || server.getPlayerList() == null ? null : server.getPlayerList().getPlayerByUUID(id);
    }

    @Override
    public void end() {
        if (!tally.anyOff()) {
            return;
        }
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.WORLD_TICKS), lastContext);
        SessionStamp.apply(record);
        record.add("bundle", run.getBundleName());
        record.add("hash", run.getHash());
        for (java.util.Map.Entry<String, Object> field : tally.fields(index, kind).entrySet()) {
            Object value = field.getValue();
            if (value instanceof Number) {
                record.add(field.getKey(), ((Number) value).longValue());
            } else {
                record.add(field.getKey(), value == null ? null : value.toString());
            }
        }
        ToolkitLog.write(record);
    }
}
