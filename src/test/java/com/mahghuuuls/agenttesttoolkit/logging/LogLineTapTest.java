package com.mahghuuuls.agenttesttoolkit.logging;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The log line tap: which lines a watch sees (not the toolkit's own, only after it starts, cut to
 * 1000 characters, the first match kept), when the appender is in the logging configuration (from
 * the first watch to the end of the last), and, through the real log4j of the test run, that a
 * logged line reaches a watch and the appender leaves the root logger with the last watch.
 */
class LogLineTapTest {

    /** Counts what the tap adds to and removes from the logging configuration. */
    private static final class Counting implements LogLineTap.Installer {
        final List<String> calls = new ArrayList<String>();
        /** The configuration in use; a test replaces it to stand for a reconfiguration. */
        String configuration = "first";

        @Override
        public Object install(LogLineTap.Appender appender) {
            calls.add("install " + configuration);
            return configuration;
        }

        @Override
        public Object current() {
            return configuration;
        }

        @Override
        public void uninstall(LogLineTap.Appender appender, Object from) {
            calls.add("uninstall " + from);
        }
    }

    private Counting counting;

    @BeforeEach
    void setUp() {
        counting = new Counting();
        LogLineTap.useInstallerForTesting(counting);
    }

    @AfterEach
    void tearDown() {
        LogLineTap.useInstallerForTesting(null);
    }

    @Test
    @DisplayName("the appender is added with the first watch and removed with the last, once each")
    void armAndDisarm() {
        assertFalse(LogLineTap.isArmed());
        LogLineTap.Watch first = LogLineTap.watch("a");
        LogLineTap.Watch second = LogLineTap.watch("b");
        assertTrue(LogLineTap.isArmed());
        LogLineTap.end(first);
        assertTrue(LogLineTap.isArmed(), "still armed for the second");
        LogLineTap.end(second);
        LogLineTap.end(second);
        assertFalse(LogLineTap.isArmed());
        List<String> expected = new ArrayList<String>();
        expected.add("install first");
        expected.add("uninstall first");
        assertEquals(expected, counting.calls);
    }

    @Test
    @DisplayName("a reconfiguration while armed moves the appender to the new configuration; nothing changes when none happened")
    void reconfigured() {
        LogLineTap.Watch watch = LogLineTap.watch("a");
        LogLineTap.refresh();
        assertEquals(java.util.Arrays.asList("install first"), counting.calls, "nothing changed");
        counting.configuration = "second";
        LogLineTap.refresh();
        assertEquals(java.util.Arrays.asList("install first", "uninstall first", "install second"), counting.calls);
        LogLineTap.end(watch);
        assertEquals("uninstall second", counting.calls.get(counting.calls.size() - 1),
                "taken out of the configuration it is in now");
        LogLineTap.refresh();
        assertEquals(4, counting.calls.size(), "nothing to keep with no watch");
    }

    @Test
    @DisplayName("a reply carrying the toolkit's prefix, as the console logs it or the client's chat does, never answers a watch")
    void ownReplyIgnored() {
        LogLineTap.Watch watch = LogLineTap.watch("never_written");
        LogLineTap.take("minecraft/DedicatedServer",
                "[DevToolkit] Waiting up to 40 ticks for a server log line with 'never_written'.", "Server thread");
        LogLineTap.take("minecraft/GuiNewChat",
                "[CHAT] [DevToolkit] Waiting up to 40 ticks for a line with 'never_written' in your client's log.",
                "Client thread");
        assertNull(watch.match(), "the wait's own reply does not answer it");
        LogLineTap.take("some.Mod", "a mod wrote never_written", "Server thread");
        assertEquals("a mod wrote never_written", watch.match().getText());
        LogLineTap.end(watch);
    }

    @Test
    @DisplayName("a watch sees lines after it starts, never the toolkit's own logger, and keeps the first match")
    void whatAWatchSees() {
        LogLineTap.take("SomeMod", "joined the game early", "Server thread");
        LogLineTap.Watch watch = LogLineTap.watch("joined the game");
        assertNull(watch.match(), "a line from before the watch does not count");
        LogLineTap.take(ToolkitLog.LOGGER_NAME, "[DevToolkit][AWAIT] waitedFor=\"joined the game\"", "Server thread");
        assertNull(watch.match(), "the toolkit's own line never matches");
        LogLineTap.take("Joined Game", "Joined The Game", "Server thread");
        assertNull(watch.match(), "case-sensitive");
        LogLineTap.take("minecraft/DedicatedServer", "Bob joined the game", "Server thread");
        LogLineTap.take("minecraft/DedicatedServer", "Carol joined the game", "Server thread");
        assertEquals("Bob joined the game", watch.match().getText());
        assertEquals("Server thread", watch.match().getThread());
        LogLineTap.end(watch);
        assertTrue(LogLineTap.isOwnLogger("DevToolkit"));
        assertFalse(LogLineTap.isOwnLogger("minecraft/DedicatedServer"));
    }

    @Test
    @DisplayName("a line is cut to 1000 characters before it is matched and kept")
    void cut() {
        StringBuilder longLine = new StringBuilder();
        for (int i = 0; i < 1500; i++) {
            longLine.append('x');
        }
        assertEquals(1000, LogLineTap.cut(longLine.toString()).length());
        assertEquals("short", LogLineTap.cut("short"));
        assertEquals("", LogLineTap.cut(null));
        LogLineTap.Watch beyond = LogLineTap.watch("needle");
        LogLineTap.take("SomeMod", longLine + "needle", "t");
        assertNull(beyond.match(), "text past the cut is not matched");
        LogLineTap.take("SomeMod", longLine.substring(0, 10) + "needle", "t");
        assertNotNull(beyond.match());
        LogLineTap.end(beyond);
    }

    @Test
    @DisplayName("with the test run's log4j: a logged line reaches the watch, and the appender leaves the root logger with it")
    void realLogging() {
        LogLineTap.useInstallerForTesting(null);
        LogLineTap.Watch watch = LogLineTap.watch("tap check 7f3e");
        assertNotNull(watch, "the test run logs through log4j2's core");
        LoggerContext context = ((org.apache.logging.log4j.core.Logger) LogManager.getLogger(ToolkitLog.LOGGER_NAME))
                .getContext();
        assertTrue(context.getConfiguration().getRootLogger().getAppenders()
                .containsKey(LogLineTap.APPENDER_NAME), "added to the root logger");
        LogManager.getLogger(ToolkitLog.LOGGER_NAME).error("own line: tap check 7f3e");
        assertNull(watch.match(), "the toolkit's own logger is left out");
        LogManager.getLogger("some.other.Mod").error("a mod says tap check 7f3e");
        assertNotNull(watch.match());
        assertEquals("a mod says tap check 7f3e", watch.match().getText());
        LogLineTap.end(watch);
        assertFalse(context.getConfiguration().getRootLogger().getAppenders()
                .containsKey(LogLineTap.APPENDER_NAME), "removed with the last watch");
    }

    @Test
    @DisplayName("the tap's source never writes a record or a log line, so a match cannot log a line that matches again")
    void neverLogs() throws IOException {
        String source = new String(Files.readAllBytes(new File(
                "src/main/java/com/mahghuuuls/agenttesttoolkit/logging/LogLineTap.java").toPath()),
                StandardCharsets.UTF_8);
        for (String call : new String[] {"ToolkitLog.write", "ToolkitLog.error", "System.out", "System.err",
                ".info(", ".warn(", ".error(", ".debug(", ".trace(", ".log("}) {
            assertFalse(source.contains(call), "LogLineTap calls " + call);
        }
    }
}
