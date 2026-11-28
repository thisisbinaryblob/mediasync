package org.mediasync.ui;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Asynchronous, size-aware image cache. Painting never blocks on disk: the
 * first request returns null and schedules a background load, then repaints.
 *
 * Image loading runs on a small shared pool (not a brand-new thread per
 * request), so scrolling a large library can't spawn thousands of threads.
 */
public final class ImageCache
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("ImageCache");

    private record Key(Path path, int width, int height, long modified) {}

    private final Map<Key, BufferedImage> cache = new LinkedHashMap<>(64, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, BufferedImage> eldest)
        {
            return size() > 240;
        }
    };

    private final Set<Key> loading = new HashSet<>();
    private final Set<Key> failed = new HashSet<>();

    // Bounded pool replaces "new SwingWorker per image" (which uses a shared
    // unbounded pool). Daemon threads so they never block JVM shutdown.
    private final ExecutorService loader = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() / 2),
            new ThreadFactory()
            {
                private int n;
                @Override
                public Thread newThread(Runnable r)
                {
                    Thread t = new Thread(r, "mediasync-image-" + (n++));
                    t.setDaemon(true);
                    return t;
                }
            });

    public BufferedImage get(Path path, int maxWidth, int maxHeight, Runnable onLoaded)
    {
        if (path == null || maxWidth <= 0 || maxHeight <= 0) return null;

        Key key = new Key(path, maxWidth, maxHeight, modified(path));

        synchronized (this)
        {
            BufferedImage cached = cache.get(key);
            if (cached != null) return cached;
            if (failed.contains(key) || !loading.add(key)) return null;
        }

        loader.submit(() ->
        {
            BufferedImage image = null;
            try
            {
                image = loadAndScale(path, maxWidth, maxHeight);
            }
            catch (Throwable t)
            {
                LOG.warning("Image load error " + key.path(),
                        t instanceof Exception ? (Exception) t : new RuntimeException(t));
            }

            synchronized (ImageCache.this)
            {
                loading.remove(key);
                if (image == null)
                {
                    failed.add(key);
                    LOG.warning("Failed to load image %s at %dx%d", key.path(), key.width(), key.height());
                }
                else
                {
                    cache.put(key, image);
                    LOG.debug("Loaded image %s at %dx%d -> %dx%d",
                            key.path(), key.width(), key.height(), image.getWidth(), image.getHeight());
                }
            }

            if (onLoaded != null)
                SwingUtilities.invokeLater(onLoaded);
        });

        return null;
    }

    public void clear()
    {
        synchronized (this)
        {
            cache.clear();
            failed.clear();
        }
    }

    public void shutdown()
    {
        loader.shutdownNow();
    }

    private static long modified(Path path)
    {
        try { return Files.getLastModifiedTime(path).toMillis(); }
        catch (Exception e) { LOG.debug("Could not read mtime for " + path + ": " + e); return 0L; }
    }

    private static BufferedImage loadAndScale(Path path, int maxWidth, int maxHeight)
    {
        try
        {
            // Swing has no built-in SVG; rasterize SVG via JSVG, raster via ImageIO.
            BufferedImage source = SvgImages.isSvg(path)
                    ? SvgImages.read(path, maxWidth, maxHeight)
                    : ImageIO.read(path.toFile());
            if (source == null) return null;

            double scale = Math.min(
                    maxWidth / (double) source.getWidth(),
                    maxHeight / (double) source.getHeight());
            scale = Math.min(scale, 1.0);

            int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
            int height = Math.max(1, (int) Math.round(source.getHeight() * scale));

            BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = scaled.createGraphics();
            try
            {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING,
                        RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(source, 0, 0, width, height, null);
            }
            finally
            {
                g.dispose();
            }
            return scaled;
        }
        catch (Exception e)
        {
            LOG.warning("Could not read/scale image " + path, e);
            return null;
        }
    }
}
