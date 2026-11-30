package com.mahghuuuls.agenttesttoolkit.client.menu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The refusal answer file of a channel step taken on a screen that pauses single player carries
 * {@code paused}, and one at a menu does not, as written to the folder.
 */
class PausedAnswerTest {

    private static String written(File dir, MenuRequest request, boolean paused) throws IOException {
        assertTrue(MenuChannel.refusedResult(request, "noButton", null, paused).writeTo(dir));
        return new String(Files.readAllBytes(new File(dir, request.getId() + MenuResult.SUFFIX).toPath()),
                Charset.forName("UTF-8"));
    }

    @Test
    @DisplayName("a refused screen step on a paused screen says paused=true in its answer; at a menu it says nothing of a pause")
    void refusal(@TempDir File dir) throws IOException {
        String paused = written(dir, MenuRequest.parse("p1", "click button 99"), true);
        assertTrue(paused.contains("\"paused\": \"true\""), paused);
        assertTrue(paused.contains("\"reason\": \"noButton\""), paused);
        String menu = written(dir, MenuRequest.parse("m1", "click button 99"), false);
        assertFalse(menu.contains("paused"), menu);
    }
}
