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
 * The probe option of a hover as the three readers of its words see it: the screen step's own
 * parser, the command inbox's {@code client} verb, and the client request channel's {@code hover}.
 * A probe needs an expected item, and each reader says so with {@code probeNeedsItem}.
 */
class ProbeHoverOptionsTest {

    @Test
    @DisplayName("probe=true with item= parses, and its words read back into the same step")
    void probeWithItem() {
        ScreenOptions options = ScreenOptions.parse("hover 10 20 item=minecraft:stone probe=true".split(" "));
        assertNotNull(options);
        assertTrue(options.isProbe());
        assertEquals("minecraft:stone", options.getItem());
        assertEquals(Arrays.asList("hover", "10", "20", "item=minecraft:stone", "probe=true"), options.toWords());
        ScreenOptions again = ScreenOptions.parse(options.toWords().toArray(new String[0]));
        assertNotNull(again);
        assertTrue(again.isProbe());
        assertTrue(ScreenOptions.parse("hover 1 1 item=none probe=true park=true".split(" ")).isProbe());
        assertFalse(ScreenOptions.parse("hover 1 1 item=none".split(" ")).isProbe(), "no probe unless asked");
    }

    @Test
    @DisplayName("probe=true without item= is refused, and the refusal names probeNeedsItem")
    void probeWithoutItem() {
        String[] words = "hover 10 10 probe=true".split(" ");
        assertNull(ScreenOptions.parse(words));
        ScreenOptions.Reading reading = ScreenOptions.read(words);
        assertNull(reading.options);
        assertEquals("probeNeedsItem", reading.detail);
        assertEquals(ScreenOptions.DETAIL_PROBE_NEEDS_ITEM, reading.detail);
        assertEquals("probe=true needs item=<id> or item=none", ScreenOptions.detailText(reading.detail));
        assertNull(ScreenOptions.detailText("somethingElse"));
    }

    @Test
    @DisplayName("other bad probe words are plain bad arguments, with nothing more to name")
    void otherBadWords() {
        for (String line : new String[] {"hover 10 10 item=minecraft:stone probe=false",
                "hover 10 10 item=minecraft:stone probe=yes", "hover 10 10 item=minecraft:stone probe=true probe=true",
                "click slot 0 probe=true", "pointer park probe=true"}) {
            assertNull(ScreenOptions.parse(line.split(" ")), line);
            assertNull(ScreenOptions.read(line.split(" ")).detail, line);
        }
        ScreenOptions.Reading good = ScreenOptions.read("hover 10 10 item=minecraft:stone probe=true".split(" "));
        assertNull(good.detail, "words that parse have no refusal");
        assertTrue(good.options.isProbe());
    }

    @Test
    @DisplayName("the command inbox's client verb takes a probe with an item and refuses one without, with the detail")
    void inbox() {
        InboxRequest accepted = InboxRequest.parse("r1", "client hover 10 10 item=minecraft:stone probe=true wait=done");
        assertTrue(accepted.isAccepted());
        InboxRequest refused = InboxRequest.parse("r2", "client hover 10 10 probe=true");
        assertFalse(refused.isAccepted());
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, refused.getRefusal());
        assertEquals("probeNeedsItem", refused.getDetail());
        InboxRequest forwarded = InboxRequest.parse("r3", "client for Bob hover 10 10 probe=true wait=done");
        assertEquals(InboxRequest.REASON_BAD_ARGUMENTS, forwarded.getRefusal());
        assertEquals("probeNeedsItem", forwarded.getDetail());
        assertTrue(InboxRequest.parse("r4", "client hover 10 10 probe=maybe").getDetail().startsWith("use: client hover <x> <y>"),
                "a plain bad word is answered with the accepted form");
        assertTrue(InboxRequest.parse("r5", "client camera").isAccepted());
        assertTrue(InboxRequest.parse("r6", "client hud on").isAccepted());
    }

    @Test
    @DisplayName("the client request channel's hover takes a probe with an item and refuses one without, with the detail")
    void channel() {
        MenuRequest accepted = MenuRequest.parse("m1", "hover 10 10 item=minecraft:stone probe=true");
        assertTrue(accepted.isAccepted());
        assertTrue(accepted.getScreenOptions().isProbe());
        MenuRequest refused = MenuRequest.parse("m2", "hover 10 10 probe=true");
        assertFalse(refused.isAccepted());
        assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, refused.getRefusal());
        assertEquals("probeNeedsItem", refused.getDetail());
        MenuRequest plain = MenuRequest.parse("m3", "hover 10 10 probe=no");
        assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, plain.getRefusal());
        assertTrue(plain.getDetail().startsWith("use: hover <x> <y>"));
    }
}
