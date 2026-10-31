package org.mediasync.ui;

import org.mediasync.Main;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Mutable copy of the CLI options. The GUI edits this object and converts it
 * back into {@link Main.Options} every time a sync starts, so the engine keeps
 * using exactly the same immutable configuration it always used.
 */
public final class MediaSettings
{
    private String serial;
    private String remoteRoot;
    private Path customLocation;
    private boolean noRecursive;
    private boolean verbose;
    private boolean deleteAfterSync;
    private int ttlDays;

    private MediaSettings(String serial, String remoteRoot, Path customLocation,
                          boolean noRecursive, boolean verbose,
                          boolean deleteAfterSync, int ttlDays)
    {
        this.serial = serial;
        this.remoteRoot = remoteRoot;
        this.customLocation = customLocation;
        this.noRecursive = noRecursive;
        this.verbose = verbose;
        this.deleteAfterSync = deleteAfterSync;
        this.ttlDays = ttlDays;
    }

    public static MediaSettings from(Main.Options options)
    {
        return new MediaSettings(
                options.serial(),
                options.remoteRoot(),
                options.customLocation().orElse(null),
                options.noRecursive(),
                options.verbose(),
                options.deleteAfterSync(),
                options.ttlDays());
    }

    public static MediaSettings defaults()
    {
        return new MediaSettings("", "/sdcard/DCIM", null, false, false, false, 7);
    }

    public Main.Options toOptions()
    {
        return new Main.Options(
                serial,
                remoteRoot,
                Optional.ofNullable(customLocation),
                noRecursive,
                verbose,
                deleteAfterSync,
                ttlDays,
                false, false, false, false);
    }

    public String serial() { return serial; }
    public void serial(String value) { serial = value == null ? "" : value.strip(); }

    public String remoteRoot() { return remoteRoot; }
    public void remoteRoot(String value)
    {
        if (value == null || value.isBlank()) return;
        String cleaned = value.strip().replace('\\', '/');
        if (!cleaned.startsWith("/")) cleaned = "/" + cleaned;
        remoteRoot = cleaned;
    }

    public Path customLocation() { return customLocation; }
    public void customLocation(Path value) { customLocation = value; }

    public boolean noRecursive() { return noRecursive; }
    public void noRecursive(boolean value) { noRecursive = value; }

    public boolean verbose() { return verbose; }
    public void verbose(boolean value) { verbose = value; }

    public boolean deleteAfterSync() { return deleteAfterSync; }
    public void deleteAfterSync(boolean value) { deleteAfterSync = value; }

    public int ttlDays() { return ttlDays; }
    public void ttlDays(int value) { if (value > 0) ttlDays = value; }

    public String destinationLabel()
    {
        return customLocation == null ? "Auto by type" : customLocation.toString();
    }

    public void reset()
    {
        serial = "";
        remoteRoot = "/sdcard/DCIM";
        customLocation = null;
        noRecursive = false;
        verbose = false;
        deleteAfterSync = false;
        ttlDays = 7;
    }
}
