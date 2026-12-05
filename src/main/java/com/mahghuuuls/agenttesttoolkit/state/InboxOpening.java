package com.mahghuuuls.agenttesttoolkit.state;

import java.util.UUID;

/**
 * The command inbox's open state: who opened it, when, and in which world.
 *
 * <p>Held in {@link ToolkitState}, which starts empty in every new process, so "closed after
 * every launch" holds by construction. It is never written to disk.
 *
 * <p>Since 1.4.0 an opening can be <b>suspended</b> while its operator is away on a reconnect
 * the toolkit itself started (ARC-023): {@link #getSuspendedUntilMillis} is then the wall-clock
 * deadline for the return, and zero while the inbox listens. Immutable; a change is a new value.
 *
 * <p>Since 1.12.0 an opening can also be the <b>server inbox</b>'s ({@link #server}): a
 * dedicated server opens it from its configuration at start, with no player behind it, so it
 * has no UUID and its operator is named {@code server}. It is never suspended or renamed.
 */
public final class InboxOpening {

    private final UUID operatorUuid;
    private final String operatorName;
    private final long openedWorldTick;
    private final long openedAtMillis;
    private final String worldKey;
    private final long suspendedUntilMillis;
    private final long returnedAtMillis;
    /** True for the server inbox's opening, which no player made. */
    private final boolean serverKind;

    /** The operator name of the server inbox's opening, in its records and status file. */
    public static final String SERVER_OPERATOR = "server";

    public InboxOpening(UUID operatorUuid, String operatorName, long openedWorldTick,
                        long openedAtMillis) {
        this(operatorUuid, operatorName, openedWorldTick, openedAtMillis, null, 0L, 0L, false);
    }

    public InboxOpening(UUID operatorUuid, String operatorName, long openedWorldTick,
                        long openedAtMillis, String worldKey) {
        this(operatorUuid, operatorName, openedWorldTick, openedAtMillis, worldKey, 0L, 0L, false);
    }

    private InboxOpening(UUID operatorUuid, String operatorName, long openedWorldTick,
                         long openedAtMillis, String worldKey, long suspendedUntilMillis,
                         long returnedAtMillis, boolean serverKind) {
        if (operatorUuid == null && !serverKind) {
            throw new IllegalArgumentException("the inbox is opened by a player");
        }
        this.operatorUuid = operatorUuid;
        this.operatorName = operatorName;
        this.openedWorldTick = openedWorldTick;
        this.openedAtMillis = openedAtMillis;
        this.worldKey = worldKey;
        this.suspendedUntilMillis = suspendedUntilMillis;
        this.returnedAtMillis = returnedAtMillis;
        this.serverKind = serverKind;
    }

    /**
     * The server inbox's opening: made by the server itself at start, so no player and no UUID;
     * its operator is {@link #SERVER_OPERATOR}.
     */
    public static InboxOpening server(long openedWorldTick, long openedAtMillis, String worldKey) {
        return new InboxOpening(null, SERVER_OPERATOR, openedWorldTick, openedAtMillis, worldKey, 0L, 0L, true);
    }

    /** True for the server inbox's opening, whose requests run as the server. */
    public boolean isServer() {
        return serverKind;
    }

    /** This opening, suspended until the given wall-clock time. */
    public InboxOpening suspendedUntil(long deadlineMillis) {
        return new InboxOpening(operatorUuid, operatorName, openedWorldTick, openedAtMillis, worldKey,
                deadlineMillis, 0L, serverKind);
    }

    /**
     * This opening under the name its operator has now: the same player can come back from a
     * reconnect with another casing of the name.
     */
    public InboxOpening renamed(String name) {
        return new InboxOpening(operatorUuid, name, openedWorldTick, openedAtMillis, worldKey,
                suspendedUntilMillis, returnedAtMillis, serverKind);
    }

    /** This opening, listening again. */
    public InboxOpening resumed() {
        return new InboxOpening(operatorUuid, operatorName, openedWorldTick, openedAtMillis, worldKey, 0L, 0L, serverKind);
    }

    /** This suspended opening, its operator logged in again at that time, the token not seen yet. */
    public InboxOpening returnedAt(long millis) {
        return new InboxOpening(operatorUuid, operatorName, openedWorldTick, openedAtMillis, worldKey,
                suspendedUntilMillis, millis, serverKind);
    }

    /** The opener's UUID; null for the server inbox's opening. */
    public UUID getOperatorUuid() {
        return operatorUuid;
    }

    public String getOperatorName() {
        return operatorName;
    }

    public long getOpenedWorldTick() {
        return openedWorldTick;
    }

    public long getOpenedAtMillis() {
        return openedAtMillis;
    }

    /** The world it was opened in, as {@code WorldIdentity.key()} text, or null when unknown. */
    public String getWorldKey() {
        return worldKey;
    }

    public boolean isSuspended() {
        return suspendedUntilMillis > 0L;
    }

    public long getSuspendedUntilMillis() {
        return suspendedUntilMillis;
    }

    /** When the suspended operator logged in again; zero when not yet. */
    public long getReturnedAtMillis() {
        return returnedAtMillis;
    }
}
