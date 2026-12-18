package com.mahghuuuls.agenttesttoolkit.client.picture;

import com.mahghuuuls.agenttesttoolkit.inbox.PictureOptions;
import com.mahghuuuls.agenttesttoolkit.logging.EventType;
import com.mahghuuuls.agenttesttoolkit.logging.LogRecord;
import com.mahghuuuls.agenttesttoolkit.logging.ToolkitLog;
import com.mahghuuuls.agenttesttoolkit.net.PictureReport;
import com.mahghuuuls.agenttesttoolkit.net.ScreenshotRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraftforge.client.event.ScreenshotEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.awt.image.BufferedImage;

/**
 * What a picture request asks beyond the picture: measures the saved image, writes its records and
 * hands the numbers on for the server. The screenshot taker owns the queue, the frame and the
 * capture, and asks here only for a request with such options.
 */
public final class Pictures {

    static final String REASON_OUTSIDE = "outsidePicture";
    static final String REASON_NO_IMAGE = "noImage";

    /** Told on the client thread once the records are written; null when nothing could be measured. */
    public interface Measured {
        void measured(PictureReport report);
    }

    private final PictureWriter writer = new PictureWriter();
    private BufferedImage kept;

    /** Listens for the image the game is about to save, until {@link #takeKept}. */
    public void keepNext() {
        kept = null;
        MinecraftForge.EVENT_BUS.register(this);
    }

    /** After every other listener: a mod may still paint on the image, which is then saved so. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onScreenshot(ScreenshotEvent event) {
        kept = event.getImage();
    }

    /** The image saved since {@link #keepNext}; null when the game made none or a mod cancelled it. */
    public BufferedImage takeKept() {
        MinecraftForge.EVENT_BUS.unregister(this);
        BufferedImage image = kept;
        kept = null;
        return image;
    }

    /** Starts a burst; the caller has each picture taken in its turn. */
    public BurstRun burst(ScreenshotRequest request, PictureOptions options, BurstRun.Listener listener) {
        return new BurstRun(request, options, writer, listener);
    }

    /**
     * Measures a saved picture on the picture thread, then writes its records and tells.
     *
     * @param image the saved image; null when another mod took the saving over, so there is nothing to measure
     */
    public void measure(ScreenshotRequest request, final BufferedImage image, final Measured told) {
        final PictureOptions options = PictureOptions.parseText(request.getOptions());
        final String label = request.getLabel();
        final long requestTick = request.getRequestTick();
        if (image == null) {
            notMeasured(options, label, requestTick, REASON_NO_IMAGE, told);
            return;
        }
        final int guiScale = guiScale();
        writer.submit(new PictureWriter.Job() {
            private PictureMeasure measure;

            @Override
            public void work() {
                measure = Pictures.measure(image, guiScale, options);
            }

            @Override
            public void done(Throwable failed) {
                if (failed != null) {
                    notMeasured(options, label, requestTick, failed.getClass().getSimpleName(), told);
                    return;
                }
                told.measured(write(measure, options, label, requestTick, 0));
            }
        });
    }

    static int guiScale() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaleFactor();
    }

    static PictureMeasure measure(BufferedImage image, int guiScale, PictureOptions options) {
        int width = image.getWidth();
        int height = image.getHeight();
        return new PictureMeasure(image.getRGB(0, 0, width, height, null, 0, width), width, height, guiScale, options);
    }

    private static void notMeasured(PictureOptions options, String label, long requestTick, String reason,
                                    Measured told) {
        EventType type = options.getRegion() == null ? EventType.PICTURE_COLOR : EventType.PICTURE_REGION;
        ToolkitLog.write(record(type, label, requestTick).add("reason", reason));
        told.measured(null);
    }

    static LogRecord record(EventType type, String label, long requestTick) {
        return LogRecord.of(type).add("side", "CLIENT").add("label", label).add("requestTick", requestTick);
    }

    private static LogRecord record(EventType type, String label, long requestTick, int frame) {
        LogRecord record = record(type, label, requestTick);
        return frame == 0 ? record : record.add("frame", frame);
    }

    /** @param frame the picture's number in its burst; 0 for a single picture */
    static PictureReport write(PictureMeasure measure, PictureOptions options, String label, long requestTick,
                               int frame) {
        PictureReport report = new PictureReport(label, requestTick, options.getTolerance());
        int[] region = measure.region;
        if (region != null) {
            LogRecord record = record(EventType.PICTURE_REGION, label, requestTick, frame);
            if (options.getAnchor() != null) {
                int[] asked = options.getRegion();
                record.add("anchor", options.getAnchor())
                        .add("asked", four(asked[0], asked[1], asked[2], asked[3]));
            }
            // The place in the picture, also with an anchor, and the size it was worked out from, so
            // the same test at two window sizes can be compared from the records alone.
            record.add("gui", four(region[0], region[1], region[2], region[3]))
                    .add("pictureGui", measure.guiWidth + "," + measure.guiHeight)
                    .add("picturePx", measure.width + "," + measure.height);
            if (measure.outside) {
                ToolkitLog.write(record.add("reason", REASON_OUTSIDE).add("guiScale", measure.guiScale));
                return report;
            }
            ToolkitLog.write(record.add("px", four(measure.area[0], measure.area[1], measure.area[2], measure.area[3]))
                    .add("guiScale", measure.guiScale)
                    .add("average", PictureOptions.colorText(measure.average))
                    .add("hash", measure.hash));
            report.setHash(measure.hash);
        }
        int scale = measure.guiScale;
        for (PictureMeasure.Found one : measure.found) {
            LogRecord record = record(EventType.PICTURE_COLOR, label, requestTick, frame)
                    .add("color", PictureOptions.colorText(one.color))
                    .add("tolerance", options.getTolerance())
                    .add("count", one.count);
            String boxGui = "";
            if (one.count > 0) {
                boxGui = four(one.left / scale, one.top / scale, one.right / scale, one.bottom / scale);
                record.add("boxPx", four(one.left, one.top, one.right, one.bottom)).add("boxGui", boxGui)
                        .add("solid", one.isSolid());
            }
            ToolkitLog.write(record.add("guiScale", scale));
            report.addColor(one.color, one.count, boxGui);
        }
        return report;
    }

    private static String four(int a, int b, int c, int d) {
        return a + "," + b + "," + c + "," + d;
    }
}
