package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.client.menu.MenuRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The modifier keys as bare words: a hover takes {@code shift}, {@code ctrl} and {@code alt} after
 * its point, as the tooltips take them after their slot; and on the tooltip, the container tooltip
 * and the hover, a key written as an option ({@code shift=true}) is refused {@code badArguments}
 * with a detail naming the bare word, the same way by every reader of a step's words.
 */
class ModifierWordsOptionsTest {

    @Test
    @DisplayName("a hover takes shift, ctrl and alt after its point, keeps them in a fixed order, and reads its own words back")
    void hoverKeys() {
        ScreenOptions shift = ScreenOptions.parse("hover 10 20 shift".split(" "));
        assertNotNull(shift);
        assertEquals("shift", shift.modifierKeys());
        assertFalse(shift.isAdvanced());

        ScreenOptions all = ScreenOptions.parse("hover 10 20 alt shift ctrl ticks=40 screenshot=h1".split(" "));
        assertNotNull(all);
        assertEquals("shift,ctrl,alt", all.modifierKeys());
        assertEquals(40, all.getTicks());
        assertEquals(Arrays.asList("hover", "10", "20", "shift", "ctrl", "alt", "ticks=40", "screenshot=h1"),
                all.toWords());
        ScreenOptions again = ScreenOptions.parse(all.toWords().toArray(new String[0]));
        assertNotNull(again);
        assertEquals(all.toWords(), again.toWords(), "the network message reads back the same step");

        ScreenOptions none = ScreenOptions.parse("hover 10 20".split(" "));
        assertEquals("", none.modifierKeys(), "no keys unless named");
        assertEquals(Arrays.asList("hover", "10", "20"), none.toWords());
    }

    @Test
    @DisplayName("a key twice, advanced, or a key after the options is no hover")
    void badHoverKeys() {
        for (String line : new String[] {"hover 10 20 shift shift", "hover 10 20 advanced", "hover 10 20 ticks=40 shift",
                "hover 10 20 meta", "hover shift 10 20"}) {
            assertNull(ScreenOptions.parse(line.split(" ")), line);
        }
    }

    @Test
    @DisplayName("shift=, ctrl= or alt= on a tooltip, a container tooltip or a hover is refused with detail bareWord:<key>, whatever its value")
    void bareWordDetail() {
        String[][] cases = {
                {"tooltip 0 shift=true", "bareWord:shift"},
                {"tooltip 0 advanced ctrl=false", "bareWord:ctrl"},
                {"tooltip container 3 alt=yes", "bareWord:alt"},
                {"hover 10 20 shift=true", "bareWord:shift"},
                {"hover 10 20 ticks=40 alt=true", "bareWord:alt"}};
        for (String[] c : cases) {
            ScreenOptions.Reading reading = ScreenOptions.read(c[0].split(" "));
            assertNull(reading.options, c[0]);
            assertEquals(c[1], reading.detail, c[0]);
            assertEquals(c[1], PlayerActionOptions.bareWordDetail(c[0].split(" ")), c[0]);
        }
        assertNull(PlayerActionOptions.parse("tooltip 0 shift=true".split(" ")), "the inventory tooltip parses nothing");
        assertEquals("write shift as a bare word, not shift=<value>", ScreenOptions.detailText("bareWord:shift"));
    }

    @Test
    @DisplayName("only those steps: another step's shift= is a plain bad argument, and the bare words still parse")
    void onlyThoseSteps() {
        assertNull(PlayerActionOptions.bareWordDetail("click slot 0 shift=true".split(" ")));
        assertNull(ScreenOptions.read("click slot 0 shift=true".split(" ")).detail);
        assertNull(PlayerActionOptions.bareWordDetail("use shift=true".split(" ")));
        assertNull(PlayerActionOptions.bareWordDetail(new String[0]));
        assertNull(PlayerActionOptions.bareWordDetail(null));
        assertNotNull(PlayerActionOptions.parse("tooltip 0 shift".split(" ")));
        assertNotNull(ScreenOptions.parse("tooltip container 3 shift".split(" ")));
        assertNull(ScreenOptions.read("tooltip 0 shift".split(" ")).detail);
    }

    @Test
    @DisplayName("the command inbox refuses shift=true badArguments with the detail, for the own client and a named one")
    void inbox() {
        InboxRequest tooltip = InboxRequest.parse("r1", "client tooltip 0 shift=true");
        assertFalse(tooltip.isAccepted());
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, tooltip.getRefusal());
        assertEquals("bareWord:shift", tooltip.getDetail());
        InboxRequest hover = InboxRequest.parse("r2", "client for Bob hover 10 10 ctrl=true wait=done");
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, hover.getRefusal());
        assertEquals("bareWord:ctrl", hover.getDetail());
        assertTrue(InboxRequest.parse("r3", "client hover 10 10 shift wait=done").isAccepted());
        assertTrue(InboxRequest.parse("r4", "client tooltip 0 shift").isAccepted());
    }

    @Test
    @DisplayName("the client request channel refuses a hover's shift=true with the detail, and takes the bare word")
    void channel() {
        MenuRequest refused = MenuRequest.parse("m1", "hover 10 10 shift=true");
        assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, refused.getRefusal());
        assertEquals("bareWord:shift", refused.getDetail());
        MenuRequest accepted = MenuRequest.parse("m2", "hover 10 10 shift alt");
        assertTrue(accepted.isAccepted());
        assertEquals("shift,alt", accepted.getScreenOptions().modifierKeys());
    }
}
