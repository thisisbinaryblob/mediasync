package org.mediasync.engine;

import java.io.IOException;
import java.nio.file.*;
import java.util.OptionalLong;
import org.mediasync.Runner;

public class Puller {
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("Puller");
    private final Runner run;
    private final String serial;

    public Puller(Runner run, String serial)
    {
        this.run = run;
        this.serial = serial;
    }

    public String getSerial() {
        return this.serial;
    }

    public boolean pull(String remotePath, Path localPath) throws IOException
    {
        Files.createDirectories(localPath.getParent());

        LOG.debug("Pulling %s -> %s", remotePath, localPath);
        Runner.RunResult rr = run.adb(600, "-s", serial, "pull", remotePath, localPath.toString());
	//        System.out.println("find exitc=" + rr.exitc());
        //System.out.println("find raw output:\n" + rr.output());
        if (rr.exitc() != 0)
        {
            LOG.error("adb pull failed (exit=%d) for %s. output=%s", rr.exitc(), remotePath, rr.output());
            return false;
        }

        if (!Files.isRegularFile(localPath))
        {
            LOG.error("Pulled file missing locally after pull: %s", localPath);
            return false;
        }

        OptionalLong remoteSize = remoteFileSize(remotePath);

        if (remoteSize.isEmpty())
        {
            LOG.error("Could not determine remote size for %s", remotePath);
            return false;
        }

        long localSize = Files.size(localPath);
        boolean ok = localSize == remoteSize.getAsLong();
        if (!ok)
            LOG.error("Size mismatch for %s: local=%d remote=%d", remotePath, localSize, remoteSize.getAsLong());
        else
            LOG.debug("Pulled %s (%d bytes), size verified", remotePath, localSize);
        return ok;
    }

    private OptionalLong remoteFileSize(String remp)
    {
	Runner.RunResult rre = run.adb("-s", serial, "shell", "stat", "-c", "%s", remp);

	if (rre.exitc() != 0 || rre.output().isBlank())
	{
	    LOG.warning("`stat` for size failed for %s, falling back to `wc -c`", remp);
	    rre = run.adb("-s", serial, "shell", "wc", "-c", remp);
        if (rre.exitc() != 0 || rre.output().isBlank())
        {
            LOG.error("Could not determine remote size for %s (stat+wc failed)", remp);
            return OptionalLong.empty();
        }
	}

	String first = rre.output().strip().split("\\s+")[0];

	try { return OptionalLong.of(Long.parseLong(first)); }
	catch (NumberFormatException e) { LOG.error("Could not parse remote size '" + first + "' for " + remp, e); return OptionalLong.empty(); }
    }
}
