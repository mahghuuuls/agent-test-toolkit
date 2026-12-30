package com.mahghuuuls.agenttesttoolkit.files;

import com.mahghuuuls.agenttesttoolkit.clip.ClipPictures;
import com.mahghuuuls.agenttesttoolkit.clip.ClipPlan;
import com.mahghuuuls.agenttesttoolkit.clip.GifFile;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxRequest;
import com.mahghuuuls.agenttesttoolkit.inbox.InboxResult;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileKeeperTest {

    private static final class FakeDisk implements FileKeeper.Disk {
        final Map<String, String> files = new HashMap<String, String>();
        final List<String> history = new ArrayList<String>();
        final Set<String> refused = new HashSet<String>();
        int writes;

        @Override
        public void write(Path file, byte[] bytes) throws IOException {
            writes++;
            refuse(file);
            files.put(name(file), new String(bytes, StandardCharsets.UTF_8));
        }

        @Override
        public OutputStream open(Path file) throws IOException {
            refuse(file);
            return new ByteArrayOutputStream() {
                @Override
                public void close() {
                    files.put(name(file), new String(toByteArray(), StandardCharsets.UTF_8));
                }
            };
        }

        @Override
        public void replace(Path from, Path to) throws IOException {
            refuse(to);
            String content = files.remove(name(from));
            files.put(name(to), content);
            history.add(name(to) + "=" + content);
        }

        @Override
        public void delete(Path file) throws IOException {
            refuse(file);
            files.remove(name(file));
        }

        private void refuse(Path file) throws IOException {
            if (refused.contains(name(file))) {
                throw new IOException("held");
            }
        }

        private static String name(Path file) {
            return file.getFileName().toString();
        }
    }

    private final FakeDisk disk = new FakeDisk();
    private final long[] now = {1_000L};
    private final FileKeeper keeper = new FileKeeper(disk, () -> now[0], millis -> now[0] += millis);

    private void add(String name, String content) {
        keeper.add(new File(name), content.getBytes(StandardCharsets.UTF_8), "lost", false, null);
    }

    private void addLatest(String name, String content) {
        keeper.add(new File(name), content == null ? null : content.getBytes(StandardCharsets.UTF_8), "lost", true, null);
    }

    private void ticks(int count) {
        for (int i = 0; i < count; i++) {
            now[0] += 50;
            keeper.tick();
        }
    }

    @Test
    @DisplayName("A free file is there at once")
    void atOnce() {
        add("a.json", "1");
        assertEquals("1", disk.files.get("a.json"));
        assertFalse(keeper.waits(new File("a.json")));
        assertFalse(disk.files.containsKey("a.json.tmp"));
    }

    @Test
    @DisplayName("A held file is written when it is free again, its content written once")
    void afterAWhile() {
        disk.refused.add("a.json");
        add("a.json", "1");
        ticks(60);
        assertNull(disk.files.get("a.json"));
        assertTrue(keeper.waits(new File("a.json")));
        disk.refused.clear();
        ticks(5);
        assertEquals("1", disk.files.get("a.json"));
        assertEquals(1, disk.writes, "a program that opens every changed file must not be woken again");
    }

    @Test
    @DisplayName("A held temporary file is tried again too")
    void heldTemporary() {
        disk.refused.add("a.json.tmp");
        add("a.json", "1");
        disk.refused.clear();
        ticks(5);
        assertEquals("1", disk.files.get("a.json"));
    }

    @Test
    @DisplayName("Contents of one file keep their order, and another file does not wait for them")
    void order() {
        disk.refused.add("a.json");
        add("a.json", "1");
        add("a.json", "2");
        add("b.json", "3");
        assertEquals("3", disk.files.get("b.json"));
        disk.refused.clear();
        ticks(5);
        assertEquals(java.util.Arrays.asList("b.json=3", "a.json=1", "a.json=2"), disk.history);
    }

    @Test
    @DisplayName("A newer status replaces the waiting one, and a removal drops it")
    void latest() {
        disk.refused.add("status.json");
        addLatest("status.json", "1");
        addLatest("status.json", "2");
        disk.refused.clear();
        ticks(5);
        assertEquals(java.util.Arrays.asList("status.json=2"), disk.history);
        disk.refused.add("status.json");
        addLatest("status.json", "3");
        addLatest("status.json", null);
        disk.refused.clear();
        ticks(5);
        assertNull(disk.files.get("status.json"));
        assertEquals(1, disk.history.size());
    }

    @Test
    @DisplayName("An answer that names a file comes after that file, or when that file is given up")
    void afterTheNamedFile() {
        disk.refused.add("result.json");
        add("result.json", "1");
        keeper.add(new File("answer.json"), new byte[] {'2'}, "lost", false, new File("result.json"));
        ticks(5);
        assertNull(disk.files.get("answer.json"));
        disk.refused.clear();
        ticks(6);
        assertEquals(java.util.Arrays.asList("result.json=1", "answer.json=2"), disk.history);

        disk.refused.add("result.json");
        add("result.json", "3");
        keeper.add(new File("answer.json"), new byte[] {'4'}, "lost", false, new File("result.json"));
        ticks(210);
        assertEquals("4", disk.files.get("answer.json"));

        add("result.json", "5");
        keeper.add(new File("answer.json"), new byte[] {'6'}, "lost", false, new File("result.json"));
        keeper.drain(FileKeeper.DRAIN_MILLIS);
        assertEquals("6", disk.files.get("answer.json"));
    }

    @Test
    @DisplayName("After ten seconds it gives up, cleans up, and writes the next one")
    void givesUp() {
        disk.refused.add("a.json");
        add("a.json", "1");
        ticks(195);
        assertTrue(keeper.waits(new File("a.json")));
        add("a.json", "2");
        ToolkitLog.startCaptureForTesting();
        try {
            ticks(10);
            assertEquals(1, ToolkitLog.capturedForTesting().size());
            String record = ToolkitLog.capturedForTesting().get(0);
            assertTrue(record.contains("[ERROR]") && record.contains("message=lost") && record.contains("a.json: ")
                    && record.contains("held"), record);
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
        assertTrue(keeper.waits(new File("a.json")), "the second has its own ten seconds");
        disk.refused.clear();
        ticks(5);
        assertEquals(java.util.Arrays.asList("a.json=2"), disk.history);
        assertFalse(disk.files.containsKey("a.json.tmp"));
        assertFalse(keeper.waits(new File("a.json")));
    }

    @Test
    @DisplayName("A tick after a long stop tries once more before it gives up")
    void afterAStall() {
        disk.refused.add("a.json");
        add("a.json", "1");
        disk.refused.clear();
        now[0] += 60_000;
        keeper.tick();
        assertEquals("1", disk.files.get("a.json"));
    }

    @Test
    @DisplayName("The stop waits at most two seconds for all files together, and less when they are done")
    void drain() {
        disk.refused.add("a.json");
        disk.refused.add("b.json");
        add("a.json", "1");
        add("b.json", "2");
        long start = now[0];
        keeper.drain(FileKeeper.DRAIN_MILLIS);
        assertEquals(2_000L, now[0] - start);
        assertFalse(keeper.waits(new File("a.json")));
        assertFalse(keeper.waits(new File("b.json")));
        start = now[0];
        keeper.drain(FileKeeper.DRAIN_MILLIS);
        assertEquals(0L, now[0] - start);
    }

    @Test
    @DisplayName("a body that ends with an error leaves no unfinished file")
    void bodyWithError() {
        assertThrows(NoClassDefFoundError.class, () -> keeper.waitFor(new File("a.gif"), out -> {
            throw new NoClassDefFoundError("drawing");
        }));
        assertTrue(disk.files.isEmpty(), disk.files.toString());
    }

    @Test
    @DisplayName("A closing game names what is still held before its last tries, since the log may end during them")
    void saidAtTheClose() {
        disk.refused.add("a.json");
        add("a.json", "1");
        add("b.json", "2");
        ToolkitLog.startCaptureForTesting();
        try {
            keeper.sayWaiting();
            assertEquals(1, ToolkitLog.capturedForTesting().size(), String.valueOf(ToolkitLog.capturedForTesting()));
            assertTrue(ToolkitLog.capturedForTesting().get(0).contains("a.json: still held by another program"));
        } finally {
            ToolkitLog.stopCaptureForTesting();
        }
        disk.refused.clear();
        keeper.drain(FileKeeper.DRAIN_MILLIS);
        assertEquals("1", disk.files.get("a.json"));
    }

    @Test
    @DisplayName("Large content waits for its temporary file too, and is made only once")
    void heldTemporaryOfLargeContent() throws Exception {
        disk.refused.add("a.mp4.tmp");
        int[] made = new int[1];
        FileKeeper slow = new FileKeeper(disk, () -> now[0], millis -> {
            now[0] += millis;
            if (now[0] > 4_000L) {
                disk.refused.clear();
            }
        });
        slow.waitFor(new File("a.mp4"), out -> out.write('0' + ++made[0]));
        assertEquals(1, made[0]);
        assertEquals("1", disk.files.get("a.mp4"));
    }

    @Test
    @DisplayName("Many held files share a small part of each tick, and each one gets its turn")
    void budget() {
        FileKeeper[] slow = new FileKeeper[1];
        slow[0] = new FileKeeper(new FileKeeper.Disk() {
            @Override
            public OutputStream open(Path file) throws IOException {
                throw new IOException("held");
            }

            @Override
            public void write(Path file, byte[] bytes) throws IOException {
                now[0] += 1;
                disk.write(file, bytes);
            }

            @Override
            public void replace(Path from, Path to) throws IOException {
                now[0] += 1;
                disk.replace(from, to);
            }

            @Override
            public void delete(Path file) throws IOException {
                disk.delete(file);
            }
        }, () -> now[0], millis -> now[0] += millis);
        for (int i = 0; i < 100; i++) {
            disk.refused.add(i + ".json");
            slow[0].add(new File(i + ".json"), new byte[] {'1'}, "lost", false, null);
        }
        disk.refused.clear();
        now[0] += 1_000;
        for (int tick = 0; tick < 25; tick++) {
            long start = now[0];
            slow[0].tick();
            assertTrue(now[0] - start <= 6, "one tick used " + (now[0] - start) + " ms");
            now[0] += 50;
        }
        assertEquals(100, disk.history.size());
    }

    @Test
    @DisplayName("Large content is not moved into place when writing it failed")
    void failedBody(@TempDir File folder) {
        File target = new File(folder, "clip.mp4");
        assertThrows(IOException.class, () -> FileKeeper.writeWaiting(target, file -> {
            file.write(1);
            throw new IOException("disk full");
        }));
        assertEquals(0, folder.list().length);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("Another program holds an answer, a status and a clip for three seconds: all are there afterwards")
    void heldByAnotherProgram(@TempDir File folder) throws Exception {
        File answer = old(folder, "r1.result.json");
        File status = old(folder, "status.json");
        File clip = old(folder, "clip.mp4");
        List<Process> holders = new ArrayList<Process>();
        for (File file : new File[] {answer, status, clip}) {
            holders.add(FileHolder.hold(file, 3_000L));
        }
        long longest = timed(() -> InboxResult.done(InboxRequest.parse("r1", "client close")).writeTo(folder));
        longest = Math.max(longest, timed(() -> FileKeeper.keepLatest(status, new byte[] {'2'}, "lost")));
        assertEquals("old", read(answer), "the holder did not hold");
        IOException[] failed = new IOException[1];
        Thread worker = new Thread(() -> {
            try {
                FileKeeper.writeWaiting(clip, file -> file.write('3'));
            } catch (IOException e) {
                failed[0] = e;
            }
        });
        worker.start();
        long end = System.currentTimeMillis() + 9_000L;
        while ((FileKeeper.isWaiting(answer) || FileKeeper.isWaiting(status)) && System.currentTimeMillis() < end) {
            Thread.sleep(50);
            // As the game's ticks do it.
            longest = Math.max(longest, timed(() -> new FileTicker().onClientTick(
                    new TickEvent.ClientTickEvent(TickEvent.Phase.END))));
        }
        worker.join(9_000L);
        for (Process holder : holders) {
            holder.waitFor();
        }
        assertTrue(read(answer).contains("\"outcome\": \"done\""), read(answer));
        assertEquals("2", read(status));
        assertNull(failed[0]);
        assertEquals("3", read(clip));
        assertTrue(longest <= 50L, "a tick took " + longest + " ms");
        assertEquals(3, folder.list().length, "no temporary file is left");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("A program that opens a clip's unfinished file before the first byte does not lose the GIF")
    void unfinishedGifHeld(@TempDir File folder) throws Exception {
        File clip = new File(folder, "clip.gif");
        ClipPlan plan = new ClipPlan(new boolean[] {true, true});
        ClipPictures pictures = new ClipPictures(plan,
                number -> new BufferedImage(16, 8, BufferedImage.TYPE_INT_RGB), 16, 8);
        FileKeeper.writeWaiting(clip, out -> {
            try {
                FileHolder.hold(new File(folder, "clip.gif.tmp"), 1_000L);
            } catch (Exception e) {
                throw new IOException(e);
            }
            GifFile.write(out, plan, pictures, 100);
        });
        assertEquals(16, ImageIO.read(clip).getWidth());
        assertEquals(1, folder.list().length);
    }

    @Test
    @DisplayName("A thousand answers while a program opens each new file at once")
    void thousandAnswers(@TempDir File folder) throws Exception {
        AtomicBoolean stop = new AtomicBoolean();
        int[] opened = new int[1];
        Thread scanner = new Thread(() -> {
            Set<String> seen = new HashSet<String>();
            while (!stop.get()) {
                String[] names = folder.list();
                for (String name : names == null ? new String[0] : names) {
                    if (seen.add(name)) {
                        try (FileInputStream in = new FileInputStream(new File(folder, name))) {
                            opened[0]++;
                            Thread.sleep(1);
                        } catch (IOException | InterruptedException gone) {
                            // Renamed before it was opened: the next name.
                        }
                    }
                }
            }
        });
        scanner.start();
        try {
            for (int i = 0; i < 1_000; i++) {
                FileKeeper.keep(new File(folder, i + ".json"), ("answer " + i).getBytes(StandardCharsets.UTF_8), "lost");
                if (i % 20 == 0) {
                    Thread.sleep(10);
                    FileKeeper.tickGame();
                }
            }
            long end = System.currentTimeMillis() + 9_000L;
            boolean waiting = true;
            while (waiting && System.currentTimeMillis() < end) {
                Thread.sleep(20);
                FileKeeper.tickGame();
                waiting = false;
                for (int i = 0; i < 1_000; i++) {
                    waiting |= FileKeeper.isWaiting(new File(folder, i + ".json"));
                }
            }
        } finally {
            stop.set(true);
            scanner.join();
        }
        assertTrue(opened[0] > 0, "the scanner opened nothing");
        for (int i = 0; i < 1_000; i++) {
            assertEquals("answer " + i, read(new File(folder, i + ".json")));
        }
    }

    private static File old(File folder, String name) throws IOException {
        File file = new File(folder, name);
        Files.write(file.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static long timed(Runnable work) {
        long start = System.nanoTime();
        work.run();
        return (System.nanoTime() - start) / 1_000_000L;
    }
}
