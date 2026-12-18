package com.mahghuuuls.agenttesttoolkit.clip;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;

/** A GIF that plays without end, written by Java's own writer, each picture with its own 256 colours. */
public final class GifFile {

    private static final String FORMAT = "javax_imageio_gif_image_1.0";

    private GifFile() {
    }

    /** @param shownMillis how long each picture is shown; the format counts in hundredths of a second */
    public static void write(File file, ClipPlan plan, ClipPictures pictures, int shownMillis) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("gif");
        if (!writers.hasNext()) {
            throw new IOException("no GIF writer");
        }
        // Java's stream writes over a longer file without cutting off its end.
        if (file.exists() && !file.delete()) {
            throw new IOException("cannot replace " + file);
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < plan.length(); i++) {
                BufferedImage picture = pictures.at(i);
                writer.writeToSequence(new IIOImage(picture, null, times(writer, picture, shownMillis / 10, i == 0)),
                        null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    private static IIOMetadata times(ImageWriter writer, BufferedImage picture, int hundredths, boolean first)
            throws IOException {
        IIOMetadata data = writer.getDefaultImageMetadata(
                ImageTypeSpecifier.createFromRenderedImage(picture), null);
        IIOMetadataNode root = (IIOMetadataNode) data.getAsTree(FORMAT);
        IIOMetadataNode control = child(root, "GraphicControlExtension");
        control.setAttribute("disposalMethod", "none");
        control.setAttribute("userInputFlag", "FALSE");
        control.setAttribute("transparentColorFlag", "FALSE");
        control.setAttribute("delayTime", Integer.toString(hundredths));
        control.setAttribute("transparentColorIndex", "0");
        if (first) {
            IIOMetadataNode endless = new IIOMetadataNode("ApplicationExtension");
            endless.setAttribute("applicationID", "NETSCAPE");
            endless.setAttribute("authenticationCode", "2.0");
            endless.setUserObject(new byte[] {1, 0, 0});
            child(root, "ApplicationExtensions").appendChild(endless);
        }
        data.setFromTree(FORMAT, root);
        return data;
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        IIOMetadataNode there = (IIOMetadataNode) root.getElementsByTagName(name).item(0);
        if (there != null) {
            return there;
        }
        IIOMetadataNode made = new IIOMetadataNode(name);
        root.appendChild(made);
        return made;
    }
}
