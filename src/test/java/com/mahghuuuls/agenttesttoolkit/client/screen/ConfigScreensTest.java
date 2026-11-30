package com.mahghuuuls.agenttesttoolkit.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.client.DefaultGuiFactory;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.common.DummyModContainer;
import net.minecraftforge.fml.common.ModMetadata;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The refusals of {@code client config} over a fake mod list, with Forge's own default factory
 * for a mod that has {@code @Config} classes and no factory of its own. Building that factory's
 * screen needs a running game, so its {@code createConfigGui} is not called here.
 */
class ConfigScreensTest {

    /** A factory that answers {@code hasConfigGui} as told, or throws. */
    private static class Factory implements IModGuiFactory {
        final Boolean has;
        final GuiScreen made = new GuiScreen() {
        };

        Factory(Boolean has) {
            this.has = has;
        }

        @Override
        public void initialize(Minecraft minecraft) {
        }

        @Override
        public boolean hasConfigGui() {
            if (has == null) {
                throw new IllegalStateException("broken");
            }
            return has;
        }

        @Override
        public GuiScreen createConfigGui(GuiScreen parent) {
            return made;
        }

        @Override
        public Set<RuntimeOptionCategoryElement> runtimeGuiCategories() {
            return null;
        }
    }

    /** Loaded mods by id, each with its factory or none. */
    private static ConfigScreens.Mods mods(final Map<String, IModGuiFactory> loaded) {
        return new ConfigScreens.Mods() {
            @Override
            public boolean isLoaded(String modId) {
                return loaded.containsKey(modId);
            }

            @Override
            public IModGuiFactory factory(String modId) {
                return loaded.get(modId);
            }
        };
    }

    private static IModGuiFactory defaultFactoryOf(String modId) {
        ModMetadata metadata = new ModMetadata();
        metadata.modId = modId;
        metadata.name = modId;
        return DefaultGuiFactory.forMod(new DummyModContainer(metadata));
    }

    @Test
    @DisplayName("a mod not loaded is noMod; one with no factory, a factory without a screen or a broken one noConfigScreen; Forge's default factory for @Config may be opened")
    void refusals() {
        Map<String, IModGuiFactory> loaded = new HashMap<String, IModGuiFactory>();
        loaded.put("intrinsicbackpack", defaultFactoryOf("intrinsicbackpack"));
        loaded.put("onlysomanyenchants", null);
        loaded.put("noscreen", new Factory(Boolean.FALSE));
        loaded.put("broken", new Factory(null));
        loaded.put("own", new Factory(Boolean.TRUE));
        ConfigScreens.Mods list = mods(loaded);
        assertNull(ConfigScreens.refusal(list, "intrinsicbackpack"), "the default factory of a mod with @Config only");
        assertNull(ConfigScreens.refusal(list, "own"));
        assertEquals(ConfigScreens.REASON_NO_CONFIG_SCREEN, ConfigScreens.refusal(list, "onlysomanyenchants"));
        assertEquals(ConfigScreens.REASON_NO_CONFIG_SCREEN, ConfigScreens.refusal(list, "noscreen"));
        assertEquals(ConfigScreens.REASON_NO_CONFIG_SCREEN, ConfigScreens.refusal(list, "broken"));
        assertEquals(ConfigScreens.REASON_NO_MOD, ConfigScreens.refusal(list, "notinstalled"));
        assertEquals(ConfigScreens.REASON_NO_MOD, ConfigScreens.refusal(list, "IntrinsicBackpack"),
                "ids are matched as declared");
    }

    @Test
    @DisplayName("the screen comes from the mod's factory; none without one")
    void create() {
        Map<String, IModGuiFactory> loaded = new HashMap<String, IModGuiFactory>();
        Factory own = new Factory(Boolean.TRUE);
        loaded.put("own", own);
        loaded.put("none", null);
        assertSame(own.made, ConfigScreens.create(mods(loaded), "own", null));
        assertNull(ConfigScreens.create(mods(loaded), "none", null));
    }

    @Test
    @DisplayName("the reasons are the words the records and the manual use")
    void reasonWords() {
        assertEquals("noMod", ConfigScreens.REASON_NO_MOD);
        assertEquals("noConfigScreen", ConfigScreens.REASON_NO_CONFIG_SCREEN);
        assertEquals("openFailed", ConfigScreens.REASON_OPEN_FAILED);
    }

    /** The game as opening sees it, each call in order, with a container open or not. */
    private static final class FakeGame implements ConfigScreens.Game {
        final List<String> calls;
        final GuiScreen open = new GuiScreen() {
        };
        boolean container;
        boolean displayThrows;

        FakeGame(List<String> calls, boolean container) {
            this.calls = calls;
            this.container = container;
        }

        @Override
        public GuiScreen currentScreen() {
            return open;
        }

        @Override
        public boolean containerOpen() {
            return container;
        }

        @Override
        public void closeContainer() {
            calls.add("closeContainer");
        }

        @Override
        public void display(GuiScreen screen) {
            calls.add(screen == null ? "display:none" : "display");
            if (displayThrows && screen != null) {
                throw new IllegalStateException("initGui");
            }
        }
    }

    /** A factory that says what it was asked, into the same order. */
    private static IModGuiFactory recording(final List<String> calls, final Boolean make, final GuiScreen[] parent) {
        return new Factory(Boolean.TRUE) {
            @Override
            public GuiScreen createConfigGui(GuiScreen given) {
                calls.add("create");
                parent[0] = given;
                if (make == null) {
                    throw new IllegalStateException("factory");
                }
                return make ? made : null;
            }
        };
    }

    @Test
    @DisplayName("over a container: the screen is made first with no parent, then the container closed, then the screen shown")
    void containerOrder() {
        List<String> calls = new ArrayList<String>();
        GuiScreen[] parent = {new GuiScreen() {
        }};
        Map<String, IModGuiFactory> loaded = new HashMap<String, IModGuiFactory>();
        loaded.put("m", recording(calls, Boolean.TRUE, parent));
        ConfigScreens.Opened opened = ConfigScreens.open(mods(loaded), "m", new FakeGame(calls, true));
        assertEquals(Arrays.asList("create", "closeContainer", "display"), calls);
        assertEquals("done", opened.result);
        assertTrue(opened.closedContainer);
        assertNull(parent[0], "returns to play, not to the closed container");
    }

    @Test
    @DisplayName("a screen that is no container is the parent and is not closed")
    void parentScreen() {
        List<String> calls = new ArrayList<String>();
        GuiScreen[] parent = {null};
        Map<String, IModGuiFactory> loaded = new HashMap<String, IModGuiFactory>();
        loaded.put("m", recording(calls, Boolean.TRUE, parent));
        FakeGame game = new FakeGame(calls, false);
        ConfigScreens.Opened opened = ConfigScreens.open(mods(loaded), "m", game);
        assertEquals(Arrays.asList("create", "display"), calls);
        assertSame(game.open, parent[0]);
        assertEquals(false, opened.closedContainer);
    }

    @Test
    @DisplayName("refused, a factory that made nothing or threw: the container stays open and nothing is shown")
    void refusedLeavesContainer() {
        List<String> calls = new ArrayList<String>();
        Map<String, IModGuiFactory> loaded = new HashMap<String, IModGuiFactory>();
        loaded.put("none", recording(calls, Boolean.FALSE, new GuiScreen[1]));
        loaded.put("throws", recording(calls, null, new GuiScreen[1]));
        loaded.put("noscreen", new Factory(Boolean.FALSE));
        FakeGame game = new FakeGame(calls, true);
        assertEquals(ConfigScreens.REASON_NO_MOD, ConfigScreens.open(mods(loaded), "absent", game).reason);
        assertEquals(ConfigScreens.REASON_NO_CONFIG_SCREEN, ConfigScreens.open(mods(loaded), "noscreen", game).reason);
        ConfigScreens.Opened none = ConfigScreens.open(mods(loaded), "none", game);
        assertEquals("refused", none.result);
        assertEquals(ConfigScreens.REASON_NO_CONFIG_SCREEN, none.reason);
        ConfigScreens.Opened threw = ConfigScreens.open(mods(loaded), "throws", game);
        assertEquals("failed", threw.result);
        assertEquals("IllegalStateException", threw.reason);
        assertEquals(Arrays.asList("create", "create"), calls, "never closed, never shown");
    }

    @Test
    @DisplayName("a screen whose setup throws as it is shown ends openFailed with the exception, and the screen it returns to is shown again")
    void openFailed() {
        List<String> calls = new ArrayList<String>();
        Map<String, IModGuiFactory> loaded = new HashMap<String, IModGuiFactory>();
        loaded.put("m", recording(calls, Boolean.TRUE, new GuiScreen[1]));
        FakeGame game = new FakeGame(calls, true);
        game.displayThrows = true;
        ConfigScreens.Opened opened = ConfigScreens.open(mods(loaded), "m", game);
        assertEquals("failed", opened.result);
        assertEquals(ConfigScreens.REASON_OPEN_FAILED, opened.reason);
        assertEquals("IllegalStateException", opened.detail);
        assertEquals(Arrays.asList("create", "closeContainer", "display", "display:none"), calls);
    }
}
