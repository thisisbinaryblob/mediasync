package org.mediasync.engine;

import java.util.*;
import org.mediasync.Runner;

public class FileLister
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("FileLister");
    private final Runner r;
    private final String s;

    public FileLister(Runner runner, String serial)
    {
        this.r = runner;
        this.s = serial;
    }

    public List<String> list(String remoteDir, boolean noRecursive)
    {
        List<String> args = new ArrayList<>(List.of("-s", s, "shell", "find", remoteDir));
        if (noRecursive) args.addAll(List.of("-maxdepth", "1"));
        args.addAll(List.of("-type", "f"));

        LOG.debug("Listing remote dir %s (noRecursive=%s)", remoteDir, noRecursive);
        Runner.RunResult rr = r.adb(args.toArray(new String[0]));
        if (rr.exitc() != 0)
        {
            LOG.error("Remote `find` failed (exit=%d) for %s; returning empty list. output=%s",
                    rr.exitc(), remoteDir, rr.output());
            return List.of();
        }

        List<String> result = new ArrayList<>();
        int skipped = 0;
        for (String ln : rr.output().lines().toList())
        {
            String path = ln.strip();
            if (path.isEmpty()) continue;
            if (path.startsWith("*") || path.startsWith("adb:")) { skipped++; LOG.debug("Skipping noise line: %s", path); continue; }
            result.add(path);
        }
        LOG.info("Listed %d file(s) under %s (%d noise lines skipped)", result.size(), remoteDir, skipped);
        return result;
    }
}
