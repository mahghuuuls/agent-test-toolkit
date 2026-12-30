package com.mahghuuuls.agenttesttoolkit.net;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.SessionStamp;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the server knows about each toolkit client: whether it said hello, and whether it lets a
 * server ask it for a lifecycle step (ARC-022, REQ-203). Server thread only for writes; the map
 * is concurrent so a status read from another thread is safe.
 *
 * <p>Forgotten at logout, and said again at every join, so a client that changes its setting
 * is believed from its next join. The server says {@link ServerHello} first, at login, to a
 * client new enough to read it.
 */
public final class ClientCapabilities {

    /**
     * Told about every accepted report, after its record. The inbox installs one for its
     * reconnects, and the bundle waits one for the steps they wait on.
     */
    public interface ReportListener {
        void onReport(EntityPlayerMP player, ClientActionReport report);
    }

    private static final Map<UUID, Boolean> ALLOW = new ConcurrentHashMap<UUID, Boolean>();
    /** The toolkit version each client said hello with. */
    private static final Map<UUID, String> VERSION = new ConcurrentHashMap<UUID, String>();
    /** The one close, respawn or quit each player's client may answer. */
    private static final Map<UUID, Outstanding> OUTSTANDING = new ConcurrentHashMap<UUID, Outstanding>();
    /**
     * The one reconnect each player's client may answer, kept apart so a later close cannot
     * replace it, and kept across the logout the reconnect causes (CYC5-006).
     */
    private static final Map<UUID, Outstanding> RECONNECTS = new ConcurrentHashMap<UUID, Outstanding>();
    /**
     * The player actions each client may still answer, oldest first, by their answer key. Kept
     * apart from the one close or respawn, since several actions can be asked in quick succession
     * and each answer belongs in the log. Bounded, so a client that never answers cannot grow it.
     */
    private static final Map<UUID, java.util.LinkedHashMap<String, Outstanding>> ACTIONS =
            new ConcurrentHashMap<UUID, java.util.LinkedHashMap<String, Outstanding>>();
    /** At most this many unanswered player actions are remembered per player; older ones are forgotten. */
    static final int MAX_OUTSTANDING_ACTIONS = 16;
    /** Players asked to reconnect who have not logged out yet: no other step is sent meanwhile. */
    private static final Set<UUID> LEAVING = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    /** When each outstanding reconnect was asked, wall clock. */
    private static final Map<UUID, Long> RECONNECT_ASKED = new ConcurrentHashMap<UUID, Long>();
    /** When a player with an outstanding reconnect logged in again, wall clock. */
    private static final Map<UUID, Long> RECONNECT_RETURNED = new ConcurrentHashMap<UUID, Long>();
    /** What each outstanding reconnect's return is checked and recorded against. */
    private static final Map<UUID, ReturnExpected> RETURNS = new ConcurrentHashMap<UUID, ReturnExpected>();
    /** The player last asked to reconnect under a name, lower case, so one who is away is found by name. */
    private static final Map<String, UUID> RECONNECT_NAMES = new ConcurrentHashMap<String, UUID>();
    /** Each player's connection number, from the hello it said on that connection. */
    private static final Map<UUID, Integer> CONNECTION = new ConcurrentHashMap<UUID, Integer>();
    /** Counts every hello since this process started, so each connection has a number of its own. */
    private static final java.util.concurrent.atomic.AtomicInteger CONNECTIONS =
            new java.util.concurrent.atomic.AtomicInteger();

    /**
     * One request a client may still answer: the key its answers carry, and who sent it from
     * another player's command, so the record of the answer names them as the request's did.
     */
    static final class Outstanding {
        final String key;
        /** The forwarder's name; empty for a step of the client's own player. */
        final String forwardedBy;
        /** The step, for a lifecycle request; null for a player action. */
        final String step;
        /** When it was asked, wall clock. */
        final long askedAtMillis;

        Outstanding(String key, String forwardedBy) {
            this(key, forwardedBy, null, 0L);
        }

        Outstanding(String key, String forwardedBy, String step, long askedAtMillis) {
            this.key = key;
            this.forwardedBy = forwardedBy == null ? "" : forwardedBy;
            this.step = step;
            this.askedAtMillis = askedAtMillis;
        }
    }

    /**
     * How long an unanswered respawn or close keeps a second one of its kind from being sent. A
     * respawn's client answers within its own 100-tick wait, a close a tick after it acts; an
     * answer lost on the way stops blocking after this.
     */
    static final long PENDING_STEP_MILLIS = 10000L;

    /** The token a returning client must show, and what the return record names. */
    static final class ReturnExpected {
        final String token;
        final String requestId;
        final boolean logout;
        final long askedAtMillis;

        ReturnExpected(String token, String requestId, boolean logout, long askedAtMillis) {
            this.token = token;
            this.requestId = requestId;
            this.logout = logout;
            this.askedAtMillis = askedAtMillis;
        }
    }

    /** How long after that login the reconnect's report may take before the player is not busy. */
    static final long RETURN_REPORT_GRACE_MILLIS = 10000L;
    /** Every listener, told in the order installed; a list, so one listener never replaces another. */
    private static final java.util.List<ReportListener> LISTENERS =
            new java.util.concurrent.CopyOnWriteArrayList<ReportListener>();

    private ClientCapabilities() {
    }

    /** Adds a listener told about every accepted report. Installed once each, at mod start. */
    public static void addReportListener(ReportListener reportListener) {
        if (reportListener != null) {
            LISTENERS.add(reportListener);
        }
    }

    /** The toolkit version this player's client said hello with; null before any hello. */
    public static String helloVersion(EntityPlayerMP player) {
        return player == null ? null : VERSION.get(player.getUniqueID());
    }

    /** True when this player's client said hello; null when it has not (yet). */
    public static Boolean allowsActions(EntityPlayerMP player) {
        return player == null ? null : ALLOW.get(player.getUniqueID());
    }

    /**
     * Remembers a reconnect as it is sent: the token its client will show when it is back, the
     * inbox request that asked for it, if any, and whether it logs the player out.
     */
    public static void expectReconnect(EntityPlayerMP player, long requestTick, String token, String requestId,
                                       boolean logout, String forwardedBy) {
        expectReconnect(player.getUniqueID(), player.getName(), requestTick, token, requestId, logout, forwardedBy);
    }

    static void expectReconnect(UUID player, String name, long requestTick, String token, String requestId,
                                boolean logout, String forwardedBy) {
        expect(player, ClientActionRequest.RECONNECT, requestTick, forwardedBy);
        RETURNS.put(player, new ReturnExpected(token, requestId, logout, System.currentTimeMillis()));
        RECONNECT_NAMES.put(name.toLowerCase(Locale.ROOT), player);
    }

    /**
     * Remembers the request a player's client may answer next. Called as it is sent.
     *
     * @param forwardedBy who sent it from another player's command; empty for the client's own player
     */
    public static void expect(EntityPlayerMP player, String step, long requestTick, String forwardedBy) {
        expect(player.getUniqueID(), step, requestTick, forwardedBy);
    }

    /**
     * Remembers a player action as it is sent. Its token tells its answer from another of the
     * same step asked in the same tick.
     *
     * @param forwardedBy who sent it from another player's command; empty for the client's own player
     */
    public static void expectAction(EntityPlayerMP player, String step, long requestTick, String token,
                                    String forwardedBy) {
        expectAction(player.getUniqueID(), step, requestTick, token, forwardedBy);
    }

    static void expectAction(UUID player, String step, long requestTick, String token) {
        expectAction(player, step, requestTick, token, "");
    }

    static void expectAction(UUID player, String step, long requestTick, String token, String forwardedBy) {
        java.util.LinkedHashMap<String, Outstanding> waiting = ACTIONS.get(player);
        if (waiting == null) {
            waiting = new java.util.LinkedHashMap<String, Outstanding>();
            ACTIONS.put(player, waiting);
        }
        String key = answerKey(step, requestTick, token);
        waiting.put(key, new Outstanding(key, forwardedBy));
        while (waiting.size() > MAX_OUTSTANDING_ACTIONS) {
            waiting.remove(waiting.keySet().iterator().next());
        }
    }

    static void expect(UUID player, String step, long requestTick) {
        expect(player, step, requestTick, "");
    }

    static void expect(UUID player, String step, long requestTick, String forwardedBy) {
        Outstanding request = new Outstanding(answerKey(step, requestTick, ""), forwardedBy, step,
                System.currentTimeMillis());
        if (ClientActionRequest.RECONNECT.equals(step)) {
            RECONNECTS.put(player, request);
            RECONNECT_ASKED.put(player, Long.valueOf(System.currentTimeMillis()));
            LEAVING.add(player);
        } else {
            OUTSTANDING.put(player, request);
        }
    }

    /**
     * The key every answer to a request is known by, the one derivation for the server's
     * outstanding requests, the answers a bundle waits on and the inbox's late failure lines: a
     * step answered by its token is told by step, request tick and token; a lifecycle step by its
     * step and request tick alone, since only a reconnect's last answer carries its token.
     */
    public static String answerKey(String step, long requestTick, String token) {
        return isTokenStep(step) ? key(step, requestTick) + "#" + (token == null ? "" : token)
                : key(step, requestTick);
    }

    /**
     * Whether a respawn or close of this kind still waits for its answer from this player's client.
     * Their answers carry no token, so two asked in the same tick could not be told apart: the
     * first answer would settle the second's wait and the second answer would be dropped. A second
     * one is refused instead ({@code devtool.client.busy}) until the first is answered.
     */
    public static boolean isStepPending(EntityPlayerMP player, String step) {
        return player != null && isStepPending(player.getUniqueID(), step, System.currentTimeMillis());
    }

    static boolean isStepPending(UUID player, String step, long nowMillis) {
        if (!ClientActionRequest.RESPAWN.equals(step) && !ClientActionRequest.CLOSE.equals(step)) {
            return false;
        }
        Outstanding request = OUTSTANDING.get(player);
        return request != null && step.equals(request.step)
                && nowMillis - request.askedAtMillis <= PENDING_STEP_MILLIS;
    }

    /**
     * True while this player's client is on a reconnect: about to leave, or back and not yet
     * reported. A step sent now would be lost in the leave, or answered in place of the
     * reconnect's own report. A reconnect that never reports, because its rejoin failed, stops
     * counting after the window a rejoin may take.
     */
    public static boolean isBusy(EntityPlayerMP player, long windowMillis) {
        return player != null && isBusy(player.getUniqueID(), System.currentTimeMillis(), windowMillis);
    }

    static boolean isBusy(UUID player, long nowMillis, long windowMillis) {
        Long asked = RECONNECT_ASKED.get(player);
        if (asked == null || nowMillis - asked.longValue() > windowMillis) {
            // Also a client that never answered at all: it does not block forever.
            return false;
        }
        Long returned = RECONNECT_RETURNED.get(player);
        if (returned != null && nowMillis - returned.longValue() > RETURN_REPORT_GRACE_MILLIS) {
            // Back without the reconnect's report: it failed, or the person came back by hand.
            return false;
        }
        return LEAVING.contains(player) || RECONNECTS.containsKey(player);
    }

    /** The same for a player by name, who may be away: true until a reconnect asked of them is finished. */
    public static boolean isReconnecting(String playerName, long windowMillis) {
        return isReconnecting(playerName, System.currentTimeMillis(), windowMillis);
    }

    static boolean isReconnecting(String playerName, long nowMillis, long windowMillis) {
        UUID player = RECONNECT_NAMES.get(playerName.toLowerCase(Locale.ROOT));
        return player != null && isBusy(player, nowMillis, windowMillis);
    }

    private static String key(String step, long requestTick) {
        return step + "@" + requestTick;
    }

    /**
     * Whether a report answers the request this player's client was sent. Anything else, such as
     * a report nobody asked for, is dropped without a record, so a client cannot fill the log.
     * A final result settles the request; {@code left}, the half of a reconnect sent before
     * leaving, does not.
     */
    static boolean accept(UUID player, ClientActionReport report) {
        return settle(player, report) != null;
    }

    /**
     * The request this report answers, or null when it answers none; a final answer settles it,
     * as {@link #accept} describes.
     */
    static Outstanding settle(UUID player, ClientActionReport report) {
        String expected = answerKey(report.getStep(), report.getRequestTick(), report.getToken());
        if (isTokenStep(report.getStep())) {
            java.util.LinkedHashMap<String, Outstanding> waiting = ACTIONS.get(player);
            if (waiting == null || report.getToken().isEmpty()) {
                return null;
            }
            // Such as a hold: when the input goes down, and when it is released.
            boolean started = "started".equals(report.getResult());
            if (started && !answersTwice(report.getStep())) {
                return null;
            }
            return started ? waiting.get(expected) : waiting.remove(expected);
        }
        boolean reconnect = ClientActionRequest.RECONNECT.equals(report.getStep());
        Map<UUID, Outstanding> slot = reconnect ? RECONNECTS : OUTSTANDING;
        Outstanding request = slot.get(player);
        if (request == null || !request.key.equals(expected)) {
            return null;
        }
        if (!"left".equals(report.getResult())) {
            slot.remove(player);
            if (reconnect && !"done".equals(report.getResult())) {
                // Refused or failed: no return is coming.
                RETURNS.remove(player);
            }
            if (reconnect) {
                // Refused, or back: no leave is coming any more.
                LEAVING.remove(player);
                RECONNECT_ASKED.remove(player);
                RECONNECT_RETURNED.remove(player);
            }
        }
        return request;
    }

    /**
     * A step that may answer {@code started} before its final answer: a held input, which answers
     * as it goes down and as it is released, or a hover, which from 1.15.0 also answers once its
     * pointer is in place. A player action's hold, a key's hold, a turn of the view spread over
     * ticks, and a hover.
     */
    static boolean answersTwice(String step) {
        return com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions.HOLD.equals(step)
                || com.mahghuuuls.agenttesttoolkit.inbox.InputOptions.KEY.equals(step)
                || com.mahghuuuls.agenttesttoolkit.inbox.InputOptions.LOOK.equals(step)
                || com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions.HOVER.equals(step);
    }

    /**
     * A step answered by its token: the player actions and every step of the newer input and
     * screen messages, several of which may be asked in quick succession.
     */
    static boolean isTokenStep(String step) {
        return com.mahghuuuls.agenttesttoolkit.inbox.PlayerActionOptions.isStep(step)
                || com.mahghuuuls.agenttesttoolkit.inbox.InputOptions.isStep(step)
                || com.mahghuuuls.agenttesttoolkit.inbox.ScreenOptions.isStep(step);
    }

    /**
     * The leave happened; an outstanding reconnect now waits for the return. A respawn, close or
     * quit asked before the leave is forgotten: only the connection it was sent on could answer
     * it, so a later answer with the same step and request tick belongs to another request.
     */
    static void loggedOut(UUID player) {
        LEAVING.remove(player);
        RECONNECT_RETURNED.remove(player);
        OUTSTANDING.remove(player);
    }

    /** Back after a leave: an outstanding reconnect's report should follow at once. */
    static void loggedIn(UUID player, long nowMillis) {
        if (RECONNECTS.containsKey(player) && !LEAVING.contains(player)) {
            RECONNECT_RETURNED.put(player, Long.valueOf(nowMillis));
        }
    }

    /**
     * Whether this player's client said hello with a toolkit at least this version. A step a
     * client cannot read is never sent: it would drop it, and no report would come back.
     */
    public static boolean saidHelloAtLeast(EntityPlayerMP player, int[] minimum) {
        String version = player == null ? null : VERSION.get(player.getUniqueID());
        return version != null && ToolkitChannel.atLeast(version, minimum);
    }

    static void hello(EntityPlayerMP player, String version, boolean allowActions) {
        connected(player.getUniqueID());
        VERSION.put(player.getUniqueID(), version);
        ALLOW.put(player.getUniqueID(), Boolean.valueOf(allowActions));
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.CLIENT_HELLO), player);
        SessionStamp.apply(record);
        ToolkitLog.write(helloRecord(record, player.getName(), player.getUniqueID(), version, allowActions));
    }

    /**
     * The server's record of a hello: who, on which connection, with which toolkit, and whether it
     * allows actions. A test of two clients waits for this before it sends either a step.
     */
    static LogRecord helloRecord(LogRecord record, String name, UUID player, String version, boolean allowActions) {
        record.add("player", name);
        addIdentity(record, player);
        record.add("clientVersion", version == null || version.isEmpty() ? "none" : version);
        record.add("allowActions", allowActions);
        return record;
    }


    /**
     * Adds {@code playerUuid} and {@code connection} to a {@code CLIENT_ACTION} record, so the
     * requests and reports of two clients, or of one client before and after a rejoin, are told
     * apart by more than a name. {@code connection} is left out before this player's first hello.
     */
    public static void addIdentity(LogRecord record, EntityPlayerMP player) {
        addIdentity(record, player.getUniqueID());
    }

    static void addIdentity(LogRecord record, UUID player) {
        record.add("playerUuid", player.toString());
        Integer connection = CONNECTION.get(player);
        if (connection != null) {
            record.add("connection", connection.intValue());
        }
    }

    /** Numbers a new connection of this player, at its hello. */
    static void connected(UUID player) {
        CONNECTION.put(player, Integer.valueOf(CONNECTIONS.incrementAndGet()));
    }

    static void report(EntityPlayerMP player, ClientActionReport report) {
        Outstanding answered = settle(player.getUniqueID(), report);
        if (answered == null) {
            return;
        }
        if (player.server != null) {
            report.withFields(serverView(report, player.server.getPlayerList().getViewDistance(),
                    player.server.isSinglePlayer() && player.getName().equals(player.server.getServerOwner())));
        }
        LogRecord record = RecordContext.stamp(LogRecord.of(EventType.CLIENT_ACTION), player);
        SessionStamp.apply(record);
        record.add("action", "reported");
        record.add("player", player.getName());
        addIdentity(record, player);
        // Only a step sent from another player's command names who sent it.
        record.add("forwardedBy", answered.forwardedBy);
        record.add("step", report.getStep());
        record.add("result", report.getResult());
        record.add("reason", report.getReason());
        record.add("screen", report.getScreen());
        record.add("showing", report.getShowing());
        record.add("requestTick", report.getRequestTick());
        for (Map.Entry<String, String> field : report.getFields().entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
        ToolkitLog.write(record);
        if (com.mahghuuuls.agenttesttoolkit.inbox.InputOptions.CAMERA.equals(report.getStep())
                && "done".equals(report.getResult())) {
            // The read as the server heard it, under its own type, so a server log alone, as on a
            // dedicated server, has where the player looked.
            ToolkitLog.write(cameraRecord(RecordContext.stamp(LogRecord.of(EventType.CAMERA), player), player, report));
        }
        if (ClientActionRequest.RECONNECT.equals(report.getStep()) && "done".equals(report.getResult())) {
            // Before the listener: a gate that waits for the return reads this one record, and
            // it must come before the inbox says it resumed.
            recordReturn(player, report);
        }
        for (ReportListener current : LISTENERS) {
            try {
                current.onReport(player, report);
            } catch (RuntimeException e) {
                // Contained, so one listener's failure cannot keep the report from the next.
                ToolkitLog.error("Client report listener failed", player.getName() + ": " + e);
            }
        }
    }

    /**
     * What the server knows of a view distance its client just set: how far it sends the land itself, and
     * whether that is less than the client shows. Nothing for the owner of a single-player game, whose
     * server follows the client's number a tick later.
     */
    static Map<String, String> serverView(ClientActionReport report, int serverDistance, boolean owner) {
        Map<String, String> fields = new java.util.LinkedHashMap<String, String>();
        String now = report.getFields().get("now");
        if (owner || now == null || !"done".equals(report.getResult())
                || !com.mahghuuuls.agenttesttoolkit.inbox.InputOptions.DISTANCE.equals(report.getStep())) {
            return fields;
        }
        fields.put("serverViewDistance", String.valueOf(serverDistance));
        try {
            if (Integer.parseInt(now) > serverDistance) {
                fields.put("limitedByServer", "true");
            }
        } catch (NumberFormatException notANumber) {
            // A client's own word: recorded as it came, and nothing is concluded from it.
        }
        return fields;
    }

    /** The server's {@code CAMERA} record of a camera read its client reported: who, the open screen, the read's fields. */
    private static LogRecord cameraRecord(LogRecord record, EntityPlayerMP player, ClientActionReport report) {
        SessionStamp.apply(record);
        record.add("player", player.getName());
        addIdentity(record, player);
        record.add("screen", report.getScreen());
        for (Map.Entry<String, String> field : report.getFields().entrySet()) {
            record.add(field.getKey(), field.getValue());
        }
        return record.add("requestTick", report.getRequestTick());
    }

    /**
     * One record when a reconnect's client is back, carrying everything a test needs to tie the
     * return to its request: the player, the request, the time away, the logout, the connection.
     * Only for the token the reconnect was sent with; a client showing another writes none.
     */
    static void recordReturn(EntityPlayerMP player, ClientActionReport report) {
        java.net.SocketAddress remote = player.connection == null || player.connection.getNetworkManager() == null
                ? null : player.connection.getNetworkManager().getRemoteAddress();
        LogRecord base = RecordContext.stamp(LogRecord.of(EventType.CLIENT_ACTION), player);
        SessionStamp.apply(base);
        LogRecord record = returnRecord(base, RETURNS.remove(player.getUniqueID()), report, player.getName(),
                player.getUniqueID(), remote == null ? "none" : remote.toString(),
                CONNECTION.get(player.getUniqueID()), System.currentTimeMillis());
        if (record != null) {
            ToolkitLog.write(record);
        }
    }

    /**
     * The return record from plain values, or null when the report is not the return of the
     * reconnect expected. {@code awayMs} is the client's own measure, from its leave to its
     * return; a client too old to report it gets the server's, from the request to the return.
     */
    static LogRecord returnRecord(LogRecord record, ReturnExpected expected, ClientActionReport report, String name,
                                  UUID uuid, String remote, Integer connection, long nowMillis) {
        if (!isReturnOf(expected, report.getToken())) {
            return null;
        }
        record.add("action", "returned");
        record.add("player", name);
        record.add("uuid", uuid.toString());
        record.add("requestId", expected.requestId);
        String away = report.getFields().get("awayMs");
        record.add("awayMs", away != null ? away : String.valueOf(nowMillis - expected.askedAtMillis));
        record.add("logout", expected.logout);
        // How the single-player logout leave went, when the client paused the game before it.
        record.add("leave", report.getFields().get("leave"));
        record.add("leaveWaitMs", report.getFields().get("leaveWaitMs"));
        record.add("remote", remote);
        if (connection != null) {
            record.add("connection", connection.intValue());
        }
        record.add("requestTick", report.getRequestTick());
        return record;
    }

    /** The return of an expected reconnect: the same token, which only that client was given. */
    static boolean isReturnOf(ReturnExpected expected, String token) {
        return expected != null && expected.token != null && !expected.token.isEmpty()
                && expected.token.equals(token);
    }

    /**
     * Says {@link ServerHello} at login and forgets a player's answer when they leave. A
     * reconnect's outstanding request is kept: the client answers it when it is back
     * (CYC5-006). Registered on the event bus at mod start.
     */
    public static final class LogoutListener {
        @SubscribeEvent
        public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.player != null) {
                loggedIn(event.player.getUniqueID(), System.currentTimeMillis());
            }
            if (event.player instanceof EntityPlayerMP && ToolkitChannel.clientSpeaksActions((EntityPlayerMP) event.player)) {
                ToolkitChannel.send(new ServerHello(com.mahghuuuls.agenttesttoolkit.Tags.VERSION),
                        (EntityPlayerMP) event.player);
            }
        }

        @SubscribeEvent
        public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player != null) {
                ALLOW.remove(event.player.getUniqueID());
                VERSION.remove(event.player.getUniqueID());
                // An action asked before the leave is not answered by the client that comes back.
                ACTIONS.remove(event.player.getUniqueID());
                loggedOut(event.player.getUniqueID());
                com.mahghuuuls.agenttesttoolkit.command.sub.TestDistances.left(event.player.getUniqueID());
            }
        }
    }

    /** For tests. */
    static void resetForTesting() {
        ALLOW.clear();
        VERSION.clear();
        OUTSTANDING.clear();
        ACTIONS.clear();
        RETURNS.clear();
        RECONNECT_NAMES.clear();
        CONNECTION.clear();
        RECONNECTS.clear();
        RECONNECT_ASKED.clear();
        RECONNECT_RETURNED.clear();
        LEAVING.clear();
        LISTENERS.clear();
    }
}
