package org.mediasync.engine;

import org.mediasync.engine.Sync;
import org.mediasync.*;

import java.io.IOException;
import java.nio.file.Path;

public class ANGin {
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("ANGin");
    private final Runner run;
    private final Finder fin;
    private final Adb adbx;
    public ANGin(Runner run, Finder finfet, Adb adbx)
    {
	    this.run = run;
	    this.fin = finfet;
        this.adbx = adbx;
    }

    public Sync.SyncResult run(Main.Options opt) throws IOException
    {
        return run(opt, opt.verbose()
                ? (path, cur, total) -> System.out.printf("[%d/%d] %s%n", cur, total, path)
                : null);
    }

    public Sync.SyncResult run(Main.Options opt, Sync.ProgressListener progress) throws IOException
    {
        if (fin.findAdb().isEmpty())
        {
            LOG.critical("adb not found, install platform-tools");
            throw new IOException("adb not found, install platform-tools");
        }

        String serial = opt.serial();
        if (serial == null || serial.isEmpty())
        {
            serial = adbx.getFirstDeviceSerial().orElseThrow(() -> {
                LOG.error("No device connected");
                return new IOException("no device connected");
            });
        }
        LOG.debug("Using device serial %s", serial);

        Adb.Device dev = adbx.collect();

        Cache cac = new Cache(dev);
        try { cac.purgeOlderThan(opt.ttlDays()); }
        catch (IOException e) { LOG.warning("Cache purge failed", e); }

        FileLister lister = new FileLister(run, serial);

        Puller pull = new Puller(run, serial);

        Media media = new Media(Path.of(fin.findPictures().orElse("Pictures")),
                Path.of(fin.findMusic().orElse("Music")),
                Path.of(fin.findVideos().orElse("Videos")),
                Path.of("Other"));

        Sync sync = new Sync(lister, pull, media, cac, opt.remoteRoot(), opt, run);

        LOG.debug("Media targets: pictures=%s music=%s videos=%s",
                media.targetDir(Media.Kind.PICTURES), media.targetDir(Media.Kind.MUSIC), media.targetDir(Media.Kind.VIDEO));
        return sync.sync(progress);
    }
}
