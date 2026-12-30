package com.mahghuuuls.agenttesttoolkit.client.menu;

import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;
import com.mahghuuuls.agenttesttoolkit.files.FileTicker;
import com.sun.nio.file.ExtendedOpenOption;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuAnswerHeldTest {

    @Test
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("a menu answer whose file is held comes from a later tick")
    void held(@TempDir File folder) throws Exception {
        File answer = new File(folder, "m1.result.json");
        Files.write(answer.toPath(), new byte[] {'x'});
        try (FileChannel holder = FileChannel.open(answer.toPath(), StandardOpenOption.READ,
                ExtendedOpenOption.NOSHARE_DELETE)) {
            MenuResult.refused(MenuRequest.parse("m1", "quit"), "busy").writeTo(folder);
            assertTrue(FileKeeper.isWaiting(answer));
            assertEquals(1L, Files.size(answer.toPath()));
        }
        long end = System.currentTimeMillis() + 5_000L;
        while (FileKeeper.isWaiting(answer) && System.currentTimeMillis() < end) {
            new FileTicker().onClientTick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));
            Thread.sleep(20);
        }
        assertFalse(FileKeeper.isWaiting(answer));
        assertTrue(new String(Files.readAllBytes(answer.toPath()), StandardCharsets.UTF_8).contains("busy"));
    }
}
