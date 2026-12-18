package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.config.ToolkitConfigLoader;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.InboxOpening;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;

import java.io.File;
import java.util.function.BooleanSupplier;

/**
 * The server inbox's opening and closing: a second inbox a dedicated server opens at start,
 * from its configuration, so a request can run with no player online.
 *
 * <p>It has the command inbox's file rules ({@link InboxFiles}, {@link InboxRequest}), in its
 * own folder, {@code config/devtool/server-inbox/}, with its own {@code status.json}. Each
 * request runs as the server, as one typed at the console, except the lines that need a player
 * ({@link ServerInboxRules#needsPlayer}). It stays open while the server runs and closes at the
 * stop. It is a local folder only, like the command inbox: requests never arrive over a network
 * port, so only someone who can write into the server's folder can send one.
 *
 * <p>From 1.14.0 a single-player world opens it too, with its own key
 * ({@link #CONFIG_KEY_SINGLE_PLAYER}), so a test can run while a mod cancels the host's commands
 * or the host is dead. It closes when that world is opened to LAN ({@link #closeIfOpenedToLan}).
 * With only the dedicated server's key on, single player writes one refusal at each start.
 */
public final class ServerInbox {

    /** The configuration key that turns it on, read at server start. */
    public static final String CONFIG_KEY = "inbox.serverInbox";
    /** The key that turns it on in single player, read when the world starts. */
    public static final String CONFIG_KEY_SINGLE_PLAYER = "inbox.serverInboxSinglePlayer";

    /** For an opening in single player, whether its world is open to LAN; null on a dedicated server. */
    private static BooleanSupplier openToLan;

    private ServerInbox() {
    }

    /** The folder it reads; null before configuration loads. */
    public static File directory() {
        return InboxFiles.serverInboxDirectory(ToolkitConfigLoader.getConfigDirectory());
    }

    /** True while it is open: from its server's start until its stop, or until its world is opened to LAN. */
    public static boolean isOpen() {
        return ToolkitState.getServerInboxOpening() != null;
    }

    /**
     * At server start, in its own folder.
     *
     * @param lanState whether a single-player world is open to LAN; asked only for such a world
     */
    public static ServerInboxRules.Start atServerStart(boolean dedicatedServer, boolean keyOn,
                                                       boolean singlePlayerKeyOn, BooleanSupplier lanState,
                                                       String worldFolder, RecordContext.Snapshot context) {
        return atServerStart(dedicatedServer, keyOn, singlePlayerKeyOn, lanState, directory(), worldFolder, context);
    }

    /**
     * At server start: opens it where its key is on, as the command inbox opens (requests already
     * waiting are refused {@code placedBeforeOpen}, then {@code status.json} is written); writes
     * one refusal in single player with only the dedicated server's key on.
     */
    static ServerInboxRules.Start atServerStart(boolean dedicatedServer, boolean keyOn, boolean singlePlayerKeyOn,
                                                BooleanSupplier lanState, File directory, String worldFolder,
                                                RecordContext.Snapshot context) {
        ServerInboxRules.Start decision = ServerInboxRules.decide(dedicatedServer, keyOn, singlePlayerKeyOn);
        if (decision == ServerInboxRules.Start.REFUSED_INTEGRATED) {
            write(context, "refused", ServerInboxRules.REASON_INTEGRATED_SERVER, false);
        }
        if (decision != ServerInboxRules.Start.OPEN || isOpen()) {
            if (!isOpen()) {
                // A status file left by a crash or a killed process would say "open" for an
                // inbox that is closed. Only the toolkit's own file is touched.
                InboxStatus.delete(directory);
            }
            return decision;
        }
        InboxOpening opening = InboxOpening.server(context.getWorldTick(), System.currentTimeMillis(),
                ToolkitState.getCurrentWorldKey());
        ToolkitState.setServerInboxOpening(opening);
        openToLan = dedicatedServer ? null : lanState;
        write(context, "opened", null, !dedicatedServer);
        InboxFiles files = new InboxFiles(directory);
        files.ensureDirectory();
        InboxPoller.refuseLeftovers(Inbox.SERVER, files, context);
        InboxStatus.write(directory, opening, worldFolder);
        return decision;
    }

    /**
     * Closes the opening of a single-player world once that world is open to LAN: from then on
     * other players can be in it, and its requests would run as their server. Asked before each
     * pass over the folder, so nothing is read after the world was opened.
     */
    static void closeIfOpenedToLan(RecordContext.Snapshot context) {
        if (isOpen() && openToLan != null && openToLan.getAsBoolean()) {
            close(ServerInboxRules.REASON_OPENED_TO_LAN, context);
        }
    }

    /** Closes it, at the server's stop or for the reason given. @return true when it was open */
    public static boolean close(String reason, RecordContext.Snapshot context) {
        return close(reason, directory(), context);
    }

    static boolean close(String reason, File directory, RecordContext.Snapshot context) {
        if (!isOpen()) {
            return false;
        }
        ToolkitState.setServerInboxOpening(null);
        openToLan = null;
        InboxStatus.delete(directory);
        write(context, "closed", reason, false);
        return true;
    }

    /** An {@code INBOX} record about the server inbox itself, with {@code operator=server}. */
    private static void write(RecordContext.Snapshot context, String action, String reason, boolean singlePlayer) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.INBOX), context);
        SessionStamp.apply(record);
        record.add("action", action);
        record.add("operator", InboxOpening.SERVER_OPERATOR);
        record.add("reason", reason);
        record.add("inbox", Inbox.SERVER.kind());
        // Only where it is new, so a dedicated server's records read as before.
        record.add("world", singlePlayer ? "singlePlayer" : null);
        ToolkitLog.write(record);
    }
}
