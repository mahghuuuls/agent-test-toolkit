package com.mahghuuuls.agenttesttoolkit.client;

import com.mahghuuuls.agenttesttoolkit.logging.LogLineTap;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.LogWatchReport;
import com.mahghuuuls.agenttesttoolkit.net.LogWatchRequest;
import org.apache.logging.log4j.LogManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The client's side of a log watch, with the test run's real logging: a watch armed as it arrives,
 * its first matching line answered once with the token and the client tick, and the watch ended
 * then, at its deadline, or at a disconnect, each with the client's own record.
 */
class LogWatchesTest {

    private static final String TOKEN = "0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f0f";

    private final List<LogWatchReport> answers = new ArrayList<LogWatchReport>();
    private final LogWatches.Answer answer = new LogWatches.Answer() {
        @Override
        public void send(LogWatchReport report) {
            answers.add(report);
        }
    };
    private LogWatches watches;

    @BeforeEach
    void setUp() {
        answers.clear();
        watches = new LogWatches(null);
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        watches.endAll();
        ToolkitLog.stopCaptureForTesting();
    }

    private static String lastAwait() {
        String found = "";
        for (String line : ToolkitLog.capturedForTesting()) {
            if (line.contains("[AWAIT]")) {
                found = line;
            }
        }
        return found;
    }

    @Test
    @DisplayName("the first matching line is answered once with its token and client tick, and the watch ends")
    void matchAnswered() {
        watches.receive(new LogWatchRequest(TOKEN, "Saved screenshot", 100));
        watches.receive(new LogWatchRequest(TOKEN, "Saved screenshot", 100));
        assertEquals(1, watches.armedCount(), "one watch per token");
        assertTrue(LogLineTap.isArmed());
        watches.tick(10L, answer, true);
        assertTrue(answers.isEmpty());
        LogManager.getLogger("net.minecraft.client.Minecraft").error("[CHAT] Saved screenshot as shot1.png");
        LogManager.getLogger("net.minecraft.client.Minecraft").error("[CHAT] Saved screenshot as shot2.png");
        watches.tick(11L, answer, true);
        watches.tick(12L, answer, true);
        assertEquals(1, answers.size(), "answered once");
        assertEquals(TOKEN, answers.get(0).getToken());
        assertEquals("[CHAT] Saved screenshot as shot1.png", answers.get(0).getLine());
        assertEquals(11L, answers.get(0).getClientTick());
        assertEquals(0, watches.armedCount());
        assertFalse(LogLineTap.isArmed(), "the appender left with the last watch");
        String await = lastAwait();
        assertTrue(await.contains("side=CLIENT") && await.contains("condition=log") && await.contains("outcome=satisfied")
                && await.contains("clientTick=11"), await);
    }

    @Test
    @DisplayName("a server that does not read an answer is sent none, and the watch still ends")
    void serverTooOld() {
        watches.receive(new LogWatchRequest(TOKEN, "needle 51c2", 100));
        LogManager.getLogger("some.Mod").error("needle 51c2");
        watches.tick(5L, answer, false);
        assertTrue(answers.isEmpty());
        assertEquals(0, watches.armedCount());
    }

    @Test
    @DisplayName("a watch ends at its deadline in client ticks, and all end at a disconnect")
    void deadlineAndDisconnect() {
        watches.receive(new LogWatchRequest(TOKEN, "never 9a1b", 2));
        watches.tick(1L, answer, true);
        assertEquals(1, watches.armedCount());
        watches.tick(2L, answer, true);
        assertEquals(0, watches.armedCount());
        assertTrue(lastAwait().contains("outcome=timedOut"), lastAwait());
        watches.receive(new LogWatchRequest("1f1f1f1f1f1f1f1f1f1f1f1f1f1f1f1f", "never 9a1b", 100));
        watches.endAll();
        assertEquals(0, watches.armedCount());
        assertTrue(lastAwait().contains("outcome=cancelled"), lastAwait());
        assertFalse(LogLineTap.isArmed());
        assertTrue(answers.isEmpty());
    }
}
