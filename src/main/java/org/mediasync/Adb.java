package org.mediasync;

import org.mediasync.Runner;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Adb
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("Adb");
    Runner adbRunner = new Runner();
    private static final Pattern PROP = Pattern.compile("^\\[(.+?)]: \\[(.*)]$");
    private static final Pattern MEM_TOTAL = Pattern.compile("^MemTotal:\\s+(\\d+)\\s+kB$");

    public record Device (
        String model,
        String manufacturer,
        String serial,
        String version,
        int sdk,
        long storageTotal,
        long storageAvailable,
        long ramTotal
    ) {
        public long storageUsed() { return storageTotal - storageAvailable; }
    }

    public Optional<String> getFirstDeviceSerial()
    {
        return parseSerial(adbRunner.adb("devices"));
    }

    private static Optional<String> parseSerial(Runner.RunResult rr)
    {
        if (rr.exitc() != 0)
        {
            LOG.warning("`adb devices` failed (exit=%d), cannot list devices", rr.exitc());
            return Optional.empty();
        }

        return rr.output().lines()
                .skip(1)
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .map(line -> line.split("\\s+"))
                .filter(parts -> parts.length >= 2 && "device".equals(parts[1]))
                .map(parts -> parts[0])
                .findFirst();
    }

    public record TcpConfig(boolean enabled, String host, int port)
    {
        public String endpoint()
        {
            if (host == null || host.isBlank()) return "";
            int effectivePort = (port > 0 && port <= 65535) ? port : 5555;
            return host.strip() + ":" + effectivePort;
        }
    }

    public boolean applyTcpConfig(TcpConfig cfg)
    {
        if (cfg == null) return false;
        String endpoint = cfg.endpoint();
        if (endpoint.isEmpty()) return !cfg.enabled();

        if (!cfg.enabled())
        {
            Runner.RunResult rr = adbRunner.adb("disconnect", endpoint);
            LOG.info("ADB TCP disconnected %s (exit=%d)", endpoint, rr.exitc());
            return rr.exitc() == 0;
        }

        Runner.RunResult rr = adbRunner.adb(10, "connect", endpoint);
        String out = rr.output() == null ? "" : rr.output().strip();
        boolean ok = rr.exitc() == 0
                && (out.contains("connected to " + endpoint)
                || out.contains("already connected to " + endpoint));
        if (ok) LOG.info("ADB TCP connected to %s", endpoint);
        else LOG.warning("ADB TCP connect failed for %s (exit=%d): %s",
                endpoint, rr.exitc(), out);
        return ok;
    }

    public Runner.RunResult runOnTarget(String serialOrEndpoint, String... args)
    {
        if (serialOrEndpoint == null || serialOrEndpoint.isBlank()) return adbRunner.adb(args);
        String[] fullArgs = new String[args.length + 2];
        fullArgs[0] = "-s";
        fullArgs[1] = serialOrEndpoint.strip();
        System.arraycopy(args, 0, fullArgs, 2, args.length);
        return adbRunner.adb(fullArgs);
    }

    public Map<String,String> getAndParseProps()
    {
        return parseProps(adbRunner.adb("shell", "getprop"));
    }

    private static Map<String,String> parseProps(Runner.RunResult rr)
    {
        if (rr.exitc() != 0)
        {
            LOG.error("`adb shell getprop` failed (exit=%d); device properties unavailable", rr.exitc());
            return Map.of();
        }

        Map<String, String> props = new HashMap<>();
        rr.output().lines()
                .map(String::strip)
                .map(PROP::matcher)
                .filter(Matcher::matches)
                .forEach(m -> props.put(m.group(1), m.group(2)));
        return props;
    }

    public long[] getAndParseStorage()
    {
        return parseStorage(adbRunner.adb("shell", "df", "/sdcard"));
    }

    private static long[] parseStorage(Runner.RunResult rr)
    {
        if (rr.exitc() != 0)
        {
            LOG.error("`adb shell df /sdcard` failed (exit=%d); storage unknown", rr.exitc());
            return new long[]{-1, -1};
        }

        return rr.output().lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("Filesystem"))
                .map(line -> line.split("\\s+"))
                .filter(parts -> parts.length >= 6)
                .findFirst()
                .map(parts -> {
                    try
                    {
                        long totalKb = Long.parseLong(parts[1]);  // 1K-blocks
                        long availKb = Long.parseLong(parts[3]);  // Available
                        return new long[]{ totalKb / 1024, availKb / 1024 }; // MB
                    }
                    catch (NumberFormatException e)
                    {
                        LOG.warning("Could not parse df output numbers: " + java.util.Arrays.toString(parts), e);
                        return new long[]{-1, -1};
                    }
                })
                .orElseGet(() -> { LOG.warning("No usable `df` line found; storage unknown"); return new long[]{-1, -1}; });
    }

    public long getAndParseRam()
    {
        return parseRam(adbRunner.adb("shell", "cat", "/proc/meminfo"));
    }

    private static long parseRam(Runner.RunResult rr)
    {
        if (rr.exitc() != 0)
        {
            LOG.error("`adb shell cat /proc/meminfo` failed (exit=%d); RAM unknown", rr.exitc());
            return -1;
        }

        return rr.output().lines()
                .map(String::strip)
                .map(MEM_TOTAL::matcher)
                .filter(Matcher::matches)
                .findFirst()
                .map(m -> Long.parseLong(m.group(1)) / 1024)  // kB -> MB
                .orElseGet(() -> { LOG.warning("MemTotal not found in /proc/meminfo; RAM unknown"); return -1L; });
    }

    private static int parseIntSafe(String s, int def)
    {
        if (s == null || s.isBlank()) return def;
        try {
            return Integer.parseInt(s.strip());
        } catch (NumberFormatException e) {
            LOG.warning("Could not parse int '" + s + "', using default " + def, e);
            return def;
        }
    }

    public Device collect()
    {
        // Four independent adb invocations, run concurrently on Loom virtual threads.
        CompletableFuture<Runner.RunResult> propsF = adbRunner.adbAsync("shell", "getprop");
        CompletableFuture<Runner.RunResult> storageF = adbRunner.adbAsync("shell", "df", "/sdcard");
        CompletableFuture<Runner.RunResult> ramF = adbRunner.adbAsync("shell", "cat", "/proc/meminfo");
        CompletableFuture<Runner.RunResult> serialF = adbRunner.adbAsync("devices");

        CompletableFuture.allOf(propsF, storageF, ramF, serialF).join();

        Map<String, String> props = parseProps(propsF.join());
        long[] storage = parseStorage(storageF.join());
        long ramTotal = parseRam(ramF.join());
        Optional<String> serial = parseSerial(serialF.join());
        String serialNumber = serial.orElseGet(() -> {
            String fallback = props.getOrDefault("ro.serialno", "");
            LOG.warning("No serial from `adb devices`, falling back to ro.serialno='%s'", fallback);
            return fallback;
        });
        if (serialNumber == null) serialNumber = "";

        Device device = new Device(
                props.getOrDefault("ro.product.model", "unknown"),
                props.getOrDefault("ro.product.manufacturer", "unknown"),
                serialNumber,
                props.getOrDefault("ro.build.version.release", "unknown"),
                parseIntSafe(props.get("ro.build.version.sdk"), -1),
                storage[0], storage[1],
                ramTotal
        );
        LOG.info("Collected device: %s", device);
        return device;
    }
}
