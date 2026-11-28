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
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("MediaSettings");

    private String serial;
    private String remoteRoot;
    private Path customLocation;
    private boolean noRecursive;
    private boolean verbose;
    private boolean deleteAfterSync;
    private int ttlDays;
    private boolean adbTcpEnabled;
    private String adbTcpHost;
    private int adbTcpPort;

    private MediaSettings(String serial, String remoteRoot, Path customLocation,
                          boolean noRecursive, boolean verbose,
                          boolean deleteAfterSync, int ttlDays, boolean adbTcpEnabled, String adbTcpHost, int adbTcpPort)
    {
        this.serial = serial;
        this.remoteRoot = remoteRoot;
        this.customLocation = customLocation;
        this.noRecursive = noRecursive;
        this.verbose = verbose;
        this.deleteAfterSync = deleteAfterSync;
        this.ttlDays = ttlDays;
        this.adbTcpEnabled = adbTcpEnabled;
        this.adbTcpHost = adbTcpHost;
        this.adbTcpPort = adbTcpPort;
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
                options.ttlDays(),
                options.adbTcpEnabled(),
                options.adbTcpHost(),
                options.adbTcpPort());
    }

    public static MediaSettings defaults()
    {
        return new MediaSettings("", "/sdcard/DCIM", null, false, false, false, 7, false, "", 5555);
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
                adbTcpEnabled,
                adbTcpHost,
                adbTcpPort,
                false, false, false, false);
    }

    public String serial() { return serial; }
    public void serial(String value) { serial = value == null ? "" : value.strip(); }

    public String remoteRoot() { return remoteRoot; }
    public void remoteRoot(String value)
    {
        if (value == null || value.isBlank())
        {
            LOG.warning("Ignoring blank remoteRoot");
            return;
        }
        String cleaned = value.strip().replace('\\', '/');
        if (!cleaned.startsWith("/")) cleaned = "/" + cleaned;
        LOG.debug("remoteRoot=%s", cleaned);
        remoteRoot = cleaned;
    }

    public Path customLocation() { return customLocation; }
    public void customLocation(Path value) { customLocation = value; LOG.debug("customLocation=%s", value); }

    public boolean noRecursive() { return noRecursive; }
    public void noRecursive(boolean value) { noRecursive = value; LOG.debug("noRecursive=%s", value); }

    public boolean verbose() { return verbose; }
    public void verbose(boolean value) { verbose = value; }

    public boolean deleteAfterSync() { return deleteAfterSync; }
    public void deleteAfterSync(boolean value) { deleteAfterSync = value; LOG.debug("deleteAfterSync=%s", value); }

    public int ttlDays() { return ttlDays; }
    public void ttlDays(int value)
    {
        if (value > 0) { ttlDays = value; LOG.debug("ttlDays=%d", value); }
        else LOG.warning("Ignoring non-positive ttlDays=%d", value);
    }

    public String destinationLabel()
    {
        return customLocation == null ? "Auto by type" : customLocation.toString();
    }

    public boolean adbTcpEnabled() { return adbTcpEnabled; }
    public void adbTcpEnabled(boolean value) {adbTcpEnabled = value; LOG.debug("adbTcpEnabled=%s", value);}

    public String adbTcpHost() { return adbTcpHost; }
    public void adbTcpHost(String s) { adbTcpHost = s == null ? "" : ""; LOG.debug("adbTcpHost=%s", s); }

    public int adbTcpPort() { return adbTcpPort; }
    public void adbTcpPort(int value) { adbTcpPort = value; LOG.debug("adbTcpPort=%d", value); }

    public void reset()
    {
        LOG.info("Resetting settings to defaults");
        serial = "";
        remoteRoot = "/sdcard/DCIM";
        customLocation = null;
        noRecursive = false;
        verbose = false;
        deleteAfterSync = false;
        ttlDays = 7;
    }
}
