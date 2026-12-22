package com.mahghuuuls.agenttesttoolkit.config;

import net.minecraftforge.fml.relauncher.FMLInjectionData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A short settings file with the comment 1.14.0 wrote, read by this version: new comments and keys, the person's values. */
class OldSettingsFileTest {

    private static final String OLD = "# Configuration file\n\narena {\n"
            + "    # Arena width used when 'arena create' is given no dimensions. [range: 3 ~ 256, default: 32]\n"
            + "    I:defaultWidth=17\n}\n\nclient {\n"
            + "    # Whether a server with the toolkit may ask this client, for the player who asked, for player "
            + "input (hotbar slot, clicks and held buttons, drop, inventory, item tooltips, keys by name, turning "
            + "and facing, the camera view, emulated focus, and clicks, scrolls and tooltips in the open screen) "
            + "and for lifecycle steps (leave and come back, respawn, close the open screen, quit). [default: false]\n"
            + "    B:allowActions=true\n    B:hideChatHistory=true\n}\n";

    private Field home;
    private Object homeBefore;

    /** Forge's configuration names its files from the game's folder, which no game has set here. */
    @BeforeEach
    void gameFolder(@TempDir File game) throws Exception {
        home = FMLInjectionData.class.getDeclaredField("minecraftHome");
        home.setAccessible(true);
        homeBefore = home.get(null);
        home.set(null, game);
    }

    @AfterEach
    void back() throws Exception {
        home.set(null, homeBefore);
        ToolkitConfigLoader.resetForTesting();
    }

    @Test
    @DisplayName("the comment of allowActions is the new one, and every value is kept")
    void oldFile(@TempDir File config) throws Exception {
        File file = new File(new File(config, "devtool"), "devtool.cfg");
        assertTrue(file.getParentFile().mkdirs());
        Files.write(file.toPath(), OLD.getBytes(StandardCharsets.UTF_8));
        assertFalse(OLD.contains("for recordings"));

        assertEquals(Collections.emptyList(), ToolkitConfigLoader.load(config));

        String now = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertTrue(now.contains("for recordings (input, sounds, particles, camera and frames) and the pose"), now);
        assertTrue(now.contains("B:allowActions=true"));
        assertTrue(now.contains("B:hideChatHistory=true"));
        assertTrue(now.contains("I:defaultWidth=17"));
        assertTrue(now.contains("B:leaveMouseAlone=false"), "the new key is off");
        assertTrue(ToolkitConfigLoader.get().isClientAllowActions());
        assertEquals(17, ToolkitConfigLoader.get().getDefaultArenaWidth());
    }
}
