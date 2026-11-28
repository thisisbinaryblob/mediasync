package org.mediasync;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Log
{
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final int QUEUE_CAPACITY = 8192;

    private record Entry(LogLevel level, String component, String message) {}

    private static final BlockingQueue<Entry> QUEUE = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
    private static final List<LogSink> SINKS = new CopyOnWriteArrayList<>();
    private static final Map<String, Logger> INSTANCES = new ConcurrentHashMap<>();
    private static volatile LogLevel minLevel = LogLevel.DEBUG;
    private static final AtomicBoolean WORKER_STARTED = new AtomicBoolean(false);
    private static volatile boolean running = true;

    static
    {
        Thread writer = new Thread(Log::drainLoop, "mediasync-log");
        writer.setDaemon(true);
        writer.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running = false;
            writer.interrupt();
            try { writer.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }, "mediasync-log-shutdown"));

        // Make sure logs are actually visible by default; callers can still add
        // more sinks or remove this one.
        installDefaultSinks();
    }

    private Log() {}

    /**
     * Registers the console sink exactly once, plus a file sink appending to
     * {@code ~/.mediasync/mediasync.log}. Safe to call repeatedly and safe to
     * call before any output stream reconfiguration (the console sink reads
     * System.out / System.err lazily at write time).
     */
    public static void installDefaultSinks()
    {
        if (!SINKS.isEmpty()) return;
        addConsoleSink();
        try
        {
            String home = System.getProperty("user.home");
            if (home != null && !home.isEmpty())
                addFileSink(java.nio.file.Path.of(home, ".mediasync", "mediasync.log"));
        }
        catch (IOException e) { System.err.println("could not open log file: " + e); }
    }

    /** Convenience: console + append to a log file. */
    public static void installDefaultSinks(java.nio.file.Path logFile)
    {
        if (SINKS.isEmpty())
        {
            addConsoleSink();
            try { addFileSink(logFile); }
            catch (IOException e) { System.err.println("could not open log file " + logFile + ": " + e); }
        }
    }

    public static Logger get(String component)
    {
        return INSTANCES.computeIfAbsent(component, Logger::new);
    }

    public static void setMinLevel(LogLevel level)
    {
        minLevel = level;
    }

    public static void addSink(LogSink sink)
    {
        SINKS.add(sink);
    }

    public static void removeSink(LogSink sink)
    {
        SINKS.remove(sink);
        if (sink instanceof AutoCloseable closeable)
        {
            try { closeable.close(); } catch (Exception e) { System.err.println("log sink close failed: " + e); }
        }
    }

    public static void addConsoleSink()
    {
        addSink((level, comp, msg) -> {
            String ln = format(level, comp, msg);
            if (level.value >= LogLevel.WARN.value) System.err.println(ln);
            else System.out.println(ln);
        });
    }

    public static void addFileSink(Path pat) throws IOException
    {
        Path absolute = pat.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);

        Writer wrt = new BufferedWriter(Files.newBufferedWriter(
          absolute,
          java.nio.charset.StandardCharsets.UTF_8,
          java.nio.file.StandardOpenOption.CREATE,
          java.nio.file.StandardOpenOption.APPEND));

        LogSink sink = new LogSink()
        {
          @Override
          public void write(LogLevel level, String comp, String msg)
          {
            try
            {
              wrt.write(format(level, comp, msg));
              wrt.write(System.lineSeparator());
              wrt.flush();
            }
            catch (IOException ioe)
            {
              System.err.println("log file write failed: " + ioe.getCause());
            }
          }

          @Override
          public void close() throws Exception
          {
            wrt.flush();
            wrt.close();
          }
        };

        addSink(sink);
    }

    private static void drainLoop()
    {
        while (running || !QUEUE.isEmpty())
        {
            try
            {
                Entry entry = QUEUE.poll(250, TimeUnit.MILLISECONDS);
                if (entry == null) continue;

                for (LogSink sink : SINKS)
                {
                    try { sink.write(entry.level, entry.component, entry.message);}
                    catch (Exception ignored) {}
                }
            }
            catch (InterruptedException ie)
            {
              Thread.currentThread().interrupt();
              if (!running) return;
            }
        }
    }

    private static String format(LogLevel level, String comp, String msg)
    {
        return String.format("%s [%s] %-12s %s",
            LocalTime.now().format(FMT),
            level.tag,
            comp,
            msg);
    }

    private static void submit(LogLevel level, String msg)
    {
        if (level.value < minLevel.value) return;

        Entry entry = new Entry(level, "?", msg);
        offer(entry);
    }

    private static void offer(Entry entry)
    {
        if (!QUEUE.offer(entry))
        {
            System.err.println("log queue full, droppin': " + entry.message);
        }
    }

    public static final class Logger
    {
        private final String component;

        Logger(String component)
        {
            this.component = component;
        }

        private void log(LogLevel level, String msg)
        {
            if (level.value < minLevel.value) return;
            offer(new Entry(level, component, msg));
        }

        public void debug(String msg) { log(LogLevel.DEBUG, msg); }
        public void debug(String fmt, Object... a)
        {
            if (LogLevel.DEBUG.value < minLevel.value) return;
            log(LogLevel.DEBUG, String.format(fmt, a));
        }

        public void info(String msg) { log(LogLevel.INFO, msg); }
        public void info(String fmt, Object... a)
        {
            if (LogLevel.INFO.value < minLevel.value) return;
            log(LogLevel.INFO, String.format(fmt, a));
        }

        public void warning(String msg) { log(LogLevel.WARN, msg); }
        public void warning(String fmt, Object... a)
        {
            if (LogLevel.WARN.value < minLevel.value) return;
            log(LogLevel.WARN, String.format(fmt, a));
        }
        public void warning(String msg, Throwable t)
        {
            log(LogLevel.WARN, msg + " - " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }

        public void error(String msg) { log(LogLevel.ERROR, msg); }
        public void error(String fmt, Object... a)
        {
            if (LogLevel.ERROR.value < minLevel.value) return;
            log(LogLevel.ERROR, String.format(fmt, a));
        }
        public void error(String msg, Throwable t)
        {
            log(LogLevel.ERROR, msg + " - " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }

        public void fatal(String msg) { log(LogLevel.FATAL, msg); }
        public void fatal(String fmt, Object... a)
        {
            if (LogLevel.FATAL.value < minLevel.value) return;
            log(LogLevel.FATAL, String.format(fmt, a));
        }
        public void fatal(String msg, Throwable t)
        {
            log(LogLevel.FATAL, msg + " - " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }

        public void success(String msg) { log(LogLevel.SUCCESS, msg); }
        public void success(String fmt, Object... a)
        {
            if (LogLevel.SUCCESS.value < minLevel.value) return;
            log(LogLevel.SUCCESS, String.format(fmt, a));
        }

        public void critical(String msg) { log(LogLevel.CRITICAL, msg); }
        public void critical(String fmt, Object... a)
        {
            if (LogLevel.CRITICAL.value < minLevel.value) return;
            log(LogLevel.CRITICAL, String.format(fmt, a));
        }

        public void alert(String msg) { log(LogLevel.ALERT, msg); }
        public void alert(String fmt, Object... a)
        {
            if (LogLevel.ALERT.value < minLevel.value) return;
            log(LogLevel.ALERT, String.format(fmt, a));
        }
    }
}
