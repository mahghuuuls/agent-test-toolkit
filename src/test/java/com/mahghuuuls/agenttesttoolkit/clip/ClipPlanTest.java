package com.mahghuuuls.agenttesttoolkit.clip;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which picture a clip shows where, how large it is, the GIF and the sheet. */
class ClipPlanTest {

    private static BufferedImage plain(int width, int height, int color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, color);
            }
        }
        return image;
    }

    private static int at(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) & 0xFFFFFF;
    }

    @Test
    @DisplayName("a missing picture is replaced by the one before it, and before the first by the first")
    void missing() {
        ClipPlan plan = new ClipPlan(new boolean[] {false, true, false, false, true});
        int[] shown = new int[plan.length()];
        for (int i = 0; i < shown.length; i++) {
            shown[i] = plan.shownAt(i);
        }
        assertArrayEquals(new int[] {1, 1, 1, 1, 4}, shown);
        assertEquals(3, plan.missing());
        assertThrows(IllegalArgumentException.class, () -> new ClipPlan(new boolean[2]));
    }

    @Test
    @DisplayName("a video keeps its size where it can, loses an odd edge, and is else scaled in its shape")
    void sizes() {
        assertArrayEquals(new int[] {854, 480}, ClipPlan.videoSize(854, 480));
        assertArrayEquals(new int[] {854, 480}, ClipPlan.videoSize(855, 481));
        assertArrayEquals(new int[] {1920, 1080}, ClipPlan.videoSize(1920, 1080));
        for (int[] large : new int[][] {{2560, 1440}, {3840, 2160}, {1080, 1920}, {5120, 1440}}) {
            int[] size = ClipPlan.videoSize(large[0], large[1]);
            assertTrue(SmallH264.fits(size[0], size[1]));
            assertEquals((double) large[0] / large[1], (double) size[0] / size[1], 0.01);
        }
        assertArrayEquals(new int[] {640, 360}, ClipPlan.gifSize(854, 480));
        assertArrayEquals(new int[] {300, 201}, ClipPlan.gifSize(300, 201), "never larger than the picture");
    }

    @Test
    @DisplayName("an odd edge is cut without touching a pixel; a picture of another shape gets black beside it")
    void fitted() {
        BufferedImage odd = plain(5, 3, 0x112233);
        odd.setRGB(3, 1, 0xFFFFFF);
        BufferedImage cut = ClipPictures.fitted(odd, 4, 2);
        assertEquals(0xFFFFFF, at(cut, 3, 1));
        assertEquals(0x112233, at(cut, 2, 1));
        BufferedImage wide = ClipPictures.fitted(plain(40, 10, 0xFF0000), 20, 20);
        assertEquals(0, at(wide, 10, 1));
        assertEquals(0xFF0000, at(wide, 10, 10));
        BufferedImage scaled = ClipPictures.fitted(plain(1920, 1080, 0xFF0000), 1904, 1070);
        assertEquals(0xFF0000, at(scaled, 0, 0));
        assertEquals(0xFF0000, at(scaled, 1903, 1069), "no black line from the even size");
    }

    @Test
    @DisplayName("the GIF has every picture with its time and plays without end; a held picture is read once")
    void gif(@TempDir File folder) throws IOException {
        ClipPlan plan = new ClipPlan(new boolean[] {true, false, true});
        int[] colors = {0xFF0000, 0, 0x0000FF};
        int[] reads = {0};
        File file = new File(folder, "a.gif");
        ByteArrayOutputStream made = new ByteArrayOutputStream();
        GifFile.write(made, plan, new ClipPictures(plan, number -> {
            reads[0]++;
            return plain(16, 8, colors[number]);
        }, 16, 8), 500);
        Files.write(file.toPath(), made.toByteArray());
        assertEquals(2, reads[0]);
        ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (ImageInputStream in = ImageIO.createImageInputStream(file)) {
            reader.setInput(in);
            assertEquals(3, reader.getNumImages(true));
            assertEquals(0xFF0000, at(reader.read(0), 5, 5));
            assertEquals(0xFF0000, at(reader.read(1), 5, 5));
            assertEquals(0x0000FF, at(reader.read(2), 5, 5));
            for (int i = 0; i < 3; i++) {
                Node root = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                NodeList control = ((IIOMetadataNode) root).getElementsByTagName("GraphicControlExtension");
                assertEquals("50", ((IIOMetadataNode) control.item(0)).getAttribute("delayTime"), "half a second");
                assertEquals(i == 0 ? 1 : 0,
                        ((IIOMetadataNode) root).getElementsByTagName("ApplicationExtension").getLength());
            }
        } finally {
            reader.dispose();
        }
    }

    @Test
    @DisplayName("a sheet has 25 places, a caption above each, and an empty place for a missing picture")
    void sheet() throws IOException {
        assertEquals(1, ContactSheet.sheets(2));
        assertEquals(1, ContactSheet.sheets(25));
        assertEquals(2, ContactSheet.sheets(26));
        assertEquals(4, ContactSheet.sheets(100));
        boolean[] there = {true, false, true, true, true, true};
        long[] ticks = {1200, 0, 1202, 1203, 1204, 1205};
        BufferedImage sheet = ContactSheet.draw(0, there, ticks, number -> plain(854, 480, 0x00FF00 + number), 854, 480);
        assertTrue(sheet.getWidth() <= 1568, "read without being scaled down: " + sheet.getWidth());
        int stepX = (sheet.getWidth() - 4) / 5;
        int stepY = (sheet.getHeight() - 4) / 2;
        assertEquals(0x00FF00, at(sheet, stepX / 2, stepY / 2));
        assertEquals(0, at(sheet, stepX + stepX / 2, stepY / 2), "the missing one");
        assertEquals(0x00FF05, at(sheet, stepX / 2, stepY + stepY / 2), "the sixth starts the second row");
        assertNotEquals(caption(sheet, 0, stepX), caption(sheet, stepX, stepX), "each place has its own text");
        assertTrue(caption(sheet, stepX, stepX).contains("#"), "also the empty one");
    }

    /** The caption's dots as text. */
    private static String caption(BufferedImage sheet, int left, int width) {
        StringBuilder out = new StringBuilder();
        for (int y = 4; y < 18; y += 2) {
            for (int x = left + 4; x < left + width; x += 2) {
                out.append(at(sheet, x, y) == 0xFFFFFF ? '#' : ' ');
            }
            out.append('\n');
        }
        return out.toString();
    }
}
