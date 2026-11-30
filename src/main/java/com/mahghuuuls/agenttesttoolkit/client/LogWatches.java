package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogLineTap;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.LogWatchReport;
import com.mahghuuuls.agenttesttoolkit.net.LogWatchRequest;
import com.mahghuuuls.agenttesttoolkit.net.ToolkitChannel;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The client's side of a server's wait for a line of the client's own log: each watch the server
 * sends is armed on {@link LogLineTap} as it arrives, its first match is said back once in a
 * {@link LogWatchReport}, and the watch ends then, at its deadline, or when the connection ends.
 *
 * <p>Each end writes the client's own {@code AWAIT side=CLIENT condition=log} record, so the
 * client's log shows the watch beside the server's record of the wait.
 */
public final class LogWatches implements ToolkitChannel.LogWatchReceiver {

    /** The matched line is cut to this many characters in the client's record, as in the server's. */
    static final int RECORD_LINE = 200;

    /** Where an answer goes: the server of this connection. */
    interface Answer {
        void send(LogWatchReport report);
    }

    /** One armed watch and the client ticks it has left. */
    private static final class Armed {
        final LogWatchRequest request;
        final LogLineTap.Watch watch;
        int ticksLeft;

        Armed(LogWatchRequest request, LogLineTap.Watch watch) {
            this.request = request;
            this.watch = watch;
            this.ticksLeft = request.getDeadlineTicks();
        }
    }

    /** Armed on the network thread, read and ended on the client thread, ended at a disconnect. */
    private final Map<String, Armed> armed = new ConcurrentHashMap<String, Armed>();
    /** Knows the version of the server of this connection; null in tests. */
    private final ClientActionExecutor server;

    public LogWatches(ClientActionExecutor server) {
        this.server = server;
    }

    /**
     * Network thread: arms the watch at once, so a line written while the request waits for the
     * client tick still counts. A second watch with the same token is ignored; a log that cannot be
     * watched arms nothing, and the server's wait runs out on its own time limit.
     */
    @Override
    public void receive(LogWatchRequest request) {
        if (armed.containsKey(request.getToken())) {
            return;
        }
        LogLineTap.Watch watch = LogLineTap.watch(request.getText());
        if (watch == null) {
            return;
        }
        armed.put(request.getToken(), new Armed(request, watch));
    }

    /**
     * One client tick: each watch with a match answers once and ends; each without one counts down
     * and ends at its deadline.
     *
     * @param clientTick   the client world's tick, sent with an answer
     * @param serverReads  whether the server of this connection reads an answer (1.11.0 or later)
     */
    void tick(long clientTick, Answer answer, boolean serverReads) {
        if (!armed.isEmpty()) {
            LogLineTap.refresh();
        }
        for (Map.Entry<String, Armed> entry : armed.entrySet()) {
            Armed watch = entry.getValue();
            LogLineTap.Line line = watch.watch.match();
            if (line != null) {
                if (end(entry.getKey())) {
                    record(watch.request, "satisfied", line.getText(), clientTick);
                    if (serverReads) {
                        answer.send(new LogWatchReport(watch.request.getToken(), line.getText(), clientTick));
                    }
                }
                continue;
            }
            if (--watch.ticksLeft <= 0 && end(entry.getKey())) {
                record(watch.request, "timedOut", null, clientTick);
            }
        }
    }

    /** Ends every watch: the connection that asked for them is gone. */
    void endAll() {
        for (Map.Entry<String, Armed> entry : armed.entrySet()) {
            if (end(entry.getKey())) {
                record(entry.getValue().request, "cancelled", null, -1L);
            }
        }
    }

    /** How many watches are armed. For tests. */
    int armedCount() {
        return armed.size();
    }

    /** Ends one watch; true for the call that ended it, so its record is written once. */
    private boolean end(String token) {
        Armed watch = armed.remove(token);
        if (watch == null) {
            return false;
        }
        LogLineTap.end(watch.watch);
        return true;
    }

    private static void record(LogWatchRequest request, String outcome, String line, long clientTick) {
        LogRecord record = LogRecord.of(EventType.AWAIT)
                .add("side", "CLIENT")
                .add("condition", "log")
                .add("source", "client")
                .add("outcome", outcome)
                .add("waitedFor", request.getText());
        if (line != null) {
            record.add("matchedLine", line.length() <= RECORD_LINE ? line : line.substring(0, RECORD_LINE));
        }
        if (clientTick >= 0) {
            record.add("clientTick", clientTick);
        }
        ToolkitLog.write(record);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || armed.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        long clientTick = mc.world == null ? -1L : mc.world.getTotalWorldTime();
        tick(clientTick, new Answer() {
            @Override
            public void send(LogWatchReport report) {
                ToolkitChannel.sendToServer(report);
            }
        }, server != null && ToolkitChannel.saidAtLeast(server.connectedServerVersion(), ToolkitChannel.VERSION_1_11_0));
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        endAll();
    }
}
