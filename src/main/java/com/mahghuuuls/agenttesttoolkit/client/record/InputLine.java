package com.mahghuuuls.agenttesttoolkit.client.record;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The input events of one client tick, and the text a recording writes of them. The game reads
 * all mouse events of a tick before its keys, so the two are put in order here by their times.
 * Which keys may be named is known only when the tick ends, since a key can open the screen that
 * takes the next ones; until then an event keeps its code and nothing is written. Pure.
 */
final class InputLine {

    static final String KNOWN = "known";
    static final String AMBIGUOUS = "ambiguous";
    /** The most events of one line; a join of mouse movements counts as one. */
    static final int MAX_EVENTS = 64;

    /** One event as the game read it. */
    private static final class Event {
        boolean keyboard;
        /** The key code; unused for the mouse. */
        int keyCode;
        boolean down;
        boolean inScreen;
        boolean own;
        long stamp;
        double millis;
        /** What it did, without the key's name for a key. */
        String text;
        /** The key's name, or the text after the mouse button; empty for none. */
        String name = "";
        String binding = "";
        boolean move;
        int dx;
        int dy;
        boolean hidden;
        /** A binding without a key, which only the toolkit can press. */
        boolean unbound;
    }

    /** What a tick's line says. */
    static final class Text {
        final String events;
        final String order;
        final int omitted;
        /** For each key event, in the order they were added, whether its key is named. */
        final boolean[] keyNamed;

        Text(String events, String order, int omitted, boolean[] keyNamed) {
            this.events = events;
            this.order = order;
            this.omitted = omitted;
            this.keyNamed = keyNamed;
        }
    }

    private final List<Event> mouse = new ArrayList<Event>();
    private final List<Event> keys = new ArrayList<Event>();
    private boolean screenSeen;

    private static Event event(long stamp, boolean own, double millis, boolean inScreen) {
        Event event = new Event();
        event.stamp = stamp;
        event.own = own;
        event.millis = millis;
        event.inScreen = inScreen;
        return event;
    }

    /**
     * A key went down or up.
     *
     * @param name     the key's name, written only when {@link KeyNaming} allows it
     * @param binding  the binding it belongs to, or empty; written only with the name
     * @param inScreen a screen took the event
     */
    void key(int keyCode, String name, boolean down, String binding, long stamp, boolean own, double millis,
             boolean inScreen) {
        Event event = event(stamp, own, millis, inScreen);
        event.keyboard = true;
        event.keyCode = keyCode;
        event.down = down;
        event.text = down ? "press" : "release";
        event.name = name;
        event.binding = binding;
        keys.add(event);
    }

    /** The toolkit pressed or let go a binding that has no key: written with the binding's name, which nobody typed. */
    void unboundKey(boolean down, String binding, long stamp, double millis, boolean inScreen) {
        Event event = event(stamp, true, millis, inScreen);
        event.unbound = true;
        event.down = down;
        event.text = (down ? "press " : "release ") + binding;
        keys.add(event);
    }

    /** The place of the key event added last among this tick's keys, from 0. */
    int lastKey() {
        return keys.size() - 1;
    }

    void button(int button, boolean down, String binding, long stamp, boolean own, double millis, boolean inScreen) {
        Event event = event(stamp, own, millis, inScreen);
        event.text = (down ? "press" : "release") + " mouse" + button;
        event.binding = binding;
        mouse.add(event);
    }

    void wheel(int amount, long stamp, boolean own, double millis, boolean inScreen) {
        Event event = event(stamp, own, millis, inScreen);
        event.text = "wheel " + amount;
        mouse.add(event);
    }

    void move(int dx, int dy, long stamp, boolean own, double millis, boolean inScreen) {
        Event event = event(stamp, own, millis, inScreen);
        event.move = true;
        event.dx = dx;
        event.dy = dy;
        mouse.add(event);
    }

    /**
     * A screen was open while the world's keys were still read: it may have taken some of them,
     * even when it is closed again at the tick's end.
     */
    void screenSeen() {
        screenSeen = true;
    }

    boolean isEmpty() {
        return mouse.isEmpty() && keys.isEmpty();
    }

    /**
     * The tick is over: its text, and this line is empty again for the next tick.
     *
     * @param beganWithScreen a screen was open when the tick began
     * @param endsWithScreen  a screen is open now
     */
    Text end(KeyNaming naming, boolean beganWithScreen, boolean endsWithScreen) {
        boolean opened = endsWithScreen || screenSeen;
        // Up to the press that opened a screen keys are named; what follows it may be text for that screen.
        boolean beforeScreen = !beganWithScreen;
        boolean[] keyNamed = new boolean[keys.size()];
        for (int i = 0; i < keyNamed.length; i++) {
            Event key = keys.get(i);
            if (key.unbound) {
                beforeScreen &= !key.down;
                continue;
            }
            boolean hidden = key.inScreen || (opened && !beforeScreen);
            beforeScreen &= !key.down;
            keyNamed[i] = naming.shows(key.keyCode, key.down, hidden);
            key.hidden = !keyNamed[i];
        }
        boolean twoClocks = false;
        boolean equalTimes = false;
        for (Event key : keys) {
            for (Event moved : mouse) {
                twoClocks |= key.own != moved.own;
                equalTimes |= key.own == moved.own && key.stamp == moved.stamp;
            }
        }
        List<Event> ordered = joined(twoClocks ? asRead() : byTime());
        StringBuilder out = new StringBuilder();
        int shown = Math.min(MAX_EVENTS, ordered.size());
        for (int i = 0; i < shown; i++) {
            out.append(i == 0 ? "" : "; ");
            describe(ordered.get(i), out);
        }
        Text text = new Text(out.toString(), twoClocks || equalTimes ? AMBIGUOUS : KNOWN, ordered.size() - shown,
                keyNamed);
        mouse.clear();
        keys.clear();
        screenSeen = false;
        return text;
    }

    /** The game's own order: the mouse's events, then the keys'. */
    private List<Event> asRead() {
        List<Event> out = new ArrayList<Event>(mouse);
        out.addAll(keys);
        return out;
    }

    /** Both queues' events by time, each queue in its own order, the mouse first at equal times. */
    private List<Event> byTime() {
        List<Event> out = new ArrayList<Event>(mouse.size() + keys.size());
        int k = 0;
        for (Event moved : mouse) {
            // By difference: a library's clock may start anywhere.
            while (k < keys.size() && keys.get(k).stamp - moved.stamp < 0) {
                out.add(keys.get(k++));
            }
            out.add(moved);
        }
        out.addAll(keys.subList(k, keys.size()));
        return out;
    }

    /** Movements with nothing between them become one, at the time of the last. */
    private static List<Event> joined(List<Event> events) {
        List<Event> out = new ArrayList<Event>(events.size());
        Event before = null;
        for (Event event : events) {
            if (event.move && before != null && before.move && before.own == event.own) {
                before.dx += event.dx;
                before.dy += event.dy;
                before.millis = event.millis;
                continue;
            }
            out.add(event);
            before = event;
        }
        return out;
    }

    private static void describe(Event event, StringBuilder out) {
        out.append(String.format(Locale.ROOT, "%.2f ", event.millis));
        if (event.own) {
            out.append("toolkit ");
        }
        if (event.move) {
            out.append("move ").append(event.dx).append(' ').append(event.dy);
            return;
        }
        out.append(event.text);
        if (event.keyboard) {
            out.append(' ').append(event.hidden ? KeyNaming.TYPED : event.name);
        }
        // In a screen a key does what the screen does with it, not what its binding says.
        if (!event.binding.isEmpty() && !event.inScreen && !event.hidden) {
            out.append(' ').append(event.binding);
        }
    }
}
