package com.mahghuuuls.agenttesttoolkit.inbox;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the reader of one request folder knows of the requests another program holds, which it can
 * neither take nor read yet: whether each was there before the folder was opened, and since when.
 */
public final class HeldRequests {

    /** The reason on the record of a request that is held for long. */
    public static final String REASON = "fileHeld";
    /** A scanner lets go within moments, so a request held longer than this is worth a record. */
    static final long SAY_AFTER_MILLIS = 10_000L;

    private final Set<String> leftovers = new HashSet<String>();
    /** Since when each is held; null once that was said. */
    private final Map<String, Long> since = new HashMap<String, Long>();

    /** The folder opens anew. */
    public synchronized void clear() {
        leftovers.clear();
        since.clear();
    }

    /** One from before the opening: it is refused when it can be taken, never run. */
    public synchronized void addLeftover(String id) {
        leftovers.add(id);
    }

    /** One taken now: whether it was there before the opening. */
    public synchronized boolean taken(String id) {
        since.remove(id);
        return leftovers.remove(id);
    }

    /** Forgets the ones no longer in the folder, so a new request may have the id of a removed one. */
    public synchronized void keepOnly(Collection<String> pending) {
        leftovers.retainAll(pending);
        since.keySet().retainAll(pending);
    }

    /** One could not be taken: true once, when it has been held for long and that should be said. */
    public synchronized boolean refused(String id, long nowMillis) {
        if (!since.containsKey(id)) {
            since.put(id, nowMillis);
            return false;
        }
        Long from = since.get(id);
        if (from == null || nowMillis - from < SAY_AFTER_MILLIS) {
            return false;
        }
        since.put(id, null);
        return true;
    }
}
