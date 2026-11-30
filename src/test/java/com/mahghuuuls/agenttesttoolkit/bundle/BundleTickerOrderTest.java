package com.mahghuuuls.agenttesttoolkit.bundle;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bundle ticker runs the work bundles wait on (the client steps held for a teleport) before the
 * bundles advance, in the same handler, so a step sent in a tick is seen sent by its bundle in that
 * tick whatever order the game's handlers were registered in; and only at the tick's end.
 */
class BundleTickerOrderTest {

    private final List<String> order = new ArrayList<String>();

    @BeforeEach
    void setUp() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        for (int i = 0; i < 3 && Bundles.scheduler().activeCount() > 0; i++) {
            Bundles.scheduler().tick(new BundleRecorder());
        }
        ToolkitLog.stopCaptureForTesting();
    }

    @Test
    @DisplayName("the work before the bundles runs first at the tick's end, and nothing runs at its start")
    void beforeBundles() {
        BundleExecution run = new BundleExecution(new BundleDefinition("order", null, false,
                Collections.singletonList(new BundleCommand("say step", 0))),
                command -> {
                    order.add("bundle");
                    return CommandOutcome.success();
                }, () -> RecordContext.Snapshot.NONE);
        run.setQuiet(true);
        Bundles.scheduler().submit(run);
        BundleTicker ticker = new BundleTicker(new Runnable() {
            @Override
            public void run() {
                order.add("held steps");
            }
        });
        ticker.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.START));
        assertTrue(order.isEmpty(), "nothing at the tick's start");
        ticker.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END));
        assertEquals(Arrays.asList("held steps", "bundle"), order);
    }

    @Test
    @DisplayName("the mod registers the one bundle ticker with the held steps' tick, and no ticker without it")
    void modWiresHeldSteps() throws java.io.IOException {
        String source = new String(java.nio.file.Files.readAllBytes(new java.io.File(
                "src/main/java/com/mahghuuuls/agenttesttoolkit/AgentTestToolkitMod.java").toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
        String code = source.replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", " ");
        java.util.regex.Matcher tickers = java.util.regex.Pattern.compile("new\\s+BundleTicker\\s*\\(").matcher(code);
        int count = 0;
        while (tickers.find()) {
            count++;
            String after = code.substring(tickers.end(), Math.min(code.length(), tickers.end() + 300));
            assertTrue(after.matches("(?s)\\s*new\\s+Runnable\\s*\\(\\s*\\)\\s*\\{.*?DeferredSends\\.tickGame\\s*\\(\\s*\\).*"),
                    "the bundle ticker runs the held steps' tick first: " + after);
        }
        assertEquals(1, count, "one bundle ticker");
    }
}
