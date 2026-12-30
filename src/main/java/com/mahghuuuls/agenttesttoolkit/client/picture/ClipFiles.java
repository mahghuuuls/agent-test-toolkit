package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.clip.ClipPictures;
import com.mahghuuuls.agenttesttoolkit.clip.ClipPlan;
import com.mahghuuuls.agenttesttoolkit.clip.ContactSheet;
import com.mahghuuuls.agenttesttoolkit.clip.GifFile;
import com.mahghuuuls.agenttesttoolkit.clip.Mp4File;
import com.mahghuuuls.agenttesttoolkit.files.FileKeeper;
import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Joins a burst's saved pictures into the files asked, each by itself, so one that fails spoils no other. */
final class ClipFiles {

    /** One file made, or one format that failed, then with a reason alone. */
    static final class Result {
        final String format;
        String reason;
        String file;
        int frames;
        int missing;
        /** How long it plays; 0 for a sheet. */
        long millis;
        int width;
        int height;
        long bytes;

        private Result(String format) {
            this.format = format;
        }
    }

    private ClipFiles() {
    }

    static Result failed(String format, String reason) {
        Result result = new Result(format);
        result.reason = reason;
        return result;
    }

    static void writePicture(BufferedImage image, File file) throws IOException {
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("no folder " + folder);
        }
        boolean whole = false;
        try {
            whole = ImageIO.write(image, "png", file);
        } finally {
            if (!whole) {
                // A part of a picture would look like a whole one.
                file.delete();
            }
        }
        if (!whole) {
            throw new IOException("no PNG writer");
        }
    }

    private static void writePng(BufferedImage image, OutputStream out) throws IOException {
        if (!ImageIO.write(image, "png", out)) {
            throw new IOException("no PNG writer");
        }
    }

    /**
     * Writes the files.
     *
     * @param there       for each picture asked whether it was saved; at least one was
     * @param ticks       for each picture the client tick it shows
     * @param shownMillis how long the video and the GIF show each picture
     */
    static List<Result> write(File folder, String name, List<String> formats, boolean[] there, long[] ticks,
                              int shownMillis, ClipPictures.Source source) {
        List<Result> results = new ArrayList<Result>();
        for (String format : formats) {
            int sheets = PictureOptions.CLIP_SHEET.equals(format) ? ContactSheet.sheets(there.length) : 1;
            for (int sheet = 0; sheet < sheets; sheet++) {
                File file = new File(folder, name + ending(format, sheet));
                try {
                    results.add(one(file, format, sheet, there, ticks, shownMillis, source));
                } catch (IOException | RuntimeException | Error e) {
                    // Errors too: a system that lacks a part of Java's drawing fails one format with one.
                    // A part of a file would look like a whole one.
                    file.delete();
                    results.add(failed(format, e.getClass().getSimpleName()));
                }
            }
        }
        return results;
    }

    private static String ending(String format, int sheet) {
        if (PictureOptions.CLIP_SHEET.equals(format)) {
            return "-sheet" + (sheet == 0 ? "" : Integer.toString(sheet + 1)) + ".png";
        }
        return "." + format;
    }

    private static Result one(File file, String format, int sheet, boolean[] there, long[] ticks, int shownMillis,
                              ClipPictures.Source source) throws IOException {
        Result result = new Result(format);
        result.file = file.getName();
        ClipPlan plan = new ClipPlan(there);
        BufferedImage first = source.read(plan.shownAt(0));
        if (PictureOptions.CLIP_SHEET.equals(format)) {
            BufferedImage drawn = ContactSheet.draw(sheet, there, ticks, source, first.getWidth(), first.getHeight());
            FileKeeper.writeWaiting(file, out -> writePng(drawn, out));
            int from = sheet * ContactSheet.PER_SHEET;
            result.frames = Math.min(ContactSheet.PER_SHEET, there.length - from);
            for (int i = from; i < from + result.frames; i++) {
                result.missing += there[i] ? 0 : 1;
            }
            result.width = drawn.getWidth();
            result.height = drawn.getHeight();
        } else {
            boolean gif = PictureOptions.CLIP_GIF.equals(format);
            int[] size = gif ? ClipPlan.gifSize(first.getWidth(), first.getHeight())
                    : ClipPlan.videoSize(first.getWidth(), first.getHeight());
            ClipPictures pictures = new ClipPictures(plan, source, size[0], size[1]);
            if (gif) {
                FileKeeper.writeWaiting(file, out -> GifFile.write(out, plan, pictures, shownMillis));
            } else {
                int[] shown = new int[plan.length()];
                Arrays.fill(shown, shownMillis);
                FileKeeper.writeWaiting(file, unfinished -> {
                    OutputStream out = new BufferedOutputStream(unfinished, 1 << 16);
                    Mp4File.write(out, size[0], size[1], shown,
                            place -> pictures.at(place).getRGB(0, 0, size[0], size[1], null, 0, size[0]));
                    out.flush();
                });
            }
            result.frames = plan.length();
            result.missing = plan.missing();
            result.millis = (long) plan.length() * shownMillis;
            result.width = size[0];
            result.height = size[1];
        }
        result.bytes = file.length();
        return result;
    }
}
