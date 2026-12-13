package com.mahghuuuls.agenttesttoolkit.logging;

import net.minecraftforge.fml.common.thread.SidedThreadGroups;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every {@code ERROR} carries {@code side} where every record has it, first: the side of the thread
 * that wrote it. A thread Forge started in its server group is the server's and one in its client
 * group the client's; any other thread takes the side of the process, a client or a dedicated server.
 */
class ErrorSideTest {

    @BeforeEach
    void setUp() {
        ToolkitLog.startCaptureForTesting();
    }

    @AfterEach
    void tearDown() {
        ToolkitLog.stopCaptureForTesting();
        RecordContext.setPhysicalClient(false);
    }

    /** The one record an error written on a thread of this group gives. */
    private static String errorOn(ThreadGroup group) throws InterruptedException {
        final AtomicReference<String> side = new AtomicReference<String>();
        Thread thread = new Thread(group, new Runnable() {
            @Override
            public void run() {
                side.set(ToolkitLog.errorRecord("m", "d").render());
            }
        }, "side probe");
        thread.start();
        thread.join();
        return side.get();
    }

    @Test
    @DisplayName("an error leads with side, then the message and detail it always had")
    void sideFirst() {
        ToolkitLog.error("Something failed", "detail text");
        ToolkitLog.error("No detail");
        List<String> records = ToolkitLog.capturedForTesting();
        assertEquals("[DevToolkit][ERROR] side=SERVER message=\"Something failed\" detail=\"detail text\"", records.get(0));
        assertEquals("[DevToolkit][ERROR] side=SERVER message=\"No detail\"", records.get(1));
    }

    @Test
    @DisplayName("Forge's server and client thread groups decide first, whatever the process")
    void sidedThreads() throws InterruptedException {
        RecordContext.setPhysicalClient(true);
        assertEquals("[DevToolkit][ERROR] side=SERVER message=m detail=d", errorOn(SidedThreadGroups.SERVER));
        RecordContext.setPhysicalClient(false);
        assertEquals("[DevToolkit][ERROR] side=CLIENT message=m detail=d", errorOn(SidedThreadGroups.CLIENT));
    }

    @Test
    @DisplayName("any other thread is the client's in a client and the server's in a dedicated server")
    void otherThreads() {
        assertEquals("SERVER", RecordContext.currentThreadSide());
        RecordContext.setPhysicalClient(true);
        assertEquals("CLIENT", RecordContext.currentThreadSide());
        ToolkitLog.error("On the client thread");
        assertEquals("[DevToolkit][ERROR] side=CLIENT message=\"On the client thread\"",
                ToolkitLog.capturedForTesting().get(0));
    }
}
