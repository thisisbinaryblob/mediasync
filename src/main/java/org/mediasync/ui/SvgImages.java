package org.mediasync.ui;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Rasterizes SVG into a {@link BufferedImage} using JSVG, a small fast SVG
 * implementation (no Apache Batik, not a full scripted SVG engine).
 *
 * <p>Plain Swing has no built-in SVG rendering; {@code ImageIO} has no SVG
 * {@code ImageReader}. This is a thin adapter. {@link SVGLoader} is not
 * guaranteed thread-safe, so a fresh loader is created per call.</p>
 */
public final class SvgImages
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("SvgImages");

    private SvgImages() {}

    public static boolean isSvg(Path path)
    {
        return path != null && isSvgName(path.getFileName() == null ? "" : path.getFileName().toString());
    }

    public static boolean isSvgName(String name)
    {
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(".svg");
    }

    /** Rasterize a local SVG file scaled to fit {@code maxWidth}x{@code maxHeight}. */
    public static BufferedImage read(Path path, int maxWidth, int maxHeight)
    {
        if (path == null) return null;
        try
        {
            return read(path.toUri().toURL(), maxWidth, maxHeight);
        }
        catch (MalformedURLException e)
        {
            LOG.warning("Bad SVG path " + path, e);
            return null;
        }
    }

    /** Rasterize SVG from a URL (e.g. a classpath resource) scaled to fit. */
    public static BufferedImage read(URL url, int maxWidth, int maxHeight)
    {
        if (url == null) return null;
        try
        {
            SVGDocument document = new SVGLoader().load(url);
            if (document == null)
            {
                LOG.warning("JSVG returned null document for %s", url);
                return null;
            }
            return rasterize(document, maxWidth, maxHeight);
        }
        catch (RuntimeException e)
        {
            LOG.warning("Could not rasterize SVG " + url, e);
            return null;
        }
    }

    /** Rasterize SVG from a classpath resource. */
    public static BufferedImage readResource(Class<?> owner, String resource, int maxWidth, int maxHeight)
    {
        URL url = owner.getResource(resource);
        if (url == null)
        {
            LOG.warning("SVG resource not found: %s", resource);
            return null;
        }
        return read(url, maxWidth, maxHeight);
    }

    private static BufferedImage rasterize(SVGDocument document, int maxWidth, int maxHeight)
    {
        int targetW = Math.max(1, maxWidth);
        int targetH = Math.max(1, maxHeight);

        float intrinsicW = document.size() == null ? -1f : document.size().width;
        float intrinsicH = document.size() == null ? -1f : document.size().height;

        int outW = targetW;
        int outH = targetH;
        if (intrinsicW > 0 && intrinsicH > 0)
        {
            double scale = Math.min(targetW / intrinsicW, targetH / intrinsicH);
            outW = Math.max(1, (int) Math.round(intrinsicW * scale));
            outH = Math.max(1, (int) Math.round(intrinsicH * scale));
        }

        BufferedImage image = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try
        {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            document.render(null, g, new ViewBox(0, 0, outW, outH));
        }
        finally
        {
            g.dispose();
        }
        return image;
    }
}
