package com.mahghuuuls.agenttesttoolkit.client.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which slot or button of the open screen a step names, and whether the screen is the one the
 * step expects, from plain values read off the screen.
 *
 * <p>Pure: no game type, so every refusal and its order are unit-tested without a game. The
 * screen itself is read by {@link ScreenReader}; the click is made by {@link ScreenClicker}.
 */
public final class ScreenTargets {

    /** No screen is open. */
    public static final String REASON_NO_SCREEN = "noScreen";
    /** The open screen is not the class the step expected, nor a subclass of it. */
    public static final String REASON_SCREEN_CHANGED = "screenChanged";
    /** No slot of that number in the open container, it is switched off, or the screen has no slots. */
    public static final String REASON_NO_SLOT = "noSlot";
    /** No slot, or not so many, with the item the step names. */
    public static final String REASON_NO_ITEM = "itemNotFound";
    /** Several slots have the item and the step does not say which: the toolkit does not guess. */
    public static final String REASON_SEVERAL_SLOTS = "severalSlots";
    static final int MAX_LISTED_SLOTS = 16;
    /** No shown button with that id or label. */
    public static final String REASON_NO_BUTTON = "noButton";
    /** The button is there but disabled, so a click would do nothing. */
    public static final String REASON_BUTTON_DISABLED = "buttonDisabled";
    /** Two or more shown buttons have that id or label: the toolkit does not guess. */
    public static final String REASON_AMBIGUOUS_BUTTON = "ambiguousButton";
    /** Every corner of the screen is inside a listed button or slot: the pointer has nowhere to park. */
    public static final String REASON_NO_FREE_POINT = "noFreePoint";
    /** A slot is this many GUI units square, as the game draws and finds it. */
    static final int SLOT_SIZE = 16;

    private ScreenTargets() {
    }

    /** One button as read off the screen: its label with formatting codes removed. */
    public static final class Button {
        public final int id;
        public final String label;
        public final int x;
        public final int y;
        public final int width;
        public final int height;
        public final boolean enabled;
        public final boolean visible;

        public Button(int id, String label, int x, int y, int width, int height, boolean enabled, boolean visible) {
            this.id = id;
            this.label = label == null ? "" : label;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.enabled = enabled;
            this.visible = visible;
        }

        /** The point a click on it is made at: its centre, in the screen's GUI units. */
        public int centreX() {
            return x + width / 2;
        }

        public int centreY() {
            return y + height / 2;
        }
    }

    /** One container slot as read off the screen; {@code x} and {@code y} are its top left corner on the screen. */
    public static final class SlotView {
        /** The container's slot number, the one a click names. */
        public final int number;
        /** The slot's index in its own inventory. */
        public final int index;
        public final int x;
        public final int y;
        /** The item's id, or {@code empty}. */
        public final String item;
        public final int count;
        public final boolean enabled;
        public final int damage;
        /** One of the player's own slots, not the container's. */
        public final boolean player;

        public SlotView(int number, int index, int x, int y, String item, int count, boolean enabled) {
            this(number, index, x, y, item, count, enabled, 0, false);
        }

        public SlotView(int number, int index, int x, int y, String item, int count, boolean enabled, int damage,
                        boolean player) {
            this.number = number;
            this.index = index;
            this.x = x;
            this.y = y;
            this.item = item;
            this.count = count;
            this.enabled = enabled;
            this.damage = damage;
            this.player = player;
        }

        /** The slot's centre, where the game looks for the slot under the mouse; slots are 16 units square. */
        public int centreX() {
            return x + 8;
        }

        public int centreY() {
            return y + 8;
        }

        public boolean isEmpty() {
            return count <= 0 || "empty".equals(item);
        }
    }

    /** What a lookup found: the one target, or the reason there is none. */
    public static final class Pick<T> {
        public final T found;
        public final String refusal;

        private Pick(T found, String refusal) {
            this.found = found;
            this.refusal = refusal;
        }

        static <T> Pick<T> of(T found) {
            return new Pick<T>(found, null);
        }

        public static <T> Pick<T> refused(String reason) {
            return new Pick<T>(null, reason);
        }
    }

    /**
     * The refusal of a step on the screen whose class and superclasses are {@code hierarchy}
     * (most specific first; empty or null for no screen): {@code noScreen} with none open, then
     * {@code screenChanged} when {@code expect} is given and names none of them. Null when the
     * step may go on. A superclass counts, so a step can expect a mod's base screen.
     */
    public static String screenRefusal(List<String> hierarchy, String expect) {
        if (hierarchy == null || hierarchy.isEmpty()) {
            return REASON_NO_SCREEN;
        }
        if (expect != null && !expect.isEmpty() && !hierarchy.contains(expect)) {
            return REASON_SCREEN_CHANGED;
        }
        return null;
    }

    /** Where a screen wait stands after one look at the open screen. */
    public enum WaitState {
        /** A matching screen is open: the wait is done. */
        MATCHED,
        /** Not yet, and ticks are left. */
        WAITING,
        /** No matching screen came within the wait's ticks. */
        TIMED_OUT
    }

    /**
     * A screen wait's state: matched when the open screen (class and superclasses, most specific
     * first; empty or null for none) is the expected class or a subclass of it, by the rule of
     * {@code expect=} ({@link #screenRefusal}), or is any screen when none is expected; else timed
     * out once the ticks waited reach the wait's ticks; else waiting. A match on the last tick
     * still counts.
     *
     * @param waited the client ticks since the wait was taken, 0 when it is taken
     */
    public static WaitState screenWait(List<String> hierarchy, String expect, int waited, int ticks) {
        if (screenRefusal(hierarchy, expect) == null) {
            return WaitState.MATCHED;
        }
        return waited >= ticks ? WaitState.TIMED_OUT : WaitState.WAITING;
    }

    /**
     * What a button lookup found: the shown button to click or the refusal, as {@link Pick}
     * gives it, and beside it what matched of any visibility, so a {@code noButton} refusal can
     * say whether a button by that id or label is there at all.
     */
    public static final class ButtonPick {
        /** The one shown, enabled button that matched; null when refused. */
        public final Button found;
        public final String refusal;
        /** The first button that matched, shown or hidden, in the screen's order; null for none. */
        public final Button firstMatch;
        /** How many buttons matched, shown or hidden. */
        public final int matches;

        private ButtonPick(Button found, String refusal, Button firstMatch, int matches) {
            this.found = found;
            this.refusal = refusal;
            this.firstMatch = firstMatch;
            this.matches = matches;
        }

        /**
         * The button's state for a {@code noButton} refusal: {@code present}, and when a button
         * matched, {@code visible} and {@code enabled} of the first match and {@code matches}.
         * Empty for any other outcome, whose reason already says what was found.
         */
        public java.util.Map<String, String> refusalState() {
            java.util.Map<String, String> state = new java.util.LinkedHashMap<String, String>();
            if (!REASON_NO_BUTTON.equals(refusal)) {
                return state;
            }
            state.put("present", String.valueOf(firstMatch != null));
            if (firstMatch != null) {
                state.put("visible", String.valueOf(firstMatch.visible));
                state.put("enabled", String.valueOf(firstMatch.enabled));
                state.put("matches", String.valueOf(matches));
            }
            return state;
        }
    }

    /**
     * A button by id (when {@code label} is empty) or by its exact label. Only shown buttons
     * count for the click, since a hidden one cannot be clicked; of those, more than one match is
     * {@code ambiguousButton}, none {@code noButton}, and a disabled one {@code buttonDisabled}.
     * The first match of any visibility and the count of all matches come beside it.
     */
    public static ButtonPick button(List<Button> buttons, int id, String label) {
        boolean byLabel = label != null && !label.isEmpty();
        List<Button> matching = new ArrayList<Button>();
        Button first = null;
        int all = 0;
        for (Button button : buttons) {
            if (!(byLabel ? label.equals(button.label) : button.id == id)) {
                continue;
            }
            all++;
            if (first == null) {
                first = button;
            }
            if (button.visible) {
                matching.add(button);
            }
        }
        if (matching.isEmpty()) {
            return new ButtonPick(null, REASON_NO_BUTTON, first, all);
        }
        if (matching.size() > 1) {
            return new ButtonPick(null, REASON_AMBIGUOUS_BUTTON, first, all);
        }
        Button one = matching.get(0);
        return one.enabled ? new ButtonPick(one, null, first, all)
                : new ButtonPick(null, REASON_BUTTON_DISABLED, first, all);
    }

    /**
     * The point the pointer parks at: the first corner of the screen, top left, top right, bottom
     * left, bottom right, that is inside no shown button and no slot, so nothing there draws a
     * tooltip or a highlight. Null when every corner is covered.
     *
     * @return the corner's {@code x} and {@code y} in the screen's GUI units
     */
    public static int[] freeCorner(int width, int height, List<Button> buttons, List<SlotView> slots) {
        if (width <= 0 || height <= 0) {
            return null;
        }
        int[][] corners = {{0, 0}, {width - 1, 0}, {0, height - 1}, {width - 1, height - 1}};
        for (int[] corner : corners) {
            if (!covered(corner[0], corner[1], buttons, slots)) {
                return corner;
            }
        }
        return null;
    }

    private static boolean covered(int x, int y, List<Button> buttons, List<SlotView> slots) {
        for (Button button : buttons) {
            if (button.visible && inside(x, y, button.x, button.y, button.width, button.height)) {
                return true;
            }
        }
        for (SlotView slot : slots) {
            // The game finds a slot under the mouse one unit beyond each of its edges.
            if (inside(x, y, slot.x - 1, slot.y - 1, SLOT_SIZE + 2, SLOT_SIZE + 2)) {
                return true;
            }
        }
        return false;
    }

    /** Inside a box from its top left corner, as the game tests a button under the mouse: the far edges excluded. */
    private static boolean inside(int x, int y, int left, int top, int width, int height) {
        return x >= left && y >= top && x < left + width && y < top + height;
    }

    /**
     * A container slot by its number. A switched-off slot is not under any point of the screen
     * for the game, so it counts as missing.
     */
    public static Pick<SlotView> slot(List<SlotView> slots, int number) {
        for (SlotView slot : slots) {
            if (slot.number == number) {
                return slot.enabled ? Pick.of(slot) : Pick.<SlotView>refused(REASON_NO_SLOT);
            }
        }
        return Pick.refused(REASON_NO_SLOT);
    }

    /**
     * The numbers slots are named by: their own, or their places in the container when two have the same.
     * The creative inventory's own tab gives every slot the number 0.
     */
    static int[] slotNumbers(int[] own) {
        Set<Integer> seen = new HashSet<Integer>();
        for (int number : own) {
            if (!seen.add(number)) {
                int[] places = new int[own.length];
                for (int i = 0; i < places.length; i++) {
                    places[i] = i;
                }
                return places;
            }
        }
        return own;
    }

    /** What a lookup by item found: the one slot, or why not and the slots that have the item. */
    public static final class ItemPick {
        public final SlotView found;
        public final String refusal;
        private final List<SlotView> matches;

        private ItemPick(SlotView found, String refusal, List<SlotView> matches) {
            this.found = found;
            this.refusal = refusal;
            this.matches = matches;
        }

        /** For a refusal's record: how many slots have the item, and the first of their numbers. */
        public Map<String, String> refusalState() {
            Map<String, String> state = new LinkedHashMap<String, String>();
            if (refusal == null || REASON_NO_SLOT.equals(refusal)) {
                return state;
            }
            state.put("matches", String.valueOf(matches.size()));
            if (!matches.isEmpty()) {
                StringBuilder numbers = new StringBuilder("slots:");
                for (int i = 0; i < matches.size() && i < MAX_LISTED_SLOTS; i++) {
                    numbers.append(i == 0 ? "" : ",").append(matches.get(i).number);
                }
                state.put("detail", numbers.toString());
            }
            return state;
        }
    }

    /**
     * The slot with an item, in the container's order; switched-off slots do not count.
     *
     * @param damage -1 for any
     * @param where  {@code container} or {@code player} to look only there; empty for all slots
     * @param nth    which one, from 1; 0 when there may be only one
     */
    public static ItemPick slotWith(List<SlotView> slots, String item, int damage, String where, int nth) {
        List<SlotView> matches = new ArrayList<SlotView>();
        for (SlotView slot : slots) {
            if (slot.enabled && !slot.isEmpty() && slot.item.equals(item) && (damage < 0 || slot.damage == damage)
                    && (where.isEmpty() || slot.player == "player".equals(where))) {
                matches.add(slot);
            }
        }
        if (slots.isEmpty()) {
            return new ItemPick(null, REASON_NO_SLOT, matches);
        }
        if (matches.isEmpty() || nth > matches.size()) {
            return new ItemPick(null, REASON_NO_ITEM, matches);
        }
        if (nth == 0 && matches.size() > 1) {
            return new ItemPick(null, REASON_SEVERAL_SLOTS, matches);
        }
        return new ItemPick(matches.get(Math.max(nth, 1) - 1), null, matches);
    }
}
