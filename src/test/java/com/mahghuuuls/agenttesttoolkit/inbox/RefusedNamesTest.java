package com.mahghuuuls.agenttesttoolkit.inbox;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A file that ends as a request but whose name cannot be one is said, once, and left alone. */
class RefusedNamesTest {

    private static final RecordContext.Snapshot CONTEXT = new RecordContext.Snapshot(RecordContext.SERVER, 500L);

    @TempDir
    File dir;

    @BeforeEach
    void reset() {
        ToolkitState.resetForTesting();
        ToolkitLog.startCaptureForTesting();
        InboxGate.open(true, UUID.fromString("00000000-0000-0000-0000-000000000001"), "Dev", CONTEXT);
        InboxPoller.refuseLeftovers(Inbox.COMMAND, new InboxFiles(dir), CONTEXT);
    }

    @AfterEach
    void stop() {
        ToolkitLog.stopCaptureForTesting();
        ToolkitState.resetForTesting();
    }

    private void write(String name) throws Exception {
        Files.write(new File(dir, name).toPath(), "status".getBytes("UTF-8"));
    }

    private void poll() {
        InboxPoller.pollOnce(new InboxFiles(dir), null, null, CONTEXT, true);
    }

    private static List<String> ignored() {
        List<String> found = new ArrayList<String>();
        for (String record : ToolkitLog.capturedForTesting()) {
            if (record.contains("[INBOX]") && record.contains("action=ignored")) {
                found.add(record);
            }
        }
        return found;
    }

    @Test
    @DisplayName("one record for a name with a space, however often the folder is read, and the file stays")
    void onceEach() throws Exception {
        write("my request.req");
        write("note.txt");
        poll();
        poll();
        assertEquals(1, ignored().size());
        String record = ignored().get(0);
        assertTrue(record.contains("file=\"my request.req\"") && record.contains("reason=badName")
                && record.contains("inbox=player"), record);
        assertFalse(record.contains("limitReached"), record);
        assertTrue(new File(dir, "my request.req").isFile());
    }

    @Test
    @DisplayName("at most 100 names are said, and the last record says that the limit is reached")
    void limit() throws Exception {
        for (int i = 0; i < 103; i++) {
            write("bad name " + i + ".req");
        }
        poll();
        poll();
        List<String> records = ignored();
        assertEquals(100, records.size());
        assertFalse(records.get(98).contains("limitReached"));
        assertTrue(records.get(99).contains("limitReached=true"), records.get(99));
    }

    @Test
    @DisplayName("a new opening says the names again")
    void newOpening() throws Exception {
        write("my request.req");
        poll();
        InboxPoller.refuseLeftovers(Inbox.COMMAND, new InboxFiles(dir), CONTEXT);
        poll();
        assertEquals(2, ignored().size());
    }
}
