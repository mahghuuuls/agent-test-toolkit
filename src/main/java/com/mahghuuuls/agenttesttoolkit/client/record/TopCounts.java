package com.mahghuuuls.agenttesttoolkit.client.record;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Counts by name, written as the largest few and the sum of the rest. Pure. */
final class TopCounts {

    static final int LISTED = 8;

    private final Map<String, Integer> counts = new HashMap<String, Integer>();

    void add(String name) {
        Integer before = counts.get(name);
        counts.put(name, before == null ? 1 : before + 1);
    }

    boolean isEmpty() {
        return counts.isEmpty();
    }

    void clear() {
        counts.clear();
    }

    /** {@code name:count,...}, the largest first and equal counts by name, then {@code other:<sum>}. */
    String text() {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<Map.Entry<String, Integer>>(counts.entrySet());
        Collections.sort(sorted, (a, b) -> {
            int byCount = b.getValue().compareTo(a.getValue());
            return byCount != 0 ? byCount : a.getKey().compareTo(b.getKey());
        });
        StringBuilder out = new StringBuilder();
        int other = 0;
        for (int i = 0; i < sorted.size(); i++) {
            if (i >= LISTED) {
                other += sorted.get(i).getValue();
                continue;
            }
            out.append(i == 0 ? "" : ",").append(sorted.get(i).getKey()).append(':').append(sorted.get(i).getValue());
        }
        return other == 0 ? out.toString() : out.append(",other:").append(other).toString();
    }
}
