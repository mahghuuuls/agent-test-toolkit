package com.mahghuuuls.agenttesttoolkit.clip;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;

/**
 * The pictures of a clip in the order it shows them, all in one size. Reads them one at a time and
 * keeps only the last, so a long clip needs no more memory than a short one.
 */
public final class ClipPictures {

    /** Where the saved pictures come from. */
    public interface Source {
        BufferedImage read(int picture) throws IOException;
    }

    private final ClipPlan plan;
    private final Source source;
    private final int width;
    private final int height;
    private int lastNumber = -1;
    private BufferedImage last;

    public ClipPictures(ClipPlan plan, Source source, int width, int height) {
        this.plan = plan;
        this.source = source;
        this.width = width;
        this.height = height;
    }

    /** The picture shown at this place; the same one again for a missing picture. */
    public BufferedImage at(int place) throws IOException {
        int number = plan.shownAt(place);
        if (number != lastNumber) {
            last = fitted(source.read(number), width, height);
            lastNumber = number;
        }
        return last;
    }

    /**
     * The picture in this size: cut at the right and bottom when it is at most one pixel larger, so
     * its pixels stay sharp, and otherwise scaled with its shape kept, black beside it.
     */
    static BufferedImage fitted(BufferedImage picture, int width, int height) {
        int wide = picture.getWidth();
        int high = picture.getHeight();
        if (wide == width && high == height && picture.getType() == BufferedImage.TYPE_INT_RGB) {
            return picture;
        }
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = out.createGraphics();
        try {
            if (wide - width >= 0 && wide - width <= 1 && high - height >= 0 && high - height <= 1) {
                pen.drawImage(picture, 0, 0, null);
            } else {
                double scale = Math.min((double) width / wide, (double) height / high);
                // An even or rounded size is a pixel off the exact shape; that pixel is no black line.
                int w = width - wide * scale < 2 ? width : (int) Math.round(wide * scale);
                int h = height - high * scale < 2 ? height : (int) Math.round(high * scale);
                pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                pen.drawImage(picture, (width - w) / 2, (height - h) / 2, w, h, null);
            }
        } finally {
            pen.dispose();
        }
        return out;
    }
}
