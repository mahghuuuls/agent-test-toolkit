package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.LogLineTap;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.net.LogWatchReport;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Waits until a log line that contains a text is written, from the moment the wait starts: on the
 * server, through {@link LogLineTap}, or on the operator's client, which watches its own log and
 * reports the first match in a {@link LogWatchReport}.
 *
 * <p>The match is plain, case-sensitive text inside the line, never a pattern. The toolkit's own
 * lines never count, so a wait cannot be answered by a record the toolkit wrote about it.
 *
 * <p>A client watch is known here by its token until the wait ends; the client's player leaving
 * cancels it, and a report for a token no wait holds any more is dropped.
 */
public final class LogLineWait implements WaitCondition {

    public static final String KIND = "log";
    public static final String SOURCE_SERVER = "server";
    public static final String SOURCE_CLIENT = "client";
    /** The matched line is cut to this many characters in the wait's record. */
    public static final int RECORD_LINE = 200;

    /** A client's watch: the player whose client watches, and its answer once it comes. */
    private static final class ClientWatch {
        final UUID player;
        volatile String line;
        volatile long clientTick = -1L;
        volatile long serverTick = -1L;
        volatile boolean playerLeft;

        ClientWatch(UUID player) {
            this.player = player;
        }
    }

    /** The client watches by token; read and written on the server thread, concurrent for safety. */
    private static final Map<String, ClientWatch> CLIENT_WATCHES = new ConcurrentHashMap<String, ClientWatch>();

    private final String source;
    private final String text;
    private final LongSupplier serverTick;
    /** The server's watch; null for a client's. */
    private LogLineTap.Watch watch;
    /** The client's token and watch; null for the server's. */
    private final String token;
    private final ClientWatch clientWatch;
    private final String playerName;
    private String matchedLine;
    private long matchedTick = -1L;
    private long matchedClientTick = -1L;

    private LogLineWait(String source, String text, LongSupplier serverTick, LogLineTap.Watch watch, String token,
                        ClientWatch clientWatch, String playerName) {
        this.source = source;
        this.text = text;
        this.serverTick = serverTick;
        this.watch = watch;
        this.token = token;
        this.clientWatch = clientWatch;
        this.playerName = playerName;
    }

    /**
     * A wait on the server's own log, watching from now on; null when the log cannot be watched
     * here (the logging system is not log4j2's core).
     */
    public static LogLineWait onServer(String text, LongSupplier serverTick) {
        LogLineTap.Watch watch = LogLineTap.watch(text);
        return watch == null ? null
                : new LogLineWait(SOURCE_SERVER, text, serverTick, watch, null, null, null);
    }

    /**
     * A wait on a client's log, known by the token of the watch the caller sends that client right
     * after. Its answer comes through {@link #reported}.
     */
    public static LogLineWait onClient(UUID player, String playerName, String token, String text,
                                       LongSupplier serverTick) {
        ClientWatch watch = new ClientWatch(player);
        CLIENT_WATCHES.put(token, watch);
        return new LogLineWait(SOURCE_CLIENT, text, serverTick, null, token, watch, playerName);
    }

    /**
     * A client watch that was refused before it was asked, only to describe itself in the record
     * of the failed wait: it holds no token and is never polled.
     *
     * @param playerName the player whose client was to watch; null when the sender is no player
     */
    public static LogLineWait refusedClient(String playerName, String text) {
        return new LogLineWait(SOURCE_CLIENT, text, null, null, null, null, playerName);
    }

    /**
     * A client's first matching line for a watch. Ignored when no wait holds that token, or when
     * the token belongs to another player's watch.
     */
    public static void reported(UUID player, String token, String line, long clientTick, long serverTick) {
        ClientWatch watch = token == null ? null : CLIENT_WATCHES.get(token);
        if (watch == null || !watch.player.equals(player) || watch.line != null) {
            return;
        }
        watch.clientTick = clientTick;
        watch.serverTick = serverTick;
        watch.line = line == null ? "" : line;
    }

    /** A player left: the watches on their client can never be answered. */
    public static void loggedOut(UUID player) {
        for (ClientWatch watch : CLIENT_WATCHES.values()) {
            if (watch.player.equals(player)) {
                watch.playerLeft = true;
            }
        }
    }

    /** Whether a watch by this token is still waited on. For tests. */
    static boolean isWatching(String token) {
        return CLIENT_WATCHES.containsKey(token);
    }

    @Override
    public Poll poll(int elapsedTicks) {
        if (matchedLine != null) {
            return Poll.satisfied();
        }
        if (watch != null) {
            LogLineTap.refresh();
            LogLineTap.Line line = watch.match();
            if (line == null) {
                return Poll.pending();
            }
            matchedLine = line.getText();
            matchedTick = serverTick == null ? -1L : serverTick.getAsLong();
            return Poll.satisfied();
        }
        if (clientWatch.line != null) {
            matchedLine = clientWatch.line;
            matchedTick = clientWatch.serverTick;
            matchedClientTick = clientWatch.clientTick;
            return Poll.satisfied();
        }
        if (clientWatch.playerLeft) {
            return Poll.cancelled(ClientActionWait.REASON_SENDER_LOST);
        }
        return Poll.pending();
    }

    @Override
    public String kind() {
        return KIND;
    }

    /**
     * A server line may come from a random tick, so the world's ticks matter; a client's own log
     * does not depend on them.
     */
    @Override
    public boolean dependsOnWorldTime() {
        return SOURCE_SERVER.equals(source);
    }

    /** Ends the server's watch, taking the appender away with the last one, or forgets the client's token. */
    @Override
    public void ended() {
        if (watch != null) {
            LogLineTap.end(watch);
            watch = null;
        }
        if (token != null) {
            CLIENT_WATCHES.remove(token);
        }
    }

    @Override
    public String subject() {
        return "waitedFor=" + text;
    }

    @Override
    public void describe(LogRecord record) {
        record.add("source", source);
        record.add("player", playerName);
        record.add("waitedFor", text);
        if (matchedLine != null) {
            record.add("matchedLine", matchedLine.length() <= RECORD_LINE ? matchedLine
                    : matchedLine.substring(0, RECORD_LINE));
            if (matchedTick >= 0) {
                record.add("matchedTick", matchedTick);
            }
            if (matchedClientTick >= 0) {
                record.add("clientTick", matchedClientTick);
            }
        }
    }

    /** The server's receiver of a client's matched line: the waits, by token. */
    public static ToolkitChannel.LogWatchReportReceiver receiver() {
        return new ToolkitChannel.LogWatchReportReceiver() {
            @Override
            public void receive(EntityPlayerMP player, LogWatchReport report) {
                reported(player.getUniqueID(), report.getToken(), report.getLine(), report.getClientTick(),
                        player.world == null ? -1L : player.world.getTotalWorldTime());
            }
        };
    }

    /** Marks a leaving player's client watches as never to be answered. Registered on the event bus at mod start. */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null && event.player.world != null && !event.player.world.isRemote) {
                loggedOut(event.player.getUniqueID());
            }
        }
    }
}
