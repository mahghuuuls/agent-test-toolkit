package com.mahghuuuls.agenttesttoolkit.logging;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The single writer for every toolkit record.
 *
 * <p>No other class in this project may call a logger directly. Routing everything through one
 * place is what makes the field format and the closed set of event types enforceable rather
 * than merely documented. Format consistency is a functional requirement here, not a style
 * preference, because an agent parses the output.
 *
 * <p>Records go to the normal Forge logging system so they land in {@code latest.log}
 * alongside Forge output and target mod output. The toolkit deliberately does not create a
 * log file of its own: the combined context is the point.
 */
public final class ToolkitLog {

    /** The logger every record goes to; the log line tap leaves its lines out. */
    public static final String LOGGER_NAME = "DevToolkit";

    private static final Logger LOGGER = LogManager.getLogger(LOGGER_NAME);

    /**
     * When non-null, rendered records are captured here instead of being logged.
     *
     * <p>Exists because record <i>content</i> was previously untestable. Every component built
     * its record privately and handed it straight to a static logger, so a full green suite
     * could still miss a required field going absent. That is not hypothetical: independent
     * review found {@code side} missing from two event types while 33 tests passed, precisely
     * because nothing could observe a rendered record.
     */
    private static List<String> captureSink;

    /**
     * Receives every record as it is written, beside the log.
     *
     * <p>Set by the bundle scheduler for the span of one execution's advance and cleared
     * after, so a result file sees exactly the records its own bundle produced. Volatile
     * because the scheduler and the writer are one thread, but the field must never hold a
     * stale tap across the thread handoff a new integrated server introduces.
     */
    public interface Tap {
        void accept(LogRecord record);
    }

    private static volatile Tap tap;
    /**
     * The thread that set the tap. In single player the client thread writes records too (a
     * screenshot, the client defaults); those must not land in a bundle's result file only
     * because the server thread happened to be advancing that bundle at the same moment.
     */
    private static volatile Thread tapThread;

    /** Makes this tap see every record this thread writes until cleared. Null clears. */
    public static void setTap(Tap next) {
        tapThread = next == null ? null : Thread.currentThread();
        tap = next;
    }

    public static Tap getTap() {
        return tap;
    }

    /**
     * Told about every record after it is written, on the thread that wrote it, whatever that is.
     *
     * <p>Unlike the tap, which belongs to one bundle's advance, a listener sees every record, so a
     * bundle can wait for a record that another subsystem or another player's step writes. A
     * listener must be cheap and must not write a record itself.
     */
    public interface RecordListener {
        void onRecord(LogRecord record);
    }

    /** Copy on write: listeners come and go with waits, while every record reads the list. */
    private static final List<RecordListener> LISTENERS = new CopyOnWriteArrayList<RecordListener>();

    /** Adds a listener told about every record written from now on. */
    public static void addRecordListener(RecordListener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    /** Removes a listener; one never added, or already removed, is ignored. */
    public static void removeRecordListener(RecordListener listener) {
        LISTENERS.remove(listener);
    }

    private ToolkitLog() {
    }

    /**
     * Writes a completed record.
     */
    public static void write(LogRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("record must not be null");
        }
        String rendered = record.render();
        Tap current = tap;
        if (current != null && Thread.currentThread() == tapThread) {
            current.accept(record);
        }
        if (captureSink != null) {
            captureSink.add(rendered);
        } else {
            LOGGER.info(rendered);
        }
        for (RecordListener listener : LISTENERS) {
            try {
                listener.onRecord(record);
            } catch (RuntimeException ignored) {
                // Contained and not logged: a record about a failing listener would be told to the
                // same listener, and one broken wait must not keep a record from the others.
            }
        }
    }

    /**
     * Writes an error record. Errors are never silently swallowed, and they carry enough
     * context to identify the cause.
     *
     * @param message a short human and machine readable description
     * @param detail  optional additional context, omitted when absent
     */
    public static void error(String message, String detail) {
        write(errorRecord(message, detail));
    }

    /**
     * An {@code ERROR} record not yet written, for a caller that adds fields of its own: {@code side}
     * first, where every record has it, then the message and the detail. The side is the calling
     * thread's, because an error has no world or sender to ask.
     */
    public static LogRecord errorRecord(String message, String detail) {
        return LogRecord.of(EventType.ERROR)
                .add("side", RecordContext.currentThreadSide())
                .add("message", message)
                .add("detail", detail);
    }

    public static void error(String message) {
        error(message, null);
    }

    /**
     * Begins capturing rendered records instead of logging them. Tests only.
     */
    public static void startCaptureForTesting() {
        captureSink = new ArrayList<String>();
    }

    /**
     * @return the records captured since {@link #startCaptureForTesting()}, in order.
     */
    public static List<String> capturedForTesting() {
        return captureSink == null ? Collections.<String>emptyList() : new ArrayList<String>(captureSink);
    }

    /**
     * Stops capturing and restores normal logging. Tests only.
     */
    public static void stopCaptureForTesting() {
        captureSink = null;
    }
}
