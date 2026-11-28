package org.mediasync;


import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.mediasync.Finder;

/**
 * Runs {@code adb} as an external process.
 *
 * <p>Project Loom: output is drained on a cheap virtual thread and async calls
 * run on a virtual-thread-per-task executor, so a caller can fire many adb
 * commands concurrently without tying up platform threads. The synchronous
 * {@link #adb} API is unchanged; {@link #adbAsync} exposes a
 * {@link CompletableFuture}. This class holds no mutable state of its own and
 * is safe to share across threads.</p>
 */
public class Runner
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("Runner");

    // Shared, thread-safe Finder with a cached adb path (no re-scan per call).
    private final Finder finder = new Finder();

    // Virtual threads (Java 21+ / 25): one per task, daemon, no platform-thread cost.
    private static final ExecutorService VIRTUAL = Executors.newVirtualThreadPerTaskExecutor();

    public record RunResult (String output, int exitc)
    {
        public RunResult()
        {
            this("", 0);
        }
    }

    public RunResult adb(String... args)
    {
        return adb(30, args);
    }

    /**
     * Runs adb synchronously. Output is drained on a virtual thread and total
     * time is bounded by {@code timeoutSeconds}; a hung process is destroyed.
     */
    public RunResult adb(long timeoutSeconds, String... args)
    {
        String command = "adb " + String.join(" ", args);
        Process proc = null;
        try
        {
            Optional<String> adbpath = finder.findAdb();

            if (adbpath.isEmpty()) {
                LOG.critical("adb not found, install platform-tools (command: %s)", command);
                System.out.println("Error: adb not found, install platform-tools");
                return new RunResult("adb not found", 1);
            }
            String adb = adbpath.get();
            LOG.debug("Running %s (timeout=%ds)", command, timeoutSeconds);
            String[] cmd = new String[args.length + 1];
            cmd[0] = adb;
            System.arraycopy(args, 0, cmd, 1, args.length);
            proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            final Process process = proc;

            // Drain output on a virtual thread so a full pipe can't deadlock us
            // and `waitFor(timeout)` can actually fire.
            CompletableFuture<String> outputFuture =
                    CompletableFuture.supplyAsync(() -> readAll(process.getInputStream()), VIRTUAL);

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished)
            {
                process.destroyForcibly();
                // destroying closes the stream; don't block forever on the drain
                try { outputFuture.get(1, TimeUnit.SECONDS); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                catch (Exception ignored) { /* best effort */ }
                LOG.error("Timed out after %ds, destroyed forcibly: %s", timeoutSeconds, command);
                return new RunResult("timeout", -2);
            }

            String output;
            try
            {
                output = outputFuture.get();   // process ended -> stream closed -> drain done
            }
            catch (ExecutionException e)
            {
                LOG.error("Failed reading output of " + command, e);
                return new RunResult(e.getMessage(), -1);
            }

            int exitc = process.exitValue();
            if (exitc != 0)
            {
                LOG.warning("Non-zero exit %d for %s; output=%s", exitc, command, abbreviate(output));
            }
            else
            {
                LOG.debug("OK (exit=0) %s", command);
            }
            return new RunResult(output, exitc);
        }
        catch (IOException e)
        {
            LOG.error("ADB failed: " + command, e);
            return new RunResult("ADB failed: " + e.getMessage(), 1);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            if (proc != null) proc.destroyForcibly();
            LOG.warning("Interrupted: " + command, e);
            return new RunResult("interrupted", -3);
        }
        finally
        {
            if (proc != null && proc.isAlive()) proc.destroyForcibly();
        }
    }

    /** Async variant: runs {@link #adb} on a virtual thread. */
    public CompletableFuture<RunResult> adbAsync(String... args)
    {
        return adbAsync(30, args);
    }

    /** Async variant: runs {@link #adb(long, String...)} on a virtual thread. */
    public CompletableFuture<RunResult> adbAsync(long timeoutSeconds, String... args)
    {
        LOG.debug("Submitting async adb %s", String.join(" ", args));
        return CompletableFuture.supplyAsync(() -> adb(timeoutSeconds, args), VIRTUAL);
    }

    private static String readAll(InputStream in)
    {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
        {
            return reader.lines().collect(Collectors.joining("\n"));
        }
        catch (IOException e)
        {
            LOG.warning("Error while draining process output", e);
            throw new UncheckedIOException(e);
        }
    }

    private static String abbreviate(String s)
    {
        if (s == null) return "";
        String oneLine = s.replace('\n', ' ').strip();
        return oneLine.length() <= 200 ? oneLine : oneLine.substring(0, 200) + "...";
    }
}
