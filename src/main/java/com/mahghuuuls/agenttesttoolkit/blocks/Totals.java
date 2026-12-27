package com.mahghuuuls.agenttesttoolkit.blocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Counts by kind, read out with the largest first; equal counts in the order they were met. Pure. */
final class Totals<K> {

    static final class Total<K> {
        final K key;
        final int order;
        long count;

        Total(K key, int order) {
            this.key = key;
            this.order = order;
        }
    }

    private final Map<K, Total<K>> totals;

    Totals() {
        this(new HashMap<K, Total<K>>());
    }

    private Totals(Map<K, Total<K>> totals) {
        this.totals = totals;
    }

    /** For block states: one object each, whose own hash reads all its properties at every call. */
    static <K> Totals<K> byObject() {
        return new Totals<K>(new IdentityHashMap<K, Total<K>>());
    }

    void add(K key, long count) {
        Total<K> total = totals.get(key);
        if (total == null) {
            total = new Total<K>(key, totals.size());
            totals.put(key, total);
        }
        total.count += count;
    }

    int size() {
        return totals.size();
    }

    List<Total<K>> mostFirst() {
        List<Total<K>> sorted = new ArrayList<Total<K>>(totals.values());
        Collections.sort(sorted, (a, b) -> a.count != b.count ? Long.compare(b.count, a.count)
                : Integer.compare(a.order, b.order));
        return sorted;
    }
}
