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
 * <p>Never on an integrated server ({@link ServerInboxRules#decide}): there the key does nothing
 * and one refusal is written at each start.
 */
public final class ServerInbox {

    /** The configuration key that turns it on, read at server start. */
    public static final String CONFIG_KEY = "inbox.serverInbox";
    /** Its folder's name under the toolkit's configuration folder, beside the command inbox's. */
    public static final String FOLDER = "server-inbox";

    private ServerInbox() {
    }

    /** The folder it reads; null before configuration loads. */
    public static File directory() {
        File config = ToolkitConfigLoader.getConfigDirectory();
        return config == null ? null : new File(config, FOLDER);
    }

    /** True while it is open: from a dedicated server's start until its stop. */
    public static boolean isOpen() {
        return ToolkitState.getServerInboxOpening() != null;
    }

    /** At server start, in its own folder. */
    public static ServerInboxRules.Start atServerStart(boolean dedicatedServer, boolean keyOn, String worldFolder,
                                                       RecordContext.Snapshot context) {
        return atServerStart(dedicatedServer, keyOn, directory(), worldFolder, context);
    }

    /**
     * At server start: opens it on a dedicated server with the key on, as the command inbox opens
     * (requests already waiting are refused {@code placedBeforeOpen}, then {@code status.json}
     * is written); writes one refusal on an integrated server with the key on.
     */
    static ServerInboxRules.Start atServerStart(boolean dedicatedServer, boolean keyOn, File directory,
                                                String worldFolder, RecordContext.Snapshot context) {
        ServerInboxRules.Start decision = ServerInboxRules.decide(dedicatedServer, keyOn);
        if (decision == ServerInboxRules.Start.REFUSED_INTEGRATED) {
            write(context, "refused", ServerInboxRules.REASON_INTEGRATED_SERVER);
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
        write(context, "opened", null);
        InboxFiles files = new InboxFiles(directory);
        files.ensureDirectory();
        InboxPoller.refuseLeftovers(Inbox.SERVER, files, context);
        InboxStatus.write(directory, opening, worldFolder);
        return decision;
    }

    /** Closes it at the server's stop. @return true when it was open */
    public static boolean close(String reason, RecordContext.Snapshot context) {
        return close(reason, directory(), context);
    }

    static boolean close(String reason, File directory, RecordContext.Snapshot context) {
        if (!isOpen()) {
            return false;
        }
        ToolkitState.setServerInboxOpening(null);
        InboxStatus.delete(directory);
        write(context, "closed", reason);
        return true;
    }

    /** An {@code INBOX} record about the server inbox itself, with {@code operator=server}. */
    private static void write(RecordContext.Snapshot context, String action, String reason) {
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.INBOX), context);
        SessionStamp.apply(record);
        record.add("action", action);
        record.add("operator", InboxOpening.SERVER_OPERATOR);
        record.add("reason", reason);
        record.add("inbox", Inbox.SERVER.kind());
        ToolkitLog.write(record);
    }
}
