package com.mahghuuuls.agenttesttoolkit.inbox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The words of {@code client type} and {@code client config}, as the command, the inbox and the message read them. */
class TypeConfigOptionsTest {

    private static ScreenOptions parse(String line) {
        return ScreenOptions.parse(line.split(" "));
    }

    private static ScreenOptions again(ScreenOptions first) {
        return ScreenOptions.parse(first.toWords().toArray(new String[0]));
    }

    private static String repeat(char c, int n) {
        char[] chars = new char[n];
        Arrays.fill(chars, c);
        return new String(chars);
    }

    @Test
    @DisplayName("the text is the rest of the command, its option words at the end taken off")
    void textIsTheRest() {
        ScreenOptions one = parse("type hello");
        assertEquals("type", one.getStep());
        assertEquals("hello", one.getText());
        assertEquals("", one.getTypeKey());
        ScreenOptions words = parse("type hello big world route=direct screenshot=s1");
        assertEquals("hello big world", words.getText());
        assertEquals("direct", words.getRoute());
        assertEquals("s1", words.getScreenshot());
        ScreenOptions middle = parse("type set route=direct now");
        assertEquals("set route=direct now", middle.getText(), "an option word only counts at the end");
        assertEquals("", middle.getRoute());
        assertEquals("x=1 a:b", parse("type x=1 a:b").getText(), "a word that names no option is text");
        assertEquals("a  b", parse("type a  b").getText(), "two spaces stay two");
    }

    @Test
    @DisplayName("1 to 256 characters, none a control character; times only with a key")
    void textBounds() {
        String longest = repeat('a', ScreenOptions.MAX_TYPE_TEXT);
        assertEquals(longest, parse("type " + longest).getText());
        assertNull(parse("type " + longest + "a"), "257 characters");
        assertNull(parse("type"), "no text");
        assertNull(parse("type route=direct"), "only an option");
        assertNull(ScreenOptions.parse(new String[] {"type", "a\tb"}), "a tab");
        assertNull(ScreenOptions.parse(new String[] {"type", "a\u0007"}), "a bell");
        assertNull(parse("type hello route=fast"), "a bad route");
        assertNull(parse("type hello delay=x"), "a bad delay");
        assertEquals("hello times=3", parse("type hello times=3").getText(), "times is no option of text");
        assertEquals("hello expect=a.B", parse("type hello expect=a.B").getText(),
                "a type takes no screen class, so the word is text");
    }

    @Test
    @DisplayName("an editing key by name, pressed 1 to 100 times")
    void editingKey() {
        ScreenOptions back = parse("type key=backspace times=5");
        assertEquals("backspace", back.getTypeKey());
        assertEquals(5, back.getTimes());
        assertEquals("", back.getText());
        assertEquals(Arrays.asList("type", "key=backspace", "times=5"), back.toWords());
        ScreenOptions enter = parse("type key=enter route=queue");
        assertEquals(1, enter.getTimes());
        assertEquals("queue", enter.getRoute());
        for (String name : ScreenOptions.TYPE_KEYS) {
            assertNotNull(parse("type key=" + name), name);
        }
        assertEquals(100, parse("type key=left times=100").getTimes());
        for (String line : new String[] {"type key=space", "type key=", "type key=left times=101",
                "type key=left times=0", "type key=left times=05", "type key=left extra", "type key=up times=2 times=3"}) {
            assertNull(parse(line), line);
        }
    }

    @Test
    @DisplayName("the message carries a text of many words as one word, which reads back as the same text")
    void textTravelsAsOneWord() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            text.append(i == 0 ? "" : " ").append('w');
        }
        ScreenOptions many = parse("type " + text + " route=direct delay=4");
        assertEquals(Arrays.asList("type", text.toString(), "route=direct", "delay=4"), many.toWords(),
                "within the message's 32 words");
        ScreenOptions back = again(many);
        assertNotNull(back);
        assertEquals(text.toString(), back.getText());
        assertEquals("direct", back.getRoute());
        assertEquals(4, back.getDelay());
        ScreenOptions tricky = parse("type route=direct x");
        assertEquals("route=direct x", tricky.getText());
        assertEquals("route=direct x", again(tricky).getText(), "a word with a space is never an option");
    }

    @Test
    @DisplayName("config takes a mod id and the shared options")
    void config() {
        ScreenOptions config = parse("config intrinsicbackpack");
        assertEquals("config", config.getStep());
        assertEquals("intrinsicbackpack", config.getModId());
        assertEquals(Arrays.asList("config", "intrinsicbackpack"), config.toWords());
        assertEquals("shot", parse("config jei screenshot=shot").getScreenshot());
        for (String line : new String[] {"config", "config a/b", "config jei route=direct", "config jei extra",
                "config jei times=2"}) {
            assertNull(parse(line), line);
        }
    }

    @Test
    @DisplayName("both are screen steps, and their wait is the server's")
    void stepsAndWait() {
        assertTrue(ScreenOptions.isStep("type") && ScreenOptions.isStep("config"));
        ClientWaitOptions wait = ClientWaitOptions.split("type hello wait=done waitTicks=40".split(" "));
        assertNotNull(wait);
        assertEquals("done", wait.getWait());
        assertEquals(40, wait.getWaitTicks());
        assertEquals("hello", ScreenOptions.parse(wait.getWords()).getText());
        ClientWaitOptions config = ClientWaitOptions.split("config jei wait=done".split(" "));
        assertEquals("done", config.getWait());
        assertEquals(Arrays.asList("config", "jei"), Arrays.asList(config.getWords()));
    }
}
