package org.mediasync.ui;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Asynchronous, size-aware image cache. Painting never blocks on disk: the
 * first request returns null and schedules a background load, then repaints.
 */
public final class ImageCache
{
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

        new SwingWorker<BufferedImage, Void>()
        {
            @Override
            protected BufferedImage doInBackground()
            {
                return loadAndScale(path, maxWidth, maxHeight);
            }

            @Override
            protected void done()
            {
                BufferedImage image = null;
                try { image = get(); }
                catch (Exception ignored) {}

                synchronized (ImageCache.this)
                {
                    loading.remove(key);
                    if (image == null) failed.add(key);
                    else cache.put(key, image);
                }

                if (onLoaded != null)
                    SwingUtilities.invokeLater(onLoaded);
            }
        }.execute();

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

    private static long modified(Path path)
    {
        try { return Files.getLastModifiedTime(path).toMillis(); }
        catch (Exception ignored) { return 0L; }
    }

    private static BufferedImage loadAndScale(Path path, int maxWidth, int maxHeight)
    {
        try
        {
            BufferedImage source = ImageIO.read(path.toFile());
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
        catch (Exception ignored)
        {
            return null;
        }
    }
}
