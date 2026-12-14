package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.client.menu.MenuRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A click on a button or a point takes the modifier keys as bare words: for a button between
 * {@code button} and its target (after an id also behind it), for a point after its position, in
 * any order; it travels with them in the network message's words; a button's label reads as it
 * always has, every word of it label text; a key written as an option outside a label is refused
 * with a detail naming the bare word by every reader; a slot click's words are unchanged.
 */
class ClickKeysOptionsTest {

    private static ScreenOptions parse(String line) {
        return ScreenOptions.parse(line.split(" "));
    }

    /** The step read back from the words the server sends, as the client parses them. */
    private static ScreenOptions again(ScreenOptions options) {
        List<String> words = options.toWords();
        return ScreenOptions.parse(words.toArray(new String[0]));
    }

    @Test
    @DisplayName("a button by id takes shift, ctrl and alt before or after the id, in any order, sent before it")
    void buttonById() {
        ScreenOptions after = parse("click button 4 shift");
        assertNotNull(after);
        assertEquals(4, after.getButtonId());
        assertEquals("shift", after.modifierKeys());
        assertEquals(Arrays.asList("click", "button", "shift", "4"), after.toWords());
        assertEquals(after.toWords(), again(after).toWords());

        ScreenOptions before = parse("click button shift 4");
        assertEquals("shift", before.modifierKeys());
        assertEquals(after.toWords(), before.toWords(), "either place is the same click");

        ScreenOptions all = parse("click button alt -2 shift ctrl route=direct delay=3");
        assertNotNull(all);
        assertEquals(-2, all.getButtonId());
        assertEquals("shift,ctrl,alt", all.modifierKeys());
        assertEquals(ScreenOptions.ROUTE_DIRECT, all.getRoute());
        assertEquals(Arrays.asList("click", "button", "shift", "ctrl", "alt", "-2", "route=direct", "delay=3"),
                all.toWords());
        assertEquals(all.toWords(), again(all).toWords());

        ScreenOptions none = parse("click button 4");
        assertEquals("", none.modifierKeys());
        assertEquals(Arrays.asList("click", "button", "4"), none.toWords(), "no keys, the words every client reads");
    }

    @Test
    @DisplayName("a label reads as in 1.12.0, every word of it label text; its keys go between button and label=")
    void label() {
        ScreenOptions keys = parse("click button shift ctrl label=Hold shift");
        assertNotNull(keys);
        assertEquals("Hold shift", keys.getLabel());
        assertEquals("shift,ctrl", keys.modifierKeys());
        assertEquals(Arrays.asList("click", "button", "shift", "ctrl", "label=Hold shift"), keys.toWords());
        ScreenOptions back = again(keys);
        assertEquals("Hold shift", back.getLabel(), "the label the message carries as one word");
        assertEquals("shift,ctrl", back.modifierKeys());

        ScreenOptions old = parse("click button label=Hold shift");
        assertEquals("Hold shift", old.getLabel(), "a label ending in shift needs no keys and keeps its meaning");
        assertEquals("", old.modifierKeys());
        assertEquals(Arrays.asList("click", "button", "label=Hold shift"), old.toWords());

        ScreenOptions word = parse("click button label=Set shift=x alt");
        assertNotNull(word);
        assertEquals("Set shift=x alt", word.getLabel(), "shift=x after label= stays label text");
        assertEquals("", word.modifierKeys());

        ScreenOptions options = parse("click button alt label=Done expect=a.B");
        assertEquals("Done", options.getLabel());
        assertEquals("alt", options.modifierKeys());
        assertEquals("a.B", options.getExpect());
    }

    @Test
    @DisplayName("a point takes its mouse button and the keys in any order")
    void point() {
        ScreenOptions right = parse("click at 120 80 right ctrl");
        assertNotNull(right);
        assertEquals(ScreenOptions.RIGHT, right.getMouse());
        assertEquals("ctrl", right.modifierKeys());
        assertEquals(Arrays.asList("click", "at", "120", "80", "right", "ctrl"), right.toWords());

        ScreenOptions mixed = parse("click at 120 80 alt right shift expect=a.B");
        assertNotNull(mixed);
        assertEquals(ScreenOptions.RIGHT, mixed.getMouse());
        assertEquals("shift,alt", mixed.modifierKeys());
        assertEquals("a.B", mixed.getExpect());
        assertEquals(mixed.toWords(), again(mixed).toWords());

        ScreenOptions keysOnly = parse("click at 1 2 shift");
        assertEquals(ScreenOptions.LEFT, keysOnly.getMouse());
        assertEquals("shift", keysOnly.modifierKeys());
        assertEquals(Arrays.asList("click", "at", "1", "2", "shift"), keysOnly.toWords());

        ScreenOptions plain = parse("click at 1 2 right");
        assertEquals("", plain.modifierKeys());
        assertEquals(Arrays.asList("click", "at", "1", "2", "right"), plain.toWords());
    }

    @Test
    @DisplayName("a key twice, keys without a target, two mouse buttons, an unknown word, or a key after the options is no click")
    void badWords() {
        for (String line : new String[] {"click button 4 shift shift", "click button shift 4 shift",
                "click button shift", "click button shift ctrl", "click at 1 2 ctrl ctrl", "click at 1 2 left right",
                "click at 1 2 shift left right", "click button 4 meta", "click at 1 2 advanced",
                "click button 4 route=queue shift", "click at 1 2 delay=2 alt"}) {
            assertNull(parse(line), line);
        }
    }

    @Test
    @DisplayName("a slot click is unchanged: shift is its mouse word, it holds no modifier keys, and takes no others")
    void slotUnchanged() {
        ScreenOptions shift = parse("click slot 3 shift");
        assertEquals(ScreenOptions.SHIFT, shift.getMouse());
        assertEquals("", shift.modifierKeys());
        assertEquals(Arrays.asList("click", "slot", "3", "shift"), shift.toWords());
        assertNull(parse("click slot 3 shift ctrl"));
        assertNull(parse("click slot 3 left alt"));
    }

    @Test
    @DisplayName("shift=, ctrl= or alt= on a button or point click is refused with detail bareWord:<key>; inside a label or on a slot click it is not")
    void bareWord() {
        String[][] cases = {
                {"click button 4 shift=true", "bareWord:shift"},
                {"click button shift=true 4", "bareWord:shift"},
                {"click button alt=yes label=OK", "bareWord:alt"},
                {"click at 1 2 right ctrl=1", "bareWord:ctrl"}};
        for (String[] c : cases) {
            ScreenOptions.Reading reading = ScreenOptions.read(c[0].split(" "));
            assertNull(reading.options, c[0]);
            assertEquals(c[1], reading.detail, c[0]);
        }
        ScreenOptions.Reading label = ScreenOptions.read("click button label=OK alt=yes".split(" "));
        assertNull(label.detail, "label text");
        assertEquals("OK alt=yes", label.options.getLabel());
        assertNull(ScreenOptions.read("click slot 0 shift=true".split(" ")).detail);
        assertNull(ScreenOptions.read("click button 4 shift".split(" ")).detail);
    }

    @Test
    @DisplayName("the command inbox refuses a click's shift=true with the detail and takes the bare word")
    void inbox() {
        InboxRequest refused = InboxRequest.parse("r1", "client click button 4 shift=true");
        assertFalse(refused.isAccepted());
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, refused.getRefusal());
        assertEquals("bareWord:shift", refused.getDetail());
        InboxRequest named = InboxRequest.parse("r2", "client for Bob click at 5 5 alt=true wait=done");
        assertEquals("bareWord:alt", named.getDetail());
        assertTrue(InboxRequest.parse("r3", "client click button 4 shift wait=done").isAccepted());
        assertTrue(InboxRequest.parse("r4", "client click at 5 5 ctrl").isAccepted());
        assertTrue(InboxRequest.parse("r5", "client click button shift label=Hold shift").isAccepted());
    }

    @Test
    @DisplayName("the client request channel refuses a click's ctrl=true with the detail and takes the bare words")
    void channel() {
        MenuRequest refused = MenuRequest.parse("m1", "click button 4 ctrl=true");
        assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, refused.getRefusal());
        assertEquals("bareWord:ctrl", refused.getDetail());
        MenuRequest accepted = MenuRequest.parse("m2", "click at 5 5 alt shift");
        assertTrue(accepted.isAccepted());
        assertEquals("shift,alt", accepted.getScreenOptions().modifierKeys());
        MenuRequest label = MenuRequest.parse("m3", "click button ctrl label=Hold shift");
        assertTrue(label.isAccepted());
        assertEquals("Hold shift", label.getScreenOptions().getLabel());
        assertEquals("ctrl", label.getScreenOptions().modifierKeys());
    }
}
