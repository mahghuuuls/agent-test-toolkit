package com.mahghuuuls.agenttesttoolkit.wait;

import com.mahghuuuls.agenttesttoolkit.bundle.WaitCondition;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Waits until the server writes a toolkit record of one type whose named fields have exactly the
 * given values, from the moment the wait starts.
 *
 * <p>Told about every record by {@link ToolkitLog}'s record listeners, on whatever thread wrote
 * it, and keeps only the first match, which the poll reads on the server thread. Only the
 * server's records count: in single player the client writes its records through the same
 * writer, and a record with {@code side=CLIENT} is left out, so a wait means the same in single
 * player as on a dedicated server. The comparison is plain text equality of each named field's
 * value as the record holds it; a field the record does not have does not match.
 */
public final class RecordWait implements WaitCondition {

    public static final String KIND = "record";
    /** A field name as records write them: camelCase letters and digits. */
    private static final Pattern FIELD_NAME = Pattern.compile("[a-z][A-Za-z0-9]*");

    /** The record that answered the wait: its type and the tick it names. */
    private static final class Match {
        final String type;
        /** The record's own {@code worldTick}; -1 when it has none. */
        final long worldTick;

        Match(String type, long worldTick) {
            this.type = type;
            this.worldTick = worldTick;
        }
    }

    private final EventType type;
    private final Map<String, String> fields;
    private final LongSupplier serverTick;
    private final AtomicReference<Match> match = new AtomicReference<Match>();
    private final ToolkitLog.RecordListener listener = new ToolkitLog.RecordListener() {
        @Override
        public void onRecord(LogRecord record) {
            if (match.get() == null && matches(type, fields, record)) {
                match.compareAndSet(null, new Match(record.getEventType().name(), tickOf(record)));
            }
        }
    };
    /** The tick a record without its own {@code worldTick} was seen at, read once on the server thread. */
    private long seenTick = -1L;
    private boolean listening;

    private RecordWait(EventType type, Map<String, String> fields, LongSupplier serverTick) {
        this.type = type;
        this.fields = Collections.unmodifiableMap(fields);
        this.serverTick = serverTick;
    }

    /** Reads the words {@link #start} takes, and throws as it does, without listening. */
    public static void check(String typeName, List<String> pairs) {
        parseType(typeName);
        parseFields(pairs);
    }

    /**
     * A wait for a record of this type with these {@code field=value} words, listening from now on.
     *
     * @param serverTick the server's tick, for a matched record that names none of its own
     * @throws IllegalArgumentException with a message a person can act on, for an unknown type or a
     *                                  word that is not {@code field=value}
     */
    public static RecordWait start(String typeName, List<String> pairs, LongSupplier serverTick) {
        RecordWait wait = new RecordWait(parseType(typeName), parseFields(pairs), serverTick);
        ToolkitLog.addRecordListener(wait.listener);
        wait.listening = true;
        return wait;
    }

    /** The record type of this name, as the log writes it. */
    static EventType parseType(String name) {
        try {
            return EventType.valueOf(name);
        } catch (IllegalArgumentException | NullPointerException unknown) {
            throw new IllegalArgumentException("No record type " + name
                    + "; a type is written as in the log, such as SCREENSHOT.");
        }
    }

    /** The {@code field=value} words in order; a field named twice, or a word without both halves, is refused. */
    static Map<String, String> parseFields(List<String> pairs) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            String name = eq <= 0 ? "" : pair.substring(0, eq);
            String value = eq <= 0 ? "" : pair.substring(eq + 1);
            if (!FIELD_NAME.matcher(name).matches() || value.isEmpty() || out.containsKey(name)) {
                throw new IllegalArgumentException("'" + pair + "' is not a field=value word naming a field once,"
                        + " such as action=saved.");
            }
            out.put(name, value);
        }
        return out;
    }

    /** Whether a record answers a wait: its type, not the client's, and every named field equal. */
    static boolean matches(EventType type, Map<String, String> fields, LogRecord record) {
        if (record.getEventType() != type) {
            return false;
        }
        Map<String, String> written = record.getFields();
        if (RecordContext.CLIENT.equals(written.get("side"))) {
            return false;
        }
        for (Map.Entry<String, String> field : fields.entrySet()) {
            if (!field.getValue().equals(written.get(field.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static long tickOf(LogRecord record) {
        String tick = record.getFields().get("worldTick");
        if (tick == null) {
            return -1L;
        }
        try {
            return Long.parseLong(tick);
        } catch (NumberFormatException unreadable) {
            return -1L;
        }
    }

    /** What the wait is for, as the step wrote it: the type, then the field words. */
    public String waitedFor() {
        StringBuilder out = new StringBuilder(type.name());
        for (Map.Entry<String, String> field : fields.entrySet()) {
            out.append(' ').append(field.getKey()).append('=').append(field.getValue());
        }
        return out.toString();
    }

    @Override
    public Poll poll(int elapsedTicks) {
        Match found = match.get();
        if (found == null) {
            return Poll.pending();
        }
        if (found.worldTick < 0 && seenTick < 0 && serverTick != null) {
            seenTick = serverTick.getAsLong();
        }
        return Poll.satisfied();
    }

    @Override
    public String kind() {
        return KIND;
    }

    /** A record a mod writes as the world changes is what this waits for, so the world's ticks matter. */
    @Override
    public boolean dependsOnWorldTime() {
        return true;
    }

    /** Stops listening, however the wait ended. */
    @Override
    public void ended() {
        if (listening) {
            listening = false;
            ToolkitLog.removeRecordListener(listener);
        }
    }

    @Override
    public String subject() {
        return "waitedFor=" + waitedFor();
    }

    @Override
    public void describe(LogRecord record) {
        record.add("waitedFor", waitedFor());
        Match found = match.get();
        if (found != null) {
            record.add("matchedType", found.type);
            long tick = found.worldTick >= 0 ? found.worldTick : seenTick;
            if (tick >= 0) {
                record.add("matchedTick", tick);
            }
        }
    }
}
