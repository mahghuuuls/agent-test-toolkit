package com.mahghuuuls.agenttesttoolkit.inbox;

/**
 * The server inbox's two decisions, free of the game so they are tested without a server: whether
 * a server start opens it, and which accepted lines it refuses because they need a player.
 */
public final class ServerInboxRules {

    /** Why an integrated server with the key on opens nothing. */
    public static final String REASON_INTEGRATED_SERVER = "integratedServer";
    /** The detail of a {@code badArguments} refusal for a line that needs a player. */
    public static final String DETAIL_NEEDS_PLAYER = "needsPlayer";

    /** What a server start does with the server inbox. */
    public enum Start {
        /** A dedicated server with the key on: it opens. */
        OPEN,
        /** An integrated server with the key on: nothing opens, one refusal is written. */
        REFUSED_INTEGRATED,
        /** The key is off: nothing opens and nothing is written. */
        OFF
    }

    private ServerInboxRules() {
    }

    /**
     * Only a dedicated server with the key on opens it. A single-player world never runs
     * requests without its player, so an integrated server refuses even with the key on.
     */
    public static Start decide(boolean dedicatedServer, boolean keyOn) {
        if (!keyOn) {
            return Start.OFF;
        }
        return dedicatedServer ? Start.OPEN : Start.REFUSED_INTEGRATED;
    }

    /**
     * Whether an accepted request needs a player, so the server inbox refuses it: a
     * {@code screenshot}, which the inbox sends to its operator and never to a named player, and
     * a {@code client} step for the sender's own client. {@code client for <player>} names its
     * player, so it runs. False for a refused request, which keeps its own refusal.
     */
    public static boolean needsPlayer(InboxRequest request) {
        if (request == null || !request.isAccepted()) {
            return false;
        }
        if ("screenshot".equals(request.getVerb())) {
            return true;
        }
        return "client".equals(request.getVerb()) && request.getNamedPlayer() == null;
    }
}
