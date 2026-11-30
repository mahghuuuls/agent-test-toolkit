package com.mahghuuuls.agenttesttoolkit.client.screen;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiListExtended;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Where the focused vanilla text field is found for {@code fieldText}: in the screen's own fields,
 * in a widget, in a list entry as a config screen keeps it, down to the walk's depth and no
 * further, and never in another screen the open one remembers.
 */
class FocusedFieldTextTest {

    /**
     * A field with its text and focus set as a click sets them; the focus written directly, since
     * {@code setFocused} also tells the game's open screen, which a test has none of.
     */
    private static GuiTextField field(String text, boolean focused) {
        GuiTextField field = new GuiTextField(0, null, 0, 0, 100, 20);
        field.setText(text);
        try {
            java.lang.reflect.Field focus = GuiTextField.class.getDeclaredField("isFocused");
            focus.setAccessible(true);
            focus.setBoolean(field, focused);
        } catch (ReflectiveOperationException unexpected) {
            throw new IllegalStateException(unexpected);
        }
        return field;
    }

    /** A widget holding the next one down, or a field at the bottom. */
    private static final class Holder extends Gui {
        private final Object inside;

        Holder(Object inside) {
            this.inside = inside;
        }
    }

    /** A list entry as a config screen's entries are, keeping its field privately. */
    private static final class Entry implements GuiListExtended.IGuiListEntry {
        private final GuiTextField textFieldValue;

        Entry(GuiTextField field) {
            this.textFieldValue = field;
        }

        @Override
        public void updatePosition(int slotIndex, int x, int y, float partialTicks) {
        }

        @Override
        public void drawEntry(int slotIndex, int x, int y, int listWidth, int slotHeight, int mouseX, int mouseY,
                              boolean isSelected, float partialTicks) {
        }

        @Override
        public boolean mousePressed(int slotIndex, int mouseX, int mouseY, int mouseEvent, int relativeX, int relativeY) {
            return false;
        }

        @Override
        public void mouseReleased(int slotIndex, int x, int y, int mouseEvent, int relativeX, int relativeY) {
        }
    }

    private static final class Screen extends GuiScreen {
        private final Object held;
        private final GuiScreen parentScreen;

        Screen(Object held, GuiScreen parentScreen) {
            this.held = held;
            this.parentScreen = parentScreen;
        }
    }

    /** A field nested this many widgets below the screen. */
    private static Object nested(int widgets, GuiTextField field) {
        Object inside = field;
        for (int i = 0; i < widgets; i++) {
            inside = new Holder(inside);
        }
        return inside;
    }

    @Test
    @DisplayName("the screen's own focused field, the first focused one, not an unfocused one")
    void ownField() {
        assertEquals("chat line", ScreenReader.focusedFieldText(new Screen(field("chat line", true), null)));
        assertNull(ScreenReader.focusedFieldText(new Screen(field("idle", false), null)));
        List<GuiTextField> two = new ArrayList<GuiTextField>();
        two.add(field("first", false));
        two.add(field("second", true));
        assertEquals("second", ScreenReader.focusedFieldText(new Screen(two, null)), "in a list of fields");
        assertNull(ScreenReader.focusedFieldText(null));
    }

    @Test
    @DisplayName("a field in a list entry, as a config screen keeps it")
    void configEntry() {
        List<Entry> entries = new ArrayList<Entry>();
        entries.add(new Entry(field("3", false)));
        entries.add(new Entry(field("9", true)));
        assertEquals("9", ScreenReader.focusedFieldText(new Screen(new Holder(entries), null)));
    }

    @Test
    @DisplayName("found down to the walk's depth and not one widget below it")
    void depthBound() {
        assertEquals("deep", ScreenReader.focusedFieldText(new Screen(nested(ScreenReader.MAX_FIELD_DEPTH, field("deep", true)), null)));
        assertNull(ScreenReader.focusedFieldText(
                new Screen(nested(ScreenReader.MAX_FIELD_DEPTH + 1, field("too deep", true)), null)));
    }

    @Test
    @DisplayName("another screen the open one remembers is never entered")
    void otherScreen() {
        Screen parent = new Screen(field("parent's", true), null);
        assertNull(ScreenReader.focusedFieldText(new Screen(field("own", false), parent)));
    }
}
