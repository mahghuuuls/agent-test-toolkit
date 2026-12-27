package com.mahghuuuls.agenttesttoolkit.land;

/** Whether Forge's limits let a mod hold so many chunks, and with how many tickets. Pure. */
public final class LandLimit {

    /** Where a pack sets the limits. The toolkit reads them and never changes them. */
    static final String SETTING = "config/forgeChunkLoading.cfg maximumTicketCount and maximumChunksPerTicket";

    private final long chunks;
    private final int freeTickets;
    private final int chunksPerTicket;

    /**
     * @param chunks          the chunks to hold
     * @param freeTickets     the tickets this mod may still take in this world
     * @param chunksPerTicket the most chunks of one ticket; Forge reads 0 or less as no limit
     */
    public LandLimit(long chunks, int freeTickets, int chunksPerTicket) {
        this.chunks = chunks;
        this.freeTickets = Math.max(0, freeTickets);
        this.chunksPerTicket = chunksPerTicket;
    }

    /** The tickets the chunks need. */
    public long tickets() {
        return chunksPerTicket <= 0 ? 1 : (chunks + chunksPerTicket - 1) / chunksPerTicket;
    }

    /** The most chunks that can still be held. */
    long free() {
        if (chunksPerTicket <= 0) {
            return freeTickets > 0 ? Integer.MAX_VALUE : 0;
        }
        return (long) freeTickets * chunksPerTicket;
    }

    public boolean allows() {
        return chunks <= free();
    }

    /** What a refusal says: asked, free, and the setting that says so. */
    public String describe() {
        return "asked=" + chunks + " chunks with the border, free=" + free() + " (" + SETTING + ")";
    }
}
