package com.mahghuuuls.agenttesttoolkit.client.screen;

import com.mahghuuuls.agenttesttoolkit.net.ClientActionReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which slot or button a screen step names, and the refusals when it names none or the wrong screen. */
class ScreenTargetsTest {

    private static final List<String> CHEST = Arrays.asList("net.minecraft.client.gui.inventory.GuiChest",
            "net.minecraft.client.gui.inventory.GuiContainer", "net.minecraft.client.gui.GuiScreen",
            "net.minecraft.client.gui.Gui");

    private static ScreenTargets.Button button(int id, String label, boolean enabled, boolean visible) {
        return new ScreenTargets.Button(id, label, 10, 20, 200, 20, enabled, visible);
    }

    @Test
    @DisplayName("no screen is noScreen; expect matches the class or a superclass, else screenChanged")
    void screen() {
        assertEquals(ScreenTargets.REASON_NO_SCREEN, ScreenTargets.screenRefusal(Collections.<String>emptyList(), ""));
        assertEquals(ScreenTargets.REASON_NO_SCREEN, ScreenTargets.screenRefusal(null, "x.Y"));
        assertNull(ScreenTargets.screenRefusal(CHEST, ""));
        assertNull(ScreenTargets.screenRefusal(CHEST, "net.minecraft.client.gui.inventory.GuiChest"));
        assertNull(ScreenTargets.screenRefusal(CHEST, "net.minecraft.client.gui.inventory.GuiContainer"), "a superclass");
        assertEquals(ScreenTargets.REASON_SCREEN_CHANGED,
                ScreenTargets.screenRefusal(CHEST, "net.minecraft.client.gui.GuiScreenBook"));
        assertEquals(ScreenTargets.REASON_SCREEN_CHANGED, ScreenTargets.screenRefusal(CHEST, "GuiChest"),
                "the full name, not the simple one");
    }

    @Test
    @DisplayName("a button by id or exact label: only shown buttons count; two are ambiguous; a disabled one is refused")
    void buttons() {
        ScreenTargets.Button done = button(0, "Done", true, true);
        ScreenTargets.Button options = button(1, "Options...", true, true);
        ScreenTargets.Button hidden = button(2, "Hidden", true, false);
        ScreenTargets.Button off = button(3, "Off", false, true);
        List<ScreenTargets.Button> all = Arrays.asList(done, options, hidden, off);
        assertSame(done, ScreenTargets.button(all, 0, "").found);
        assertSame(options, ScreenTargets.button(all, 99, "Options...").found, "the label wins over the id");
        assertEquals(ScreenTargets.REASON_NO_BUTTON, ScreenTargets.button(all, 7, "").refusal);
        assertEquals(ScreenTargets.REASON_NO_BUTTON, ScreenTargets.button(all, 0, "done").refusal, "exact, case included");
        assertEquals(ScreenTargets.REASON_NO_BUTTON, ScreenTargets.button(all, 0, "Options").refusal, "not a prefix");
        assertEquals(ScreenTargets.REASON_NO_BUTTON, ScreenTargets.button(all, 2, "").refusal, "a hidden button");
        assertEquals(ScreenTargets.REASON_BUTTON_DISABLED, ScreenTargets.button(all, 3, "").refusal);
        assertEquals(ScreenTargets.REASON_BUTTON_DISABLED, ScreenTargets.button(all, 0, "Off").refusal);

        List<ScreenTargets.Button> twice = Arrays.asList(done, button(0, "Done", true, true));
        assertEquals(ScreenTargets.REASON_AMBIGUOUS_BUTTON, ScreenTargets.button(twice, 0, "").refusal);
        assertEquals(ScreenTargets.REASON_AMBIGUOUS_BUTTON, ScreenTargets.button(twice, 5, "Done").refusal);
        List<ScreenTargets.Button> oneShown = Arrays.asList(done, button(0, "Done", true, false));
        assertSame(done, ScreenTargets.button(oneShown, 0, "").found, "a hidden twin does not make it ambiguous");
        assertEquals(ScreenTargets.REASON_NO_BUTTON,
                ScreenTargets.button(Collections.<ScreenTargets.Button>emptyList(), 0, "").refusal);
    }

    private static Map<String, String> state(String... pairs) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put(pairs[i], pairs[i + 1]);
        }
        return out;
    }

    @Test
    @DisplayName("noButton keeps its reason and says whether a button is there: present, and the first match's visible, enabled and the match count")
    void noButtonState() {
        ScreenTargets.Button hidden15 = button(15, "Craft", true, false);
        ScreenTargets.Button done = button(0, "Done", true, true);
        List<ScreenTargets.Button> screen = Arrays.asList(done, hidden15);

        ScreenTargets.ButtonPick hidden = ScreenTargets.button(screen, 15, "");
        assertEquals(ScreenTargets.REASON_NO_BUTTON, hidden.refusal, "the reason stays noButton");
        assertNull(hidden.found);
        assertSame(hidden15, hidden.firstMatch);
        assertEquals(state("present", "true", "visible", "false", "enabled", "true", "matches", "1"),
                hidden.refusalState());

        ScreenTargets.ButtonPick missing = ScreenTargets.button(screen, 99, "");
        assertEquals(ScreenTargets.REASON_NO_BUTTON, missing.refusal);
        assertEquals(state("present", "false"), missing.refusalState(), "nothing more when nothing matched");

        ScreenTargets.ButtonPick byLabel = ScreenTargets.button(Arrays.asList(done, button(7, "Craft", false, false),
                hidden15), 0, "Craft");
        assertEquals(state("present", "true", "visible", "false", "enabled", "false", "matches", "2"),
                byLabel.refusalState(), "by label: the first match in the screen's order, and both counted");
    }

    @Test
    @DisplayName("a visible disabled button keeps buttonDisabled with no state; a hidden twin before a shown match is counted, not clicked")
    void otherOutcomesCarryNoState() {
        ScreenTargets.Button off = button(3, "Off", false, true);
        ScreenTargets.ButtonPick disabled = ScreenTargets.button(Arrays.asList(off), 3, "");
        assertEquals(ScreenTargets.REASON_BUTTON_DISABLED, disabled.refusal);
        assertTrue(disabled.refusalState().isEmpty());

        ScreenTargets.Button hiddenTwin = button(0, "Done", true, false);
        ScreenTargets.Button shown = button(0, "Done", true, true);
        ScreenTargets.ButtonPick found = ScreenTargets.button(Arrays.asList(hiddenTwin, shown), 0, "");
        assertSame(shown, found.found, "the shown one is clicked");
        assertSame(hiddenTwin, found.firstMatch);
        assertEquals(2, found.matches);
        assertTrue(found.refusalState().isEmpty(), "a click that goes ahead carries no refusal state");

        ScreenTargets.ButtonPick ambiguous = ScreenTargets.button(Arrays.asList(shown, button(0, "Done", true, true)),
                0, "");
        assertEquals(ScreenTargets.REASON_AMBIGUOUS_BUTTON, ambiguous.refusal);
        assertTrue(ambiguous.refusalState().isEmpty());
    }

    @Test
    @DisplayName("the button state goes to a 1.13.0 server and is left out for an older one")
    void stateOnlyToNewServers() {
        Map<String, String> fields = state("target", "button", "button", "15");
        fields.putAll(ScreenTargets.button(Arrays.asList(button(15, "Craft", true, false)), 15, "").refusalState());
        assertEquals(fields, ClientActionReport.fieldsFor("1.13.0", fields));
        assertEquals(state("target", "button", "button", "15"), ClientActionReport.fieldsFor("1.12.0", fields));
        assertEquals(state("target", "button", "button", "15"), ClientActionReport.fieldsFor(null, fields));
    }

    @Test
    @DisplayName("a button is clicked at its centre")
    void buttonCentre() {
        ScreenTargets.Button b = new ScreenTargets.Button(4, "Mods", 100, 48, 98, 20, true, true);
        assertEquals(149, b.centreX());
        assertEquals(58, b.centreY());
    }

    @Test
    @DisplayName("a slot by its number; a missing or switched-off slot is noSlot; its centre is 8 in")
    void slots() {
        ScreenTargets.SlotView stone = new ScreenTargets.SlotView(0, 0, 100, 40, "minecraft:stone", 64, true);
        ScreenTargets.SlotView empty = new ScreenTargets.SlotView(27, 9, 100, 100, "empty", 0, true);
        ScreenTargets.SlotView off = new ScreenTargets.SlotView(5, 5, 0, 0, "minecraft:dirt", 1, false);
        List<ScreenTargets.SlotView> all = Arrays.asList(stone, empty, off);
        assertSame(stone, ScreenTargets.slot(all, 0).found);
        assertSame(empty, ScreenTargets.slot(all, 27).found);
        assertTrue(ScreenTargets.slot(all, 27).found.isEmpty());
        assertEquals(ScreenTargets.REASON_NO_SLOT, ScreenTargets.slot(all, 63).refusal);
        assertEquals(ScreenTargets.REASON_NO_SLOT, ScreenTargets.slot(all, 5).refusal, "switched off");
        assertEquals(ScreenTargets.REASON_NO_SLOT,
                ScreenTargets.slot(Collections.<ScreenTargets.SlotView>emptyList(), 0).refusal, "not a container");
        assertEquals(108, stone.centreX());
        assertEquals(48, stone.centreY());
    }

    private static ScreenTargets.SlotView holding(int number, String item, int damage, boolean player, boolean enabled) {
        return new ScreenTargets.SlotView(number, number, 0, 0, item, item.equals("none") ? 0 : 1, enabled, damage, player);
    }

    private static final List<ScreenTargets.SlotView> SLOTS = Arrays.asList(holding(0, "none", 0, false, true),
            holding(1, "minecraft:wool", 14, false, true), holding(2, "minecraft:bone", 0, false, true),
            holding(3, "minecraft:wool", 0, false, false), holding(4, "minecraft:wool", 3, true, true));

    private static ScreenTargets.ItemPick wool(int damage, String where, int nth) {
        return ScreenTargets.slotWith(SLOTS, "minecraft:wool", damage, where, nth);
    }

    @Test
    @DisplayName("a slot by its item: the only one, the one with the damage, the one on that side, the nth in order")
    void slotByItem() {
        assertEquals(2, ScreenTargets.slotWith(SLOTS, "minecraft:bone", -1, "", 0).found.number);
        assertEquals(4, wool(3, "", 0).found.number);
        assertEquals(1, wool(-1, "container", 0).found.number, "a switched-off slot does not count");
        assertEquals(4, wool(-1, "player", 0).found.number);
        assertEquals(1, wool(-1, "", 1).found.number);
        assertEquals(4, wool(-1, "", 2).found.number);
    }

    @Test
    @DisplayName("several slots are named and none is picked; too few and none are not found")
    void slotNotPicked() {
        ScreenTargets.ItemPick several = wool(-1, "", 0);
        assertNull(several.found);
        assertEquals(ScreenTargets.REASON_SEVERAL_SLOTS, several.refusal);
        assertEquals("{matches=2, detail=slots:1,4}", several.refusalState().toString());
        assertEquals(ScreenTargets.REASON_NO_ITEM, wool(-1, "", 3).refusal);
        assertEquals("{matches=2, detail=slots:1,4}", wool(-1, "", 3).refusalState().toString());
        assertEquals("{matches=0}", wool(9, "", 0).refusalState().toString());
        assertEquals(ScreenTargets.REASON_NO_SLOT,
                ScreenTargets.slotWith(Collections.<ScreenTargets.SlotView>emptyList(), "minecraft:wool", -1, "", 0).refusal);
    }

    @Test
    @DisplayName("slots that all have the same number are named by their places; others keep their own numbers")
    void equalNumbers() {
        assertEquals("[0, 1, 2]", Arrays.toString(ScreenTargets.slotNumbers(new int[] {0, 0, 0})));
        assertEquals("[5, 3, 9]", Arrays.toString(ScreenTargets.slotNumbers(new int[] {5, 3, 9})));
    }
}
