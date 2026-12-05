package com.mahghuuuls.agenttesttoolkit.observe;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where entities seen leaving for another dimension were when they left, by UUID, while their
 * removal from the old world is awaited.
 *
 * <p>A dimension trip moves the old entity to its arrival coordinates before the old world
 * removes it, so at the removal its position is the arrival's. The departure is read when the
 * trip starts and kept here, and the removal record and its filter use it.
 *
 * <p>Each departure is used by its removal and then forgotten. The oldest is dropped when the
 * memory is full, so a departure whose removal never comes cannot grow it. Plain values only,
 * so its rule is tested without the game.
 */
public final class TravelMemory {

    /** Where an entity was when it left: its dimension and position. */
    public static final class Departure {
        private final int dimension;
        private final double x;
        private final double y;
        private final double z;

        Departure(int dimension, double x, double y, double z) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int getDimension() {
            return dimension;
        }

        public double getX() {
            return x;
        }

        public double getY() {
            return y;
        }

        public double getZ() {
            return z;
        }
    }

    private final int capacity;
    private final Map<String, Departure> departures;

    /** @param capacity how many departures are remembered at most; the oldest goes first */
    public TravelMemory(final int capacity) {
        this.capacity = capacity;
        this.departures = new LinkedHashMap<String, Departure>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Departure> eldest) {
                return size() > TravelMemory.this.capacity;
            }
        };
    }

    /** Remembers that {@code uuid} left {@code dimension} from this position. */
    public void departed(String uuid, int dimension, double x, double y, double z) {
        departures.put(uuid, new Departure(dimension, x, y, z));
    }

    /** The departure of {@code uuid}, forgotten by this call, or null when none is remembered. */
    public Departure take(String uuid) {
        return departures.isEmpty() ? null : departures.remove(uuid);
    }

    /** How many departures are remembered. */
    public int size() {
        return departures.size();
    }
}
