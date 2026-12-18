package com.mahghuuuls.agenttesttoolkit.client.picture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The files made of a burst, from made pictures to the disk. */
class ClipFilesTest {

    private static BufferedImage picture(int number) {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_RGB);
        image.setRGB(number, 0, 0xFFFFFF);
        return image;
    }

    @Test
    @DisplayName("each format leaves its file with its own numbers; 30 pictures make two sheets")
    void all(@TempDir File folder) throws IOException {
        boolean[] there = new boolean[30];
        Arrays.fill(there, true);
        there[3] = false;
        List<ClipFiles.Result> results = ClipFiles.write(folder, "a-7", Arrays.asList("mp4", "gif", "sheet"), there,
                new long[30], 500, ClipFilesTest::picture);
        assertEquals(4, results.size());
        String[] names = {"a-7.mp4", "a-7.gif", "a-7-sheet.png", "a-7-sheet2.png"};
        for (int i = 0; i < names.length; i++) {
            ClipFiles.Result result = results.get(i);
            assertNull(result.reason);
            assertEquals(names[i], result.file);
            assertEquals(new File(folder, names[i]).length(), result.bytes);
            assertTrue(result.bytes > 0);
        }
        assertEquals(30, results.get(0).frames);
        assertEquals(1, results.get(0).missing);
        assertEquals(15000, results.get(1).millis);
        assertEquals(64, results.get(1).width);
        assertEquals(25, results.get(2).frames);
        assertEquals(1, results.get(2).missing);
        assertEquals(0, results.get(2).millis);
        assertEquals(5, results.get(3).frames);
        assertEquals(0, results.get(3).missing);
        assertEquals(results.get(3).width, ImageIO.read(new File(folder, names[3])).getWidth());
    }

    @Test
    @DisplayName("a file that fails leaves no part behind and spoils no other")
    void failure(@TempDir File folder) {
        int[] reads = {0};
        // The video reads one picture for its size and then three; its last read fails.
        List<ClipFiles.Result> results = ClipFiles.write(folder, "a-7", Arrays.asList("mp4", "gif"),
                new boolean[] {true, true, true}, new long[3], 50, number -> {
                    if (++reads[0] == 4) {
                        throw new IOException("gone");
                    }
                    return picture(number);
                });
        assertEquals("IOException", results.get(0).reason);
        assertFalse(new File(folder, "a-7.mp4").exists());
        assertNull(results.get(1).reason);
    }

    @Test
    @DisplayName("an error in one format spoils no other, not only an exception")
    void error(@TempDir File folder) {
        int[] reads = {0};
        List<ClipFiles.Result> results = ClipFiles.write(folder, "a-7", Arrays.asList("gif", "mp4"),
                new boolean[] {true, true}, new long[2], 50, number -> {
                    if (++reads[0] == 1) {
                        throw new NoClassDefFoundError("drawing");
                    }
                    return picture(number);
                });
        assertEquals("NoClassDefFoundError", results.get(0).reason);
        assertNull(results.get(1).reason);
    }

    @Test
    @DisplayName("a file written again has nothing left of a longer one")
    void again(@TempDir File folder) throws IOException {
        List<String> formats = Arrays.asList("mp4", "gif", "sheet");
        boolean[] there = {true, true};
        List<ClipFiles.Result> fresh = ClipFiles.write(folder, "a-7", formats, there, new long[2], 50,
                ClipFilesTest::picture);
        for (ClipFiles.Result result : fresh) {
            Files.write(new File(folder, result.file).toPath(), new byte[500000]);
        }
        List<ClipFiles.Result> second = ClipFiles.write(folder, "a-7", formats, there, new long[2], 50,
                ClipFilesTest::picture);
        for (int i = 0; i < fresh.size(); i++) {
            assertEquals(fresh.get(i).bytes, second.get(i).bytes);
            assertEquals(second.get(i).bytes, new File(folder, second.get(i).file).length());
        }
    }
}
