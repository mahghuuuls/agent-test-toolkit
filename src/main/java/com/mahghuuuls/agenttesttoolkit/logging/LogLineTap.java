package com.mahghuuuls.agenttesttoolkit.logging;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Watches the game's log for a line that contains a text, for as long as someone waits for one.
 *
 * <p>The one owner of the appender this needs. It is added to the root logger's configuration when
 * the first watch starts and removed when the last one ends, so the game's logging pays nothing
 * while no bundle waits for a line. It takes the lines the log file takes (info and above), as
 * formatted messages without the logger's prefix, cut to {@link #MAX_LINE} characters, and leaves
 * out the toolkit's own logger and any line carrying the toolkit's {@code [DevToolkit]} prefix: a
 * reply to a command reaches the log through other loggers, and a wait must not match its own reply.
 *
 * <p>The appender belongs to the configuration it was added to. When the logging system is
 * reconfigured while watches are armed, {@link #refresh} adds a new one to the new configuration.
 *
 * <p>The appender never logs and never matches the toolkit's own lines: a match is only kept, so a
 * line written about a match can never match again, and a failure inside the appender is swallowed
 * rather than logged from inside the logging system. Lines arrive on whatever thread logged them
 * (the server, the client, the network); each watch keeps its first match in an atomic slot that
 * its owner reads on its own thread.
 *
 * <p>The same tap serves the server's waits and, on a client, the server's watches of the client's
 * log. In single player both sides write one log, so a watch on either side sees both sides' lines.
 */
public final class LogLineTap {

    /** A line is cut to this many characters before it is matched and kept. */
    public static final int MAX_LINE = 1000;
    /** The appender's name in the logging configuration, unique to the toolkit. */
    static final String APPENDER_NAME = "AgentTestToolkitLogLineTap";

    /** One line a watch matched, and the thread that logged it. */
    public static final class Line {
        private final String text;
        private final String thread;

        Line(String text, String thread) {
            this.text = text;
            this.thread = thread;
        }

        /** The formatted message, at most {@link #MAX_LINE} characters. */
        public String getText() {
            return text;
        }

        /** The name of the thread that logged it, such as {@code Server thread}. */
        public String getThread() {
            return thread;
        }
    }

    /** One watch: the text it looks for, and its first match once there is one. */
    public static final class Watch {
        private final String text;
        private final AtomicReference<Line> first = new AtomicReference<Line>();

        private Watch(String text) {
            this.text = text;
        }

        public String getText() {
            return text;
        }

        /** The first line that matched since the watch started; null while none has. */
        public Line match() {
            return first.get();
        }

        void offer(Line line) {
            if (first.get() == null && line.getText().contains(text)) {
                first.compareAndSet(null, line);
            }
        }
    }

    /** The toolkit's prefix, on its records and on every reply it sends. */
    static final String TOOLKIT_PREFIX = "[DevToolkit]";

    /** Where the appender is added and removed; the game's logging, or a test's stand-in. */
    interface Installer {
        /**
         * Adds the appender to the configuration in use now, and gives that configuration; null when
         * the logging system is not one it can be added to.
         */
        Object install(Appender appender);

        /** The configuration in use now; null when there is none it can add to. */
        Object current();

        /** Takes the appender out of the configuration it was added to. */
        void uninstall(Appender appender, Object configuration);
    }

    private static final List<Watch> WATCHES = new CopyOnWriteArrayList<Watch>();
    private static final Object LOCK = new Object();
    private static Installer installer = new Log4jInstaller();
    private static Appender installed;
    /** The configuration the appender was added to. */
    private static Object installedOn;

    private LogLineTap() {
    }

    /**
     * Starts a watch for a line that contains this text, from now on; null when the log cannot be
     * watched here, because the logging system is not log4j2's core.
     */
    public static Watch watch(String text) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("a watch needs a text");
        }
        synchronized (LOCK) {
            if (installed == null) {
                Appender appender = new Appender();
                Object configuration = installer.install(appender);
                if (configuration == null) {
                    return null;
                }
                installed = appender;
                installedOn = configuration;
            }
            Watch watch = new Watch(text);
            WATCHES.add(watch);
            return watch;
        }
    }

    /** Ends a watch; the appender goes with the last one. Ending one twice, or null, does nothing. */
    public static void end(Watch watch) {
        if (watch == null) {
            return;
        }
        synchronized (LOCK) {
            WATCHES.remove(watch);
            if (WATCHES.isEmpty() && installed != null) {
                Appender appender = installed;
                installed = null;
                installer.uninstall(appender, installedOn);
                installedOn = null;
            }
        }
    }

    /**
     * Keeps the appender in the configuration in use: when the logging system was reconfigured since
     * it was added, the appender is taken out of the old configuration and a new one is added to the
     * new. Cheap when nothing changed; the waits call it at each poll.
     */
    public static void refresh() {
        synchronized (LOCK) {
            if (installed == null) {
                return;
            }
            Object now = installer.current();
            if (now == null || now == installedOn) {
                return;
            }
            installer.uninstall(installed, installedOn);
            Appender appender = new Appender();
            Object configuration = installer.install(appender);
            installed = configuration == null ? null : appender;
            installedOn = configuration;
        }
    }

    /** Whether the appender is in the logging configuration now. */
    public static boolean isArmed() {
        synchronized (LOCK) {
            return installed != null;
        }
    }

    /**
     * One logged line, as the appender takes it: the toolkit's own logger left out, the message cut,
     * and every watch offered it. Never throws and never logs.
     */
    static void take(String loggerName, String message, String thread) {
        if (message == null || WATCHES.isEmpty() || isOwnLogger(loggerName) || isToolkitLine(message)) {
            return;
        }
        Line line = new Line(cut(message), thread == null ? "" : thread);
        for (Watch watch : WATCHES) {
            watch.offer(line);
        }
    }

    /** Whether a line comes from the toolkit's own logger, which a watch never sees. */
    static boolean isOwnLogger(String loggerName) {
        return ToolkitLog.LOGGER_NAME.equals(loggerName);
    }

    /**
     * Whether another logger's line carries the toolkit's prefix: a reply to a command, which a
     * dedicated server logs as it says it to the console and a client logs as chat ({@code [CHAT]
     * [DevToolkit] ...}). A wait whose text is in its own reply must not be answered by that reply.
     */
    static boolean isToolkitLine(String message) {
        return message.contains(TOOLKIT_PREFIX);
    }

    /** A line as it is matched and kept: at most {@link #MAX_LINE} characters. */
    public static String cut(String line) {
        if (line == null) {
            return "";
        }
        return line.length() <= MAX_LINE ? line : line.substring(0, MAX_LINE);
    }

    /** For tests: another place to add the appender, and no watch left from an earlier test. */
    static void useInstallerForTesting(Installer next) {
        synchronized (LOCK) {
            for (Watch watch : WATCHES) {
                end(watch);
            }
            installer = next == null ? new Log4jInstaller() : next;
        }
    }

    /**
     * The appender: hands each event's formatted message to {@link #take}. Built on log4j's own
     * base class through the constructor every version from Forge's to Cleanroom's has.
     */
    static final class Appender extends AbstractAppender {
        @SuppressWarnings("deprecation")
        Appender() {
            super(APPENDER_NAME, null, null, true);
        }

        @Override
        public void append(LogEvent event) {
            try {
                take(event.getLoggerName(),
                        event.getMessage() == null ? null : event.getMessage().getFormattedMessage(),
                        event.getThreadName());
            } catch (Throwable ignored) {
                // Never thrown into the logging system, and never logged from inside it.
            }
        }
    }

    /**
     * The game's logging: the root logger's configuration of the context the toolkit's own logger
     * writes into, at info, the level the log file takes.
     */
    private static final class Log4jInstaller implements Installer {
        @Override
        public Object install(Appender appender) {
            LoggerContext context = context();
            if (context == null) {
                return null;
            }
            appender.start();
            Configuration configuration = context.getConfiguration();
            LoggerConfig root = configuration.getRootLogger();
            root.addAppender(appender, Level.INFO, null);
            context.updateLoggers();
            return configuration;
        }

        @Override
        public Object current() {
            LoggerContext context = context();
            return context == null ? null : context.getConfiguration();
        }

        @Override
        public void uninstall(Appender appender, Object configuration) {
            // Taken out of the configuration it was added to, whether or not that is still in use,
            // so no configuration is left holding a stopped appender.
            if (configuration instanceof Configuration) {
                ((Configuration) configuration).getRootLogger().removeAppender(appender.getName());
            }
            LoggerContext context = context();
            if (context != null && context.getConfiguration() == configuration) {
                context.updateLoggers();
            }
            appender.stop();
        }

        /** The context of the toolkit's own logger, which is the one the game's lines go through. */
        private static LoggerContext context() {
            Object logger = LogManager.getLogger(ToolkitLog.LOGGER_NAME);
            if (!(logger instanceof org.apache.logging.log4j.core.Logger)) {
                return null;
            }
            return ((org.apache.logging.log4j.core.Logger) logger).getContext();
        }
    }
}
