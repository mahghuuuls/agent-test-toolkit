package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ScreenShotHelper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * One burst under way: takes its pictures in their turn, has them written on the picture thread,
 * and ends with its record, its clips and the word to whoever asked. Client thread only; the jobs
 * it gives away touch nothing of the game.
 */
public final class BurstRun {

    static final String REASON_MEMORY = "memoryLimit";
    static final String REASON_NO_PICTURES = "noPictures";
    static final String REASON_STOPPED = "burstStopped";

    /** Told on the client thread. */
    public interface Listener {
        /** One more picture is on the disk. */
        void saved();

        /** What was measured in one picture. */
        void measured(PictureReport report);

        /**
         * The pictures and the clips are done; nothing more comes.
         *
         * @param whole  every picture and every clip was saved
         * @param file   the first picture saved; null when none was
         * @param reason what is missing; null when nothing is
         */
        void ended(boolean whole, String file, String reason, long lastTick);
    }

    private final ScreenshotRequest request;
    private final PictureOptions options;
    private final PictureWriter writer;
    private final Listener listener;
    private final Burst burst;
    private final boolean[] there;
    private final long[] ticks;
    private long lastTick = -1;
    private int writing;
    private String stopReason;
    /** A picture was refused since a block hid its view; the end then says so. */
    private boolean inBlock;
    private boolean ended;

    BurstRun(ScreenshotRequest request, PictureOptions options, PictureWriter writer, Listener listener) {
        this.request = request;
        this.options = options;
        this.writer = writer;
        this.listener = listener;
        this.burst = new Burst(options.getBurst(), options.getEvery());
        this.there = new boolean[options.getBurst()];
        this.ticks = new long[options.getBurst()];
    }

    /** Whether a picture is due at this tick; the first ask starts the burst. */
    public boolean isDue(long tick) {
        return burst.isDue(tick);
    }

    /** Whether every picture had its turn, or the burst was stopped. */
    public boolean isOver() {
        return burst.isOver();
    }

    /**
     * Takes the picture that is due from the frame just drawn.
     *
     * @param record  the picture's record, to which its outcome is added
     * @param refused why this frame cannot be the picture; null when it can
     */
    public void take(Minecraft mc, LogRecord record, long tick, float partialTick, String refused) {
        long late = burst.late(tick);
        int frame = burst.take(tick);
        lastTick = mc.world.getTotalWorldTime();
        ticks[frame - 1] = lastTick;
        record.add("frame", frame).add("dueTick", lastTick - late).add("clientTick", lastTick)
                .addDecimal("partialTick", partialTick).add("lateTicks", late);
        String reason = refused == null ? copy(mc, record, frame) : refused;
        inBlock |= PictureOptions.REASON_IN_BLOCK.equals(refused);
        if (reason != null) {
            ToolkitLog.write(record.add("action", "failed").add("reason", reason));
        }
        endIfDone();
    }

    /** Copies the frame's pixels and gives them to the picture thread; the reason when it cannot. */
    private String copy(Minecraft mc, LogRecord record, int frame) {
        // The copy is as large as the framebuffer's texture where there is one, and as the window where not.
        long bytes = 4 * Math.max((long) mc.displayWidth * mc.displayHeight,
                (long) mc.getFramebuffer().framebufferTextureWidth * mc.getFramebuffer().framebufferTextureHeight);
        if (!writer.hold(bytes)) {
            return REASON_MEMORY;
        }
        BufferedImage image;
        try {
            image = ScreenShotHelper.createScreenshot(mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        } catch (RuntimeException | OutOfMemoryError e) {
            writer.release(bytes);
            return e.getClass().getSimpleName();
        }
        writing++;
        writer.submit(new WritePicture(image, bytes, Pictures.guiScale(), record, frame, new File(mc.gameDir, path(frame))));
        return null;
    }

    private final class WritePicture implements PictureWriter.Job {
        private final BufferedImage image;
        private final long bytes;
        private final int guiScale;
        private final LogRecord record;
        private final int frame;
        private final File file;
        private PictureMeasure measure;

        WritePicture(BufferedImage image, long bytes, int guiScale, LogRecord record, int frame, File file) {
            this.image = image;
            this.bytes = bytes;
            this.guiScale = guiScale;
            this.record = record;
            this.frame = frame;
            this.file = file;
        }

        @Override
        public void work() throws IOException {
            if (options.measures()) {
                measure = Pictures.measure(image, guiScale, options);
            }
            ClipFiles.writePicture(image, file);
        }

        @Override
        public void done(Throwable failed) {
            writer.release(bytes);
            writing--;
            if (failed != null) {
                ToolkitLog.write(record.add("action", "failed").add("reason", failed.getClass().getSimpleName()));
            } else {
                there[frame - 1] = true;
                burst.saved();
                ToolkitLog.write(record.add("action", "saved").add("file", path(frame)));
                listener.saved();
                if (measure != null) {
                    listener.measured(Pictures.write(measure, options, request.getLabel(), request.getRequestTick(),
                            frame));
                }
            }
            endIfDone();
        }
    }

    /** Takes no further picture, such as when the world was left; those already copied are still written. */
    public void stop(String reason) {
        burst.stop();
        if (burst.isStopped()) {
            stopReason = reason;
        }
        endIfDone();
    }

    private void endIfDone() {
        if (ended || !burst.isOver() || writing > 0) {
            return;
        }
        ended = true;
        ToolkitLog.write(Pictures.record(EventType.SCREENSHOT, request.getLabel(), request.getRequestTick())
                .add("action", "burstEnded").add("asked", burst.asked()).add("saved", burst.savedCount())
                .add("failed", burst.asked() - burst.savedCount()).add("maxLateTicks", burst.maxLate())
                .add("reason", stopReason));
        List<String> clips = options.getClips();
        if (clips.isEmpty()) {
            tell("");
        } else if (burst.isStopped() || burst.savedCount() == 0) {
            StringBuilder failed = new StringBuilder();
            for (String format : clips) {
                failed.append(clip(ClipFiles.failed(format,
                        burst.isStopped() ? REASON_STOPPED : REASON_NO_PICTURES)));
            }
            tell(failed.toString());
        } else {
            writeClips(clips);
        }
    }

    private void writeClips(final List<String> clips) {
        final File folder = new File(Minecraft.getMinecraft().gameDir, "screenshots");
        writer.submit(new PictureWriter.Job() {
            private List<ClipFiles.Result> results;

            @Override
            public void work() {
                results = ClipFiles.write(folder, request.baseName(), clips, there, ticks, options.shownMillis(),
                        picture -> ImageIO.read(new File(folder, request.fileName(picture + 1))));
            }

            @Override
            public void done(Throwable stopped) {
                StringBuilder failed = new StringBuilder();
                if (stopped != null) {
                    for (String format : clips) {
                        failed.append(clip(ClipFiles.failed(format, stopped.getClass().getSimpleName())));
                    }
                } else {
                    for (ClipFiles.Result result : results) {
                        failed.append(clip(result));
                    }
                }
                tell(failed.toString());
            }
        });
    }

    /** Writes one clip file's record; gives its word for the report's reason, empty when it was saved. */
    private String clip(ClipFiles.Result result) {
        LogRecord record = Pictures.record(EventType.CLIP, request.getLabel(), request.getRequestTick())
                .add("format", result.format);
        if (result.reason != null) {
            ToolkitLog.write(record.add("action", "failed").add("reason", result.reason));
            return " clip:" + result.format;
        }
        record.add("action", "saved").add("file", "screenshots/" + result.file).add("frames", result.frames)
                .add("missing", result.missing);
        if (result.millis > 0) {
            record.addDecimal("seconds", result.millis / 1000.0);
        }
        record.add("width", result.width).add("height", result.height).add("bytes", result.bytes);
        if (PictureOptions.CLIP_MP4.equals(result.format)) {
            record.add("compressed", true);
        }
        ToolkitLog.write(record);
        return "";
    }

    /** @param clips the words of the clips that failed, each after a space */
    private void tell(String clips) {
        String reason = reason(burst.asked() - burst.savedCount(), burst.asked(), clips, stopReason, inBlock);
        String first = null;
        for (int i = 0; i < there.length && first == null; i++) {
            first = there[i] ? path(i + 1) : null;
        }
        listener.ended(reason.isEmpty(), first, reason.isEmpty() ? null : reason, lastTick);
    }

    /** Why a burst is not whole, empty when it is; that a block hid a view comes last, where a wait looks for it. */
    static String reason(int missing, int asked, String clips, String stopReason, boolean inBlock) {
        return ((missing == 0 ? "" : "missing:" + missing + "/" + asked) + clips
                + (stopReason == null ? "" : " " + stopReason) + (inBlock ? " " + PictureOptions.REASON_IN_BLOCK : ""))
                .trim();
    }

    private String path(int frame) {
        return "screenshots/" + request.fileName(frame);
    }
}
