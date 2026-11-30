package com.mahghuuuls.agenttesttoolkit.client.screen;

import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.client.FMLClientHandler;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;

/**
 * The config screen a mod offers, made the way the Mods list's Config button makes it: the mod's
 * screen factory, as Forge keeps it for the Mods list, asked whether it has a config screen and
 * then for that screen. Forge gives a mod with {@code @Config} classes and no factory of its own
 * a default factory that builds the screen from those classes, so such a mod has one too; a mod
 * with neither has none. Cleanroom's Mods list makes the screen through the same calls. Client
 * thread only.
 */
public final class ConfigScreens {

    /** No loaded mod has that id. */
    public static final String REASON_NO_MOD = "noMod";
    /** The mod offers no config screen: its Config button in the Mods list is disabled. */
    public static final String REASON_NO_CONFIG_SCREEN = "noConfigScreen";
    /** The config screen was made, and its own setup threw as it opened. */
    public static final String REASON_OPEN_FAILED = "openFailed";

    /** What the loaded mods are and the factories the Mods list uses; the running game's, or a test's. */
    public interface Mods {
        boolean isLoaded(String modId);

        /** The screen factory the Mods list uses for the mod; null when it has none. */
        IModGuiFactory factory(String modId);
    }

    /** The running game's mods. */
    public static final Mods LOADED = new Mods() {
        @Override
        public boolean isLoaded(String modId) {
            return container(modId) != null;
        }

        @Override
        public IModGuiFactory factory(String modId) {
            ModContainer container = container(modId);
            return container == null ? null : FMLClientHandler.instance().getGuiFactoryFor(container);
        }

        private ModContainer container(String modId) {
            return Loader.instance().getIndexedModList().get(modId);
        }
    };

    /** What opening the screen needs of the running game: the open screen, closing a container, showing a screen. */
    public interface Game {
        GuiScreen currentScreen();

        /** Whether the open screen is a container the server serves, which a person's Esc closes and tells it of. */
        boolean containerOpen();

        /** Closes the open container as a person's Esc does, so the server is told. */
        void closeContainer();

        /** Shows the screen; throws what its own setup threw. */
        void display(GuiScreen screen);
    }

    /** How opening ended: {@code done}, {@code refused} or {@code failed}, why, and what it did. */
    public static final class Opened {
        public final String result;
        public final String reason;
        public final String detail;
        /** The screen made; null when none was. */
        public final GuiScreen screen;
        public final boolean closedContainer;

        Opened(String result, String reason, String detail, GuiScreen screen, boolean closedContainer) {
            this.result = result;
            this.reason = reason;
            this.detail = detail;
            this.screen = screen;
            this.closedContainer = closedContainer;
        }
    }

    private ConfigScreens() {
    }

    /**
     * Opens the mod's config screen as its Config button does, returning to the open screen, or
     * when that is a container or there is none, to play. The screen is made first, and only once
     * one was made is an open container closed, as a person's Esc closes it, and the screen shown:
     * a refused or failed step leaves the container as it was. A container's screen is never the
     * one returned to, since it would show slots the server no longer serves. A screen whose own
     * setup throws as it is shown ends {@link #REASON_OPEN_FAILED}, and the screen it would return
     * to is shown again rather than a half-made one drawn every frame.
     */
    public static Opened open(Mods mods, String modId, Game game) {
        String refusal = refusal(mods, modId);
        if (refusal != null) {
            return new Opened("refused", refusal, null, null, false);
        }
        boolean container = game.containerOpen();
        GuiScreen parent = container ? null : game.currentScreen();
        GuiScreen made;
        try {
            made = create(mods, modId, parent);
        } catch (RuntimeException failure) {
            // The mod's own factory threw: nothing opened, and the game goes on.
            return new Opened("failed", failure.getClass().getSimpleName(), null, null, false);
        }
        if (made == null) {
            return new Opened("refused", REASON_NO_CONFIG_SCREEN, null, null, false);
        }
        if (container) {
            game.closeContainer();
        }
        try {
            game.display(made);
        } catch (RuntimeException failure) {
            String detail = failure.getClass().getSimpleName();
            try {
                game.display(parent);
            } catch (RuntimeException alsoFailed) {
                detail = detail + ",back:" + alsoFailed.getClass().getSimpleName();
            }
            return new Opened("failed", REASON_OPEN_FAILED, detail, made, container);
        }
        return new Opened("done", null, null, made, container);
    }

    /** Why the mod's config screen cannot be opened, or null when it can be asked for. */
    public static String refusal(Mods mods, String modId) {
        if (!mods.isLoaded(modId)) {
            return REASON_NO_MOD;
        }
        if (!offersScreen(mods.factory(modId))) {
            return REASON_NO_CONFIG_SCREEN;
        }
        return null;
    }

    /** Whether the Config button would be enabled: a factory that says it has a config screen. */
    static boolean offersScreen(IModGuiFactory factory) {
        try {
            return factory != null && factory.hasConfigGui();
        } catch (RuntimeException broken) {
            // A factory that throws when asked has no screen the button could open.
            return false;
        }
    }

    /**
     * The mod's config screen, made with {@code parent} as the screen it returns to (null returns
     * to play), not yet shown; null when the factory made none. Throws what the factory threw.
     */
    public static GuiScreen create(Mods mods, String modId, GuiScreen parent) {
        IModGuiFactory factory = mods.factory(modId);
        return factory == null ? null : factory.createConfigGui(parent);
    }
}
