package org.mediasync;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import java.io.IOException;
import org.mediasync.Adb;

public class Cache
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("Cache");
    private static final String APP_DIR = ".mediasync";
    private final Path root;
    private final Path perDeviceDirectory;
    private final Path asyncdFile;

    public Cache(Adb.Device device) throws IOException 
    {
        this.root = Path.of(System.getProperty("user.home"), APP_DIR);
        String hash = Long.toUnsignedString(fnv1a64(device.serial() + device.manufacturer() + device.version()), 16);
        this.perDeviceDirectory = root.resolve(hash);
        this.asyncdFile = perDeviceDirectory.resolve("asyncd.txt");
        Files.createDirectories(perDeviceDirectory);
        LOG.debug("Cache dir %s (device hash %s)", perDeviceDirectory, hash);
    }

    public Set<String> loadAsyncd() throws IOException
    {
        if (!Files.exists(asyncdFile))
        {
            LOG.debug("No sync index yet at %s; starting empty", asyncdFile);
            return new HashSet<>();
        }
        Set<String> loaded = new HashSet<>(Files.readAllLines(asyncdFile, StandardCharsets.UTF_8));
        LOG.info("Loaded %d already-synced entries from %s", loaded.size(), asyncdFile);
        return loaded;
    }

    public void saveAsyncd(Set<String> asyncd) throws IOException
    {
        Path tmp = asyncdFile.resolveSibling(asyncdFile.getFileName() + ".tmp");
        Files.write(tmp, asyncd, StandardCharsets.UTF_8);
        LOG.info("Saving sync index: %d entries -> %s", asyncd.size(), asyncdFile);

        try {
            Files.move(tmp, asyncdFile, 
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e)
        {
            LOG.warning("Atomic move not supported, falling back to plain move", e);
            Files.move(tmp, asyncdFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (AccessDeniedException e) 
        {
            // реран для залупы под названием "Шиндовс"
            LOG.warning("Access denied moving sync index, retrying...", e);
            for (int i = 0; i < 5; i++)
            {
                try { Thread.sleep(100); } catch (InterruptedException in) 
                { Thread.currentThread().interrupt(); LOG.warning("Interrupted while retrying sync index move"); break; }
                try 
                {
                    Files.move(tmp, asyncdFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    LOG.warning("Sync index move succeeded on retry %d", i + 1);
                    return;
                } catch (AccessDeniedException retryFail) { LOG.warning("Retry " + (i + 1) + " failed", retryFail); }
            }
            LOG.error("Could not move sync index into place after retries", e);
            throw e;    
        }
    }

    public Path devDir() { return perDeviceDirectory; }
    public Path root() { return root; }

    /**
     * Removes stale files left in the per-device cache (for example after a
     * failed move). The sync index is deliberately kept, so this never forces
     * already synced media to be downloaded again.
     */
    public void purgeOlderThan(int days) throws IOException
    {
        if (days <= 0) { LOG.debug("purgeOlderThan(%d): nothing to do", days); return; }
        LOG.debug("Purging cache entries older than %d days", days);

        Instant cutoff = Instant.now().minus(days, ChronoUnit.DAYS);
        try (Stream<Path> files = Files.list(perDeviceDirectory))
        {
            files.filter(Files::isRegularFile)
                    .filter(path -> !"asyncd.txt".equals(path.getFileName().toString()))
                    .filter(path -> {
                        try { return Files.getLastModifiedTime(path).toInstant().isBefore(cutoff); }
                        catch (IOException e) { LOG.warning("Could not read mtime of " + path, e); return false; }
                    })
                    .forEach(path -> {
                        try { Files.deleteIfExists(path); LOG.debug("Purged stale cache file %s", path); }
                        catch (IOException e) { LOG.warning("Could not delete stale cache file " + path, e); }
                    });
        }
    }

    private static long fnv1a64(String s) 
    {
        long h = 0xcbf29ce484222325L;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xff);
            h *= 0x100000001b3L;
        }
        return h;
    }
}
