package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The channel's click, type and config: the world's words, without a wait or a picture after them. */
class MenuTypeConfigRequestTest {

    private static MenuRequest parse(String line) {
        return MenuRequest.parse("r1", line);
    }

    @Test
    @DisplayName("type and config are read as the world's steps read them, the text keeping its spaces")
    void accepted() {
        MenuRequest text = parse("TYPE hello  big world route=direct");
        assertTrue(text.isAccepted());
        assertEquals(MenuRequest.TYPE, text.getStep());
        assertEquals("hello  big world", text.getScreenOptions().getText());
        assertEquals("direct", text.getScreenOptions().getRoute());
        MenuRequest key = parse("type key=backspace times=5");
        assertTrue(key.isAccepted());
        assertEquals("backspace", key.getScreenOptions().getTypeKey());
        assertEquals(5, key.getScreenOptions().getTimes());
        MenuRequest config = parse("config intrinsicbackpack");
        assertTrue(config.isAccepted());
        assertEquals(MenuRequest.CONFIG, config.getStep());
        assertEquals("intrinsicbackpack", config.getScreenOptions().getModId());
    }

    @Test
    @DisplayName("click is read as client click reads it: a slot, a button by id or label, a point, the route and the screen expected")
    void click() {
        MenuRequest button = parse("click button label=Save and Quit expect=net.minecraftforge.fml.client.config.GuiConfig");
        assertTrue(button.isAccepted());
        assertEquals(MenuRequest.CLICK, button.getStep());
        assertEquals("Save and Quit", button.getScreenOptions().getLabel());
        assertEquals("net.minecraftforge.fml.client.config.GuiConfig", button.getScreenOptions().getExpect());
        MenuRequest at = parse("Click at 120 40 right route=direct");
        assertTrue(at.isAccepted());
        assertEquals("at", at.getScreenOptions().getTarget());
        assertEquals(120, at.getScreenOptions().getX());
        assertEquals("right", at.getScreenOptions().getMouse());
        assertEquals("direct", at.getScreenOptions().getRoute());
        MenuRequest slot = parse("click slot 3 shift");
        assertTrue(slot.isAccepted());
        assertEquals(3, slot.getScreenOptions().getSlot());
        assertEquals("", parse("click button 6").getScreenOptions().getRoute(), "the queue by default");
    }

    @Test
    @DisplayName("what the world's step refuses is refused, and so are a wait before it, a bundle's wait and a picture after it")
    void refused() {
        for (String line : new String[] {"type", "type key=space", "type key=up times=101", "type a delay=5",
                "type a screenshot=s", "type a wait=done", "type hello waitTicks=40 there", "config", "config a/b",
                "config jei delay=1", "config jei screenshot=s", "click", "click slot", "click at 5", "click button",
                "click at 5 5 route=fast", "click at 5 5 delay=2", "click slot 0 screenshot=s",
                "click slot 0 wait=done"}) {
            MenuRequest request = parse(line);
            assertFalse(request.isAccepted(), line);
            assertEquals(MenuRequest.REASON_BAD_ARGUMENTS, request.getRefusal(), line);
        }
    }
}
