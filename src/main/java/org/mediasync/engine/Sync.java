package org.mediasync.engine;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import org.mediasync.Cache;
import org.mediasync.Main;
import org.mediasync.Runner;

public class Sync
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("Sync");
    private final FileLister l;
    private final Puller p;
    private final Media m;
    private final Cache c;
    private final String remoteRoot;
    private final Main.Options opt;
    private final Runner runner;

    public Sync(FileLister lis, Puller pul, Media med, Cache cac,
                String rer, Main.Options opts, Runner runner)
    {
        this.l = lis;
        this.p = pul;
        this.m = med;
        this.c = cac;
        this.opt = opts;
        this.remoteRoot = rer;
        this.runner = runner;
    }

    public record SyncResult(
            int total,
            int alreadySynced,
            List<String> copied,
            List<String> skipped,
            List<String> failedPull,
            List<String> failedMove,
            List<String> deleted,
            List<String> failedDelete,
            long durationMillis)
    {
        public static Builder builder() { return new Builder(); }

        public static class Builder
        {
            private int total, alreadySynced;
            private final List<String> copied       = new ArrayList<>();
            private final List<String> skipped      = new ArrayList<>();
            private final List<String> failedPull   = new ArrayList<>();
            private final List<String> failedMove   = new ArrayList<>();
            private final List<String> deleted      = new ArrayList<>();
            private final List<String> failedDelete = new ArrayList<>();
            private long durationMillis;

            public Builder total(int v) { this.total = v; return this; }
            public Builder alreadySynced(int v) { this.alreadySynced = v; return this; }
            public Builder copied(String v) { copied.add(v); return this; }
            public Builder skipped(String v) { skipped.add(v); return this; }
            public Builder failedPull(String v) { failedPull.add(v); return this; }
            public Builder failedMove(String v) { failedMove.add(v); return this; }
            public Builder deleted(String v) { deleted.add(v); return this; }
            public Builder failedDelete(String v) { failedDelete.add(v); return this; }
            public Builder durationMillis(long v) { this.durationMillis = v; return this; }

            public SyncResult build()
            {
                return new SyncResult(total, alreadySynced, copied, skipped,
                        failedPull, failedMove, deleted, failedDelete, durationMillis);
            }
        }

        public String summary()
        {
            return String.format(
                    "total=%d, already=%d, copied=%d, skipped=%d, failedPull=%d, failedMove=%d, deleted=%d, failedDelete=%d, %.1fs",
                    total, alreadySynced, copied.size(), skipped.size(),
                    failedPull.size(), failedMove.size(),
                    deleted.size(), failedDelete.size(), durationMillis / 1000.0);
        }
    }

    public SyncResult sync(ProgressListener progress) throws IOException
    {
        long start = System.currentTimeMillis();
        LOG.info("Sync started: remoteRoot=%s noRecursive=%s deleteAfterSync=%s customLocation=%s",
                remoteRoot, opt.noRecursive(), opt.deleteAfterSync(), opt.customLocation().orElse(null));

        List<String> remote = l.list(remoteRoot, opt.noRecursive());
        LOG.info("Remote scan found %d file(s)", remote.size());
        Set<String> synced = c.loadAsyncd();

        List<String> newFiles = new ArrayList<>();
        for (String path : remote)
            if (!synced.contains(path)) newFiles.add(path);
        LOG.info("%d new file(s) to sync, %d already synced", newFiles.size(), remote.size() - newFiles.size());

        SyncResult.Builder result = SyncResult.builder()
                .total(remote.size())
                .alreadySynced(remote.size() - newFiles.size());

        // ---- Phase 1: pull files in parallel (Loom virtual threads, bounded) ----
        int total = newFiles.size();
        int parallelism = syncParallelism();
        Path cacheRoot = c.devDir();

        List<Callable<Pulled>> tasks = new ArrayList<>(total);
        for (String remotePath : newFiles)
            tasks.add(() -> pullOne(remotePath, cacheRoot));

        List<Pulled> pulled = new ArrayList<>(total);
        // Bounded pool of virtual threads: `newFixedThreadPool(n, virtualFactory)`.
        ThreadFactory virtual = r -> Thread.ofVirtual().unstarted(r);
        ExecutorService pool = Executors.newFixedThreadPool(parallelism, virtual);
        try
        {
            // invokeAll returns futures in task order; get() preserves original order.
            List<Future<Pulled>> futures = pool.invokeAll(tasks);
            for (Future<Pulled> future : futures)
            {
                try { pulled.add(future.get()); }
                catch (ExecutionException e) { throw rethrow(e); }
            }
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            pool.shutdownNow();
            LOG.warning("Sync interrupted while pulling", e);
            throw new IOException("interrupted", e);
        }
        finally
        {
            pool.shutdownNow();
        }

        // ---- Phase 2: commit sequentially, in original order, on this thread ----
        int current = 0;
        for (Pulled pulledOne : pulled)
        {
            current++;
            String remotePath = pulledOne.remotePath();
            String filename = pulledOne.filename();
            Path temp = pulledOne.temp();

            LOG.debug("[%d/%d] %s", current, total, remotePath);
            if (progress != null) progress.onFile(remotePath, current, total);

            if (!pulledOne.ok())
            {
                result.failedPull(remotePath);   // Pull failed already logged
                continue;
            }

            // customLocation: всё в одну папку, без классификации
            Path targetDir;
            if (opt.customLocation().isPresent())
            {
                targetDir = opt.customLocation().get();
            }
            else
            {
                Media.Kind kind = m.classify(filename);
                LOG.debug("Classified %s as %s", filename, kind);
                targetDir = m.targetDir(kind);
                if (targetDir == null)
                {
                    LOG.warning("No target dir for %s (kind=%s), skipping", remotePath, kind);
                    deleteQuietly(temp);
                    result.skipped(remotePath);
                    continue;
                }
            }

            Path target = targetDir.resolve(filename);
            try
            {
                Files.createDirectories(targetDir);
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                LOG.debug("Moved %s -> %s", temp, target);
            }
            catch (IOException io)
            {
                LOG.error("Move failed for " + remotePath + " -> " + target, io);
                deleteQuietly(temp);
                result.failedMove(remotePath);
                continue;
            }

            synced.add(remotePath);
            result.copied(remotePath);

            if (opt.deleteAfterSync())
            {
                Runner.RunResult rm = runner.adb("-s", p.getSerial(),
                        "shell", "rm", remotePath);
                if (rm.exitc() != 0)
                {
                    LOG.error("Remote delete failed (exit=%d) for %s", rm.exitc(), remotePath);
                    result.failedDelete(remotePath);
                }
                else
                {
                    LOG.info("Deleted remote %s", remotePath);
                    result.deleted(remotePath);
                }
            }
        }

        try
        {
            c.saveAsyncd(synced);
        }
        catch (IOException e)
        {
            LOG.error("Failed to persist sync index", e);
            throw e;
        }

        SyncResult built = result.durationMillis(System.currentTimeMillis() - start).build();
        LOG.info("Sync finished: %s", built.summary());
        return built;
    }

    /** Result of phase-1 pulling. {@code temp} is a unique file or null when not ok. */
    private record Pulled(String remotePath, String filename, Path temp, boolean ok) {}

    private Pulled pullOne(String remotePath, Path cacheRoot) throws IOException
    {
        String filename = Path.of(remotePath).getFileName().toString();
        // Unique temp per task -> no cache-file collisions between same-named files.
        Path temp = Files.createTempFile(cacheRoot, safePrefix(filename), ".part");
        boolean ok;
        try
        {
            ok = p.pull(remotePath, temp);
        }
        catch (IOException e)
        {
            deleteQuietly(temp);
            throw e;
        }
        if (!ok)
        {
            deleteQuietly(temp);
            LOG.error("Pull failed for %s", remotePath);
            return new Pulled(remotePath, filename, null, false);
        }
        return new Pulled(remotePath, filename, temp, true);
    }

    private static int syncParallelism()
    {
        int n = Integer.getInteger("mediasync.sync.parallelism", 4);
        return Math.max(1, n);
    }

    private static String safePrefix(String filename)
    {
        String cleaned = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        return cleaned.isEmpty() ? "file" : cleaned;
    }

    private static void deleteQuietly(Path path)
    {
        if (path == null) return;
        try { Files.deleteIfExists(path); }
        catch (IOException e) { LOG.warning("Could not delete temp " + path, e); }
    }

    private static IOException rethrow(ExecutionException e) throws IOException
    {
        Throwable cause = e.getCause();
        if (cause instanceof IOException io) return io;
        if (cause instanceof RuntimeException re) throw re;
        if (cause instanceof Error err) throw err;
        return new IOException(cause == null ? e.getMessage() : cause.getMessage(), cause);
    }

    public interface ProgressListener
    {
        void onFile(String remotePath, int current, int total);
    }
}