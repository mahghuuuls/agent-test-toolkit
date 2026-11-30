package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The channel's hover and pointer: the same words as the world's steps, without a wait before them. */
class MenuPointerRequestTest {

    private static MenuRequest parse(String line) {
        return MenuRequest.parse("r1", line);
    }

    @Test
    @DisplayName("hover and pointer are read as the world's steps read them")
    void accepted() {
        MenuRequest hover = parse("hover 120 80 item=none ticks=10 screenshot=hint");
        assertTrue(hover.isAccepted());
        assertEquals(MenuRequest.HOVER, hover.getStep());
        assertEquals(120, hover.getScreenOptions().getX());
        assertEquals("none", hover.getScreenOptions().getItem());
        assertEquals(10, hover.getScreenOptions().getTicks());
        assertEquals("hint", hover.getScreenOptions().getScreenshot());
        MenuRequest park = parse("POINTER park");
        assertTrue(park.isAccepted());
        assertEquals(MenuRequest.POINTER, park.getStep());
        assertEquals("park", park.getScreenOptions().getPointerAction());
        assertNull(parse("screen").getScreenOptions(), "the other steps carry none");
    }

    @Test
    @DisplayName("what the world's step refuses is refused, and so is a wait before it")
    void refused() {
        for (String line : new String[] {"hover", "hover 1", "hover 1 1 item=stone", "pointer", "pointer hold",
                "hover 1 1 delay=5", "pointer park delay=2", "hover 1 1 wait=done"}) {
            MenuRequest request = parse(line);
            assertFalse(request.isAccepted(), line);
            assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, request.getRefusal(), line);
        }
    }
}
