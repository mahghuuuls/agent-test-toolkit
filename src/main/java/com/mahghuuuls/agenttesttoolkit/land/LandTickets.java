package com.mahghuuuls.agenttesttoolkit.land;

import com.google.common.collect.ImmutableSet;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeChunkManager;

import java.util.ArrayList;
import java.util.List;

/**
 * The only class that asks Forge to keep chunks loaded: takes tickets, puts chunks on them and gives
 * them back.
 *
 * <p>Forge saves the tickets in the world and offers them again at its next load, also after a crash.
 * The answer here is to give every one of them back, so land is never held by a test that is over.
 */
final class LandTickets {

    private static Object mod;

    private final int chunksPerTicket;
    private final List<ForgeChunkManager.Ticket> tickets;
    private int kept;

    private LandTickets(List<ForgeChunkManager.Ticket> tickets, int chunksPerTicket) {
        this.tickets = tickets;
        this.chunksPerTicket = chunksPerTicket;
    }

    /** Once at mod start: Forge gives no ticket to a mod that does not answer for its saved ones. */
    static void install(Object modInstance) {
        mod = modInstance;
        ForgeChunkManager.setForcedChunkLoadingCallback(modInstance, new ForgeChunkManager.LoadingCallback() {
            @Override
            public void ticketsLoaded(List<ForgeChunkManager.Ticket> saved, World world) {
                for (ForgeChunkManager.Ticket ticket : saved) {
                    ForgeChunkManager.releaseTicket(ticket);
                }
            }
        });
    }

    /** What Forge allows this mod for so many chunks in this world now. */
    static LandLimit limit(World world, long chunks, String modId) {
        return new LandLimit(chunks, ForgeChunkManager.ticketCountAvailableFor(mod, world),
                ForgeChunkManager.getMaxChunkDepthFor(modId));
    }

    /** All tickets of an area at once, so an area is held as a whole or not at all; null when Forge refuses one. */
    static LandTickets take(World world, long count, int chunksPerTicket) {
        List<ForgeChunkManager.Ticket> taken = new ArrayList<ForgeChunkManager.Ticket>();
        for (long i = 0; i < count; i++) {
            ForgeChunkManager.Ticket ticket = ForgeChunkManager.requestTicket(mod, world, ForgeChunkManager.Type.NORMAL);
            if (ticket == null) {
                new LandTickets(taken, chunksPerTicket).giveBack();
                return null;
            }
            taken.add(ticket);
        }
        return new LandTickets(taken, chunksPerTicket);
    }

    static int chunksPerTicket(String modId) {
        return ForgeChunkManager.getMaxChunkDepthFor(modId);
    }

    /** Keeps one more chunk, on the first ticket with room: a full ticket drops its oldest chunk. */
    void keep(int chunkX, int chunkZ) {
        int index = chunksPerTicket <= 0 ? 0 : kept / chunksPerTicket;
        ForgeChunkManager.forceChunk(tickets.get(index), new ChunkPos(chunkX, chunkZ));
        kept++;
    }

    /** One chunk, or a ticket that has none left; false when no ticket is left. */
    boolean giveBackOne() {
        if (tickets.isEmpty()) {
            return false;
        }
        ForgeChunkManager.Ticket ticket = tickets.get(tickets.size() - 1);
        ImmutableSet<ChunkPos> chunks = ticket.getChunkList();
        if (chunks.isEmpty()) {
            ForgeChunkManager.releaseTicket(ticket);
            tickets.remove(ticket);
        } else {
            ForgeChunkManager.unforceChunk(ticket, chunks.iterator().next());
        }
        return !tickets.isEmpty();
    }

    void giveBack() {
        for (ForgeChunkManager.Ticket ticket : tickets) {
            ForgeChunkManager.releaseTicket(ticket);
        }
        tickets.clear();
    }
}
