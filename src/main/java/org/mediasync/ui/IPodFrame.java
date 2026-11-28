package org.mediasync.ui;

import org.mediasync.Adb;
import org.mediasync.Finder;
import org.mediasync.Main;
import org.mediasync.Runner;
import org.mediasync.engine.ANGin;
import org.mediasync.engine.Sync;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

/**
 * The iPod Classic 5 style front-end. All actual syncing still goes through
 * {@link ANGin} / {@link Sync}, so the command line behaviour is untouched.
 */
public final class IPodFrame extends JFrame
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("IPodFrame");

    public enum Screen
    {
        MAIN, MUSIC, PHOTOS, PHOTO_VIEW, VIDEOS, VIDEO_DETAIL,
        SYNC, EXTRAS, SETTINGS, DESTINATION, ABOUT, NOW_PLAYING
    }

    public record Row(String title, String value, boolean chevron, boolean enabled)
    {
        public static Row action(String title)
        {
            return new Row(title, null, true, true);
        }

        public static Row info(String title, String value)
        {
            return new Row(title, value, false, false);
        }
    }

    public record SyncProgress(String path, int current, int total) {}

    private record DeviceSnapshot(Adb.Device device, String adbPath, String error) {}

    private final MediaSettings settings;
    private final AudioPlayer player = new AudioPlayer();
    private final ImageCache images = new ImageCache();
    private final Finder finder = new Finder();
    private final IPodView view;
    private final Deque<Screen> history = new ArrayDeque<>();
    private final Map<Screen, Integer> selections = new EnumMap<>(Screen.class);

    private Screen screen = Screen.MAIN;

    private List<Row> rowsCache = List.of();
    private Screen rowsCacheScreen = null;

    private List<Path> music = List.of();
    private List<Path> photos = List.of();
    private List<Path> videos = List.of();

    private int photoIndex;
    private Path videoDetail;
    private Path artworkPath;
    private String trackTitle = "";
    private String trackArtist = "";
    private String trackAlbum = "";

    private Adb.Device device;
    private String adbPath;
    private String deviceError;
    private boolean deviceLoading;

    private boolean libraryLoading;
    private boolean libraryReloadQueued;

    private boolean syncing;
    private String syncFile = "";
    private String syncPhase = "Ready";
    private int syncCurrent;
    private int syncTotal;
    private Sync.SyncResult syncResult;
    private String syncError;
    private long syncStartedAt;

    private boolean editing;
    private String editTitle = "";
    private String editValue = "";
    private boolean editDigitsOnly;
    private int editMaxLength = 256;
    private Function<String, Boolean> editCommit;

    private String toastText;
    private long toastUntil;
    private long tick;
    private int lastClockMinute = -1;

    public IPodFrame(Main.Options options)
    {
        super("MediAsync - Gui");
        LOG.info("IPodFrame constructing");
        this.settings = MediaSettings.from(options);

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setBackground(IPodTheme.WINDOW_BOTTOM);

        this.view = new IPodView(this);
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int preferredWidth = Math.min(580, Math.max(390, usable.width - 60));
        int preferredHeight = Math.min(930, Math.max(620, usable.height - 60));
        this.view.setPreferredSize(new Dimension(preferredWidth, preferredHeight));
        setContentPane(view);
        pack();
        setMinimumSize(new Dimension(380, 600));
        setLocationRelativeTo(null);

        installKeys();
        addWindowListener(new WindowAdapter()
        {
            @Override
            public void windowOpened(WindowEvent e)
            {
                view.requestFocusInWindow();
            }
        });

        Timer refresh = new Timer(500, e ->
        {
            tick++;
            // Only repaint when something on screen can actually have changed:
            // text editing caret, sync spinner, playback progress or the clock.
            boolean repaint = editing || syncing || player.isPlaying();
            if (toastText != null && System.currentTimeMillis() > toastUntil)
            {
                toastText = null;
                repaint = true;
            }
            int minute = (int) (System.currentTimeMillis() / 60000L);
            if (minute != lastClockMinute)
            {
                lastClockMinute = minute;
                repaint = true;
            }
            if (repaint) view.repaintScreen();
        });
        refresh.start();

        refreshLibrary();
        refreshDevice();
        LOG.info("IPodFrame constructed");
    }

    // ---------------------------------------------------------------- drawing state

    public Screen screen() { return screen; }
    public long tick() { return tick; }
    public String title()
    {
        return switch (screen)
        {
            case MAIN -> "MediAsync";
            case MUSIC -> "Music";
            case PHOTOS, PHOTO_VIEW -> "Photos";
            case VIDEOS, VIDEO_DETAIL -> "Videos";
            case SYNC -> "Sync";
            case EXTRAS -> "Extras";
            case SETTINGS -> "Settings";
            case DESTINATION -> "Destination";
            case ABOUT -> "About";
            case NOW_PLAYING -> "Now Playing";
        };
    }

    public List<Row> rows()
    {
        if (screen != rowsCacheScreen)
        {
            rowsCacheScreen = screen;
            rowsCache = computeRows();
        }
        return rowsCache;
    }

    private List<Row> computeRows()
    {
        return switch (screen)
        {
            case MAIN -> mainRows();
            case MUSIC -> pathRows(music);
            case VIDEOS -> pathRows(videos);
            case EXTRAS -> extrasRows();
            case SETTINGS -> settingsRows();
            case DESTINATION -> destinationRows();
            default -> List.of();
        };
    }

    public int selectedIndex()
    {
        List<Row> rows = rows();
        if (rows.isEmpty()) return 0;
        int index = selections.getOrDefault(screen, 0);
        return Math.max(0, Math.min(index, rows.size() - 1));
    }

    public int listOffset(int visibleRows)
    {
        int count = rows().size();
        int maxOffset = Math.max(0, count - visibleRows);
        int offset = Math.max(0, selectedIndex() - visibleRows + 1);
        return Math.min(offset, maxOffset);
    }

    public List<Path> musicLibrary() { return music; }
    public List<Path> photoLibrary() { return photos; }
    public List<Path> videoLibrary() { return videos; }
    public int photoIndex()
    {
        if (photos.isEmpty()) return 0;
        return Math.max(0, Math.min(photoIndex, photos.size() - 1));
    }

    public Path videoDetail() { return videoDetail; }

    public boolean editing() { return editing; }
    public String editTitle() { return editTitle; }
    public String editValue() { return editValue; }
    public boolean editDigitsOnly() { return editDigitsOnly; }

    public String toast() { return toastText; }

    public boolean isPlaying() { return player.isPlaying(); }
    public boolean hasTrack() { return player.hasTrack(); }
    public Path nowPlaying() { return player.track(); }
    public String trackTitle() { return trackTitle; }
    public String trackArtist() { return trackArtist; }
    public String trackAlbum() { return trackAlbum; }
    public Path artworkPath() { return artworkPath; }
    public long trackPositionMillis() { return player.positionMillis(); }
    public long trackLengthMillis() { return player.lengthMillis(); }

    public boolean syncing() { return syncing; }
    public String syncFile() { return syncFile; }
    public String syncPhase() { return syncPhase; }
    public int syncCurrent() { return syncCurrent; }
    public int syncTotal() { return syncTotal; }
    public Sync.SyncResult syncResult() { return syncResult; }
    public String syncError() { return syncError; }
    public long syncElapsedMillis()
    {
        if (syncing) return Math.max(0, System.currentTimeMillis() - syncStartedAt);
        return syncResult == null ? 0 : syncResult.durationMillis();
    }

    public Adb.Device device() { return device; }
    public String adbPath() { return adbPath; }
    public boolean deviceLoading() { return deviceLoading; }
    public String deviceError() { return deviceError; }

    public MediaSettings settings() { return settings; }
    public ImageCache images() { return images; }

    // ---------------------------------------------------------------- navigation

    public void go(Screen next)
    {
        if (next == screen) return;
        LOG.debug("go %s -> %s", screen, next);
        history.push(screen);
        screen = next;
        ensureSelection();
        if (next == Screen.EXTRAS && device == null && !deviceLoading) refreshDevice();
        view.repaint();
    }

    public void back()
    {
        if (editing)
        {
            cancelEdit();
            return;
        }

        screen = history.isEmpty() ? Screen.MAIN : history.pop();
        LOG.debug("back -> %s", screen);
        ensureSelection();
        view.repaint();
    }

    public void scroll(int direction)
    {
        if (editing || direction == 0) return;

        if (screen == Screen.PHOTOS)
        {
            movePhotoSelection(direction * 3);
            return;
        }

        List<Row> rows = rows();
        if (rows.isEmpty()) return;

        int step = direction > 0 ? 1 : -1;
        int index = selectedIndex();

        for (int i = index + step; i >= 0 && i < rows.size(); i += step)
        {
            if (rows.get(i).enabled())
            {
                selections.put(screen, i);
                view.repaint();
                return;
            }
        }
    }

    public void horizontal(int direction)
    {
        if (editing || direction == 0) return;

        switch (screen)
        {
            case PHOTOS -> movePhotoSelection(direction);
            case PHOTO_VIEW -> {
                photoIndex = clamp(photoIndex + direction, 0, Math.max(0, photos.size() - 1));
                selections.put(Screen.PHOTOS, photoIndex);
                view.repaint();
            }
            default -> {
                if (direction < 0) previousTrack();
                else nextTrack();
            }
        }
    }

    public void wheelButton(IPodView.WheelZone zone)
    {
        if (zone == null) return;
        LOG.debug("wheelButton %s on %s", zone, screen);

        if (editing)
        {
            switch (zone)
            {
                case CENTER -> commitEdit();
                case MENU -> cancelEdit();
                default -> {}
            }
            return;
        }

        switch (zone)
        {
            case MENU -> back();
            case CENTER -> activate();
            case PREV -> horizontal(-1);
            case NEXT -> horizontal(1);
            case PLAY -> togglePlayback();
        }
    }

    public void activate()
    {
        if (editing)
        {
            commitEdit();
            return;
        }

        LOG.debug("activate on %s (index=%d)", screen, selectedIndex());
        switch (screen)
        {
            case MAIN -> activateMain(selectedIndex());
            case MUSIC -> activateMusic(selectedIndex());
            case PHOTOS -> openPhoto(selectedIndex());
            case PHOTO_VIEW -> {
                photoIndex = clamp(photoIndex + 1, 0, Math.max(0, photos.size() - 1));
                selections.put(Screen.PHOTOS, photoIndex);
                view.repaint();
            }
            case VIDEOS -> activateVideo(selectedIndex());
            case VIDEO_DETAIL -> openExternally(videoDetail);
            case EXTRAS -> activateExtras(selectedIndex());
            case SETTINGS -> activateSetting(selectedIndex());
            case DESTINATION -> activateDestination(selectedIndex());
            case SYNC -> {
                if (!syncing) startSync();
            }
            case NOW_PLAYING -> togglePlayback();
            case ABOUT -> {}
        }
    }

    private List<Row> mainRows()
    {
        List<Row> rows = new ArrayList<>();
        rows.add(Row.action("Music"));
        rows.add(Row.action("Photos"));
        rows.add(Row.action("Videos"));
        rows.add(new Row("Sync Now",
                syncing ? "Running"
                        : syncError != null ? "Failed"
                        : syncResult != null ? "Done" : null,
                true, !syncing));
        rows.add(Row.action("Extras"));
        rows.add(Row.action("Settings"));
        rows.add(new Row("Now Playing",
                player.hasTrack() ? trackTitle : null, true, true));
        return rows;
    }

    private List<Row> pathRows(List<Path> paths)
    {
        List<Row> rows = new ArrayList<>(paths.size());
        for (Path path : paths)
            rows.add(new Row(displayName(path), null, false, true));
        return rows;
    }

    private List<Row> extrasRows()
    {
        List<Row> rows = new ArrayList<>();

        if (deviceLoading)
        {
            rows.add(Row.info("Model", "Searching..."));
        }
        else if (device == null)
        {
            rows.add(Row.info("Model", "Not connected"));
        }
        else
        {
            rows.add(Row.info("Model", (device.manufacturer() + " " + device.model()).strip()));
        }

        rows.add(Row.info("Android", device == null ? "Unknown"
                : "Android " + device.version() + "  (SDK " + device.sdk() + ")"));
        rows.add(Row.info("Storage", storageSummary()));
        rows.add(Row.info("Free space", device == null || device.storageAvailable() < 0
                ? "Unknown" : formatMegabytes(device.storageAvailable())));
        rows.add(Row.info("RAM", formatMegabytes(device == null ? -1 : device.ramTotal())));
        rows.add(Row.info("ADB", adbPath == null ? "Not found" : adbPath));
        rows.add(Row.action("Refresh device"));
        rows.add(Row.action("About MediAsync"));
        return rows;
    }

    private List<Row> settingsRows()
    {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Remote folder", settings.remoteRoot(), true, true));
        rows.add(new Row("Destination", settings.destinationLabel(), true, true));
        rows.add(new Row("Scan subfolders", onOff(!settings.noRecursive()), false, true));
        rows.add(new Row("Delete after sync", onOff(settings.deleteAfterSync()), false, true));
        rows.add(new Row("Cache TTL", settings.ttlDays() + " days", true, true));
        rows.add(new Row("Device serial", settings.serial().isBlank() ? "Auto" : settings.serial(), true, true));
        rows.add(new Row("Enable Sync by TCP", onOff(settings.adbTcpEnabled()), false, true));
        rows.add(new Row("TCP Host", settings.adbTcpHost(), true, true));
        rows.add(new Row("TCP Port", String.valueOf(settings.adbTcpPort()), true, true));
        rows.add(Row.action("Reset settings"));
        return rows;
    }

    private List<Row> destinationRows()
    {
        List<Row> rows = new ArrayList<>();
        boolean auto = settings.customLocation() == null;
        rows.add(new Row("Auto by type", auto ? "Selected" : null, true, true));
        rows.add(new Row("Choose folder...",
                settings.customLocation() == null ? null : settings.customLocation().toString(), true, true));
        if (!auto) rows.add(Row.action("Clear custom folder"));
        return rows;
    }

    private void activateMain(int index)
    {
        switch (index)
        {
            case 0 -> go(Screen.MUSIC);
            case 1 -> go(Screen.PHOTOS);
            case 2 -> go(Screen.VIDEOS);
            case 3 -> {
                if (syncing) go(Screen.SYNC);
                else startSync();
            }
            case 4 -> go(Screen.EXTRAS);
            case 5 -> go(Screen.SETTINGS);
            case 6 -> go(Screen.NOW_PLAYING);
            default -> {}
        }
    }

    private void activateMusic(int index)
    {
        if (index < 0 || index >= music.size())
        {
            showToast("No music found in your Music folder");
            return;
        }
        playTrack(index);
    }

    private void activateVideo(int index)
    {
        if (index < 0 || index >= videos.size()) return;
        videoDetail = videos.get(index);
        go(Screen.VIDEO_DETAIL);
    }

    private void activateExtras(int index)
    {
        List<Row> rows = rows();
        if (index < 0 || index >= rows.size()) return;
        String title = rows.get(index).title();

        if ("Refresh device".equals(title)) refreshDevice();
        else if ("About MediAsync".equals(title)) go(Screen.ABOUT);
    }

    private void activateSetting(int index)
    {
        List<Row> rows = rows();
        if (index < 0 || index >= rows.size()) return;

        switch (rows.get(index).title())
        {
            case "Remote folder" -> beginEdit("Remote folder", settings.remoteRoot(), false, 256, value -> {
                if (value == null || value.isBlank())
                {
                    showToast("Remote folder cannot be empty");
                    return false;
                }
                settings.remoteRoot(value);
                showToast("Remote folder updated");
                return true;
            });
            case "Destination" -> go(Screen.DESTINATION);
            case "Scan subfolders" -> {
                settings.noRecursive(!settings.noRecursive());
                view.repaint();
            }
            case "Delete after sync" -> {
                settings.deleteAfterSync(!settings.deleteAfterSync());
                view.repaint();
            }
            case "Cache TTL" -> beginEdit("Cache TTL (days)", String.valueOf(settings.ttlDays()), true, 4, value -> {
                try
                {
                    int days = Integer.parseInt(value.strip());
                    if (days < 1 || days > 3650)
                    {
                        showToast("Use a number between 1 and 3650");
                        return false;
                    }
                    settings.ttlDays(days);
                    showToast("Cache TTL updated");
                    return true;
                }
                catch (NumberFormatException e)
                {
                    showToast("That is not a number");
                    return false;
                }
            });
            case "Device serial" -> beginEdit("Device serial (blank = auto)", settings.serial(), false, 128, value -> {
                settings.serial(value);
                showToast(value.isBlank() ? "Serial set to auto" : "Serial updated");
                return true;
            });

            case "Enable Sync by TCP" -> {
                settings.adbTcpEnabled(!settings.adbTcpEnabled());
                view.repaint();
            }

            case "TCP Host" -> beginEdit("TCP Host", settings.adbTcpHost(), false, 45, value -> {
                if (value.isEmpty() || value == null || value.isBlank()) { showToast("host cannot be empty or blank.");  return false; }
                settings.adbTcpHost(value);
                showToast("TCP Host updated");
                return true;
            });

            case "TCP Port" -> beginEdit("TCP Port", String.valueOf(settings.adbTcpPort()), true, 6, value -> {
                try
                {
                    int port = Integer.parseInt(value.strip());
                    if (port < 1 || port > 65535)
                    {
                        showToast("Use a number between 1 and 65535");
                        return false;
                    }
                    settings.adbTcpPort(port);
                    showToast("TCP Port updated");
                    return true;
                }
                catch (NumberFormatException e)
                {
                    showToast("That's not a number");
                    return false;
                }
            });
            case "Reset settings" -> {
                settings.reset();
                showToast("Settings reset to defaults");
                view.repaint();
            }
            default -> {}
        }
    }

    private void activateDestination(int index)
    {
        List<Row> rows = rows();
        if (index < 0 || index >= rows.size()) return;

        String title = rows.get(index).title();
        if ("Auto by type".equals(title))
        {
            settings.customLocation(null);
            showToast("Using Pictures, Music and Videos folders");
            ensureSelection();
            view.repaint();
        }
        else if ("Choose folder...".equals(title))
        {
            chooseFolder();
        }
        else if ("Clear custom folder".equals(title))
        {
            settings.customLocation(null);
            showToast("Custom destination cleared");
            ensureSelection();
            view.repaint();
        }
    }

    private void chooseFolder()
    {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose a destination folder");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);

        Path current = settings.customLocation();
        if (current != null && Files.isDirectory(current)) chooser.setCurrentDirectory(current.toFile());
        else chooser.setCurrentDirectory(Path.of(System.getProperty("user.home")).toFile());

        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
        {
            LOG.info("Chose custom destination %s", chooser.getSelectedFile());
            settings.customLocation(chooser.getSelectedFile().toPath());
            showToast("Destination: " + settings.customLocation());
            ensureSelection();
            view.repaint();
        }
        view.requestFocusInWindow();
    }

    // ---------------------------------------------------------------- playback

    public void togglePlayback()
    {
        LOG.debug("togglePlayback; hasTrack=%s playing=%s", player.hasTrack(), player.isPlaying());
        if (!player.hasTrack())
        {
            if (music.isEmpty())
            {
                showToast("No music found in your Music folder");
                return;
            }
            playTrack(0);
            return;
        }

        player.toggle();
        if (player.error() != null) { LOG.error("Playback error: %s", player.error()); showToast(player.error()); }
        view.repaint();
    }

    public void previousTrack()
    {
        if (music.isEmpty())
        {
            showToast("No music found in your Music folder");
            return;
        }
        int index = music.indexOf(player.track());
        if (index < 0) index = 0;
        else index = (index - 1 + music.size()) % music.size();
        playTrack(index);
    }

    public void nextTrack()
    {
        if (music.isEmpty())
        {
            showToast("No music found in your Music folder");
            return;
        }
        int index = music.indexOf(player.track());
        index = index < 0 ? 0 : (index + 1) % music.size();
        playTrack(index);
    }

    private void playTrack(int index)
    {
        if (index < 0 || index >= music.size()) return;

        Path path = music.get(index);
        LOG.info("Playing track %s", path);
        player.play(path);

        trackTitle = displayName(path);
        trackArtist = "Unknown Artist";
        trackAlbum = parentName(path);
        artworkPath = findArtwork(path);

        if (player.error() != null) { LOG.error("Playback error: %s", player.error()); showToast(player.error()); }
        go(Screen.NOW_PLAYING);
    }

    private Path findArtwork(Path track)
    {
        Path dir = track.getParent();
        if (dir == null) return null;

        String[] names = {"cover", "folder", "album", "front", "artwork"};
        String[] extensions = {"jpg", "jpeg", "png", "webp", "bmp"};
        for (String name : names)
            for (String extension : extensions)
            {
                Path candidate = dir.resolve(name + "." + extension);
                if (Files.isRegularFile(candidate)) return candidate;
            }
        return null;
    }

    private void openExternally(Path path)
    {
        if (path == null) return;
        try
        {
            if (!java.awt.Desktop.isDesktopSupported()
                    || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN))
            {
                LOG.warning("Desktop open not supported here");
                showToast("Opening files is not supported here");
                return;
            }
            java.awt.Desktop.getDesktop().open(path.toFile());
        }
        catch (IOException | RuntimeException e)
        {
            LOG.error("Could not open externally: " + path, e);
            showToast("Could not open: " + e.getMessage());
        }
    }

    private void openPhoto(int index)
    {
        if (photos.isEmpty())
        {
            showToast("No photos found in your Pictures folder");
            return;
        }
        photoIndex = clamp(index, 0, photos.size() - 1);
        selections.put(Screen.PHOTOS, photoIndex);
        go(Screen.PHOTO_VIEW);
    }

    private void movePhotoSelection(int delta)
    {
        if (photos.isEmpty()) return;
        int index = clamp(photoIndex + delta, 0, photos.size() - 1);
        photoIndex = index;
        selections.put(Screen.PHOTOS, index);
        view.repaint();
    }

    public void selectPhoto(int index)
    {
        if (photos.isEmpty()) return;
        photoIndex = clamp(index, 0, photos.size() - 1);
        selections.put(Screen.PHOTOS, photoIndex);
        view.repaint();
    }

    public boolean isListScreen()
    {
        return switch (screen)
        {
            case MAIN, MUSIC, VIDEOS, EXTRAS, SETTINGS, DESTINATION -> true;
            default -> false;
        };
    }

    // ---------------------------------------------------------------- sync

    private void startSync()
    {
        if (syncing)
        {
            LOG.warning("startSync called while already syncing; ignoring");
            return;
        }

        LOG.info("Starting sync from GUI");
        rowsCacheScreen = null; // sync status is part of the main list rows
        syncing = true;
        syncResult = null;
        syncError = null;
        syncFile = "";
        syncCurrent = 0;
        syncTotal = 0;
        syncPhase = "Preparing...";
        syncStartedAt = System.currentTimeMillis();
        go(Screen.SYNC);

        new SwingWorker<Sync.SyncResult, SyncProgress>()
        {
            @Override
            protected Sync.SyncResult doInBackground() throws Exception
            {
                try
                {
                    ANGin engine = new ANGin(new Runner(), new Finder(), new Adb());
                    Sync.SyncResult r = engine.run(settings.toOptions(),
                            (path, current, total) -> publish(new SyncProgress(path, current, total)));
                    LOG.info("Sync worker finished: %s", r.summary());
                    return r;
                }
                catch (Throwable t)
                {
                    LOG.error("Sync worker failed", t);
                    throw t;
                }
            }

            @Override
            protected void process(List<SyncProgress> chunks)
            {
                if (chunks.isEmpty()) return;
                SyncProgress progress = chunks.get(chunks.size() - 1);
                syncFile = progress.path();
                syncCurrent = progress.current();
                syncTotal = progress.total();
                syncPhase = "Copying media";
                view.repaint();
            }

            @Override
            protected void done()
            {
                try
                {
                    syncResult = get();
                    syncPhase = "Complete";
                    LOG.info("Sync complete: %s", syncResult == null ? "null" : syncResult.summary());
                    showToast("Sync complete");
                }
                catch (InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                    LOG.warning("Sync interrupted", e);
                    syncError = "Sync interrupted";
                    syncPhase = "Failed";
                }
                catch (ExecutionException e)
                {
                    syncError = rootMessage(e);
                    LOG.error("Sync failed: " + syncError, e);
                    syncPhase = "Failed";
                }
                finally
                {
                    syncing = false;
                    refreshLibrary();
                    refreshDevice();
                    view.repaint();
                }
            }
        }.execute();
    }

    private static String rootMessage(Throwable error)
    {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
    }

    // ---------------------------------------------------------------- background data

    private void refreshLibrary()
    {
        if (libraryLoading)
        {
            libraryReloadQueued = true;
            return;
        }

        libraryLoading = true;
        new SwingWorker<MediaLibrary.Entries, Void>()
        {
            @Override
            protected MediaLibrary.Entries doInBackground()
            {
                return MediaLibrary.scan();
            }

            @Override
            protected void done()
            {
                try
                {
                    MediaLibrary.Entries entries = get();
                    music = entries.music();
                    photos = entries.photos();
                    videos = entries.videos();
                    LOG.info("Library scan: %d music, %d photos, %d videos", music.size(), photos.size(), videos.size());

                    if (photos.isEmpty()) photoIndex = 0;
                    else photoIndex = clamp(photoIndex, 0, photos.size() - 1);

                    if (videoDetail != null && !videos.contains(videoDetail)) videoDetail = null;

                    clampScreenSelection(Screen.MUSIC, music.size());
                    clampScreenSelection(Screen.PHOTOS, photos.size());
                    clampScreenSelection(Screen.VIDEOS, videos.size());
                }
                catch (InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                    LOG.warning("Library scan interrupted", e);
                }
                catch (ExecutionException e) { LOG.error("Library scan failed", e); }
                finally
                {
                    libraryLoading = false;
                    rowsCacheScreen = null; // library contents changed
                    view.repaint();
                    if (libraryReloadQueued)
                    {
                        libraryReloadQueued = false;
                        refreshLibrary();
                    }
                }
            }
        }.execute();
    }

    private void refreshDevice()
    {
        if (deviceLoading) return;

        deviceLoading = true;
        deviceError = null;
        view.repaint();

        new SwingWorker<DeviceSnapshot, Void>()
        {
            @Override
            protected DeviceSnapshot doInBackground()
            {
                String adb = finder.findAdb().orElse(null);
                if (adb == null)
                {
                    LOG.error("adb not found for device refresh");
                    return new DeviceSnapshot(null, null, "adb not found");
                }

                try
                {
                    Adb.Device collected = new Adb().collect();
                    if (collected.serial().isBlank() || collected.storageTotal() <= 0)
                    {
                        LOG.warning("No device connected");
                        return new DeviceSnapshot(null, adb, "No device connected");
                    }
                    LOG.info("Device refreshed: %s", collected);
                    return new DeviceSnapshot(collected, adb, null);
                }
                catch (RuntimeException e)
                {
                    LOG.error("Device collect failed", e);
                    return new DeviceSnapshot(null, adb, e.getMessage());
                }
            }

            @Override
            protected void done()
            {
                try
                {
                    DeviceSnapshot snapshot = get();
                    device = snapshot.device();
                    adbPath = snapshot.adbPath();
                    deviceError = snapshot.error();
                }
                catch (InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                    LOG.warning("Device lookup interrupted", e);
                    deviceError = "Device lookup interrupted";
                }
                catch (ExecutionException e)
                {
                    deviceError = rootMessage(e);
                    LOG.error("Device lookup failed: " + deviceError, e);
                }
                finally
                {
                    deviceLoading = false;
                    if (screen == Screen.EXTRAS) ensureSelection();
                    view.repaint();
                }
            }
        }.execute();
    }

    private void clampScreenSelection(Screen target, int count)
    {
        if (count <= 0)
        {
            selections.put(target, 0);
            return;
        }
        selections.put(target, clamp(selections.getOrDefault(target, 0), 0, count - 1));
    }

    // ---------------------------------------------------------------- text input overlay

    private void beginEdit(String title, String initial, boolean digitsOnly, int maxLength,
                           Function<String, Boolean> commit)
    {
        LOG.debug("beginEdit title=%s initial=%s digitsOnly=%s maxLength=%d", title, initial, digitsOnly, maxLength);
        editing = true;
        editTitle = title;
        editValue = initial == null ? "" : initial;
        editDigitsOnly = digitsOnly;
        editMaxLength = maxLength;
        editCommit = commit;
        view.repaint();
    }

    private void commitEdit()
    {
        if (!editing) return;

        boolean accepted = editCommit != null && Boolean.TRUE.equals(editCommit.apply(editValue));
        LOG.debug("commitEdit value=%s accepted=%s", editValue, accepted);
        if (accepted)
        {
            editing = false;
            editTitle = "";
            editValue = "";
            editCommit = null;
            ensureSelection();
            view.repaint();
        }
    }

    private void cancelEdit()
    {
        editing = false;
        editTitle = "";
        editValue = "";
        editCommit = null;
        view.repaint();
    }

    void typeCharacter(char character)
    {
        if (!editing) return;
        if (character < 32 || character == 127) return;
        if (editDigitsOnly && !Character.isDigit(character)) return;
        if (editValue.length() >= editMaxLength) return;

        editValue += character;
        view.repaint();
    }

    void deleteCharacter()
    {
        if (!editing || editValue.isEmpty()) return;
        editValue = editValue.substring(0, editValue.length() - 1);
        view.repaint();
    }

    // ---------------------------------------------------------------- helpers

    private void ensureSelection()
    {
        List<Row> rows = rows();
        if (rows.isEmpty()) return;

        int index = clamp(selections.getOrDefault(screen, 0), 0, rows.size() - 1);
        if (rows.get(index).enabled())
        {
            selections.put(screen, index);
            return;
        }

        for (int i = index; i < rows.size(); i++)
            if (rows.get(i).enabled())
            {
                selections.put(screen, i);
                return;
            }

        for (int i = index - 1; i >= 0; i--)
            if (rows.get(i).enabled())
            {
                selections.put(screen, i);
                return;
            }
    }

    public void selectRow(int index)
    {
        List<Row> rows = rows();
        if (index < 0 || index >= rows.size() || !rows.get(index).enabled()) return;
        selections.put(screen, index);
        view.repaint();
    }

    public void activateRow(int index)
    {
        selectRow(index);
        if (selectedIndex() == index) activate();
    }

    public void showToast(String message)
    {
        LOG.info("Toast: %s", message);
        toastText = message;
        toastUntil = System.currentTimeMillis() + 3500;
        view.repaint();
    }

    private static String onOff(boolean value)
    {
        return value ? "On" : "Off";
    }

    private static String displayName(Path path)
    {
        if (path == null) return "";
        String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name;
    }

    private static String parentName(Path path)
    {
        if (path == null) return "Unknown";
        Path parent = path.getParent();
        if (parent == null || parent.getFileName() == null) return "Unknown";
        return parent.getFileName().toString();
    }

    private String storageSummary()
    {
        if (device == null || device.storageTotal() <= 0) return "Unavailable";

        long total = device.storageTotal();
        long free = Math.max(0, device.storageAvailable());
        long used = Math.max(0, device.storageUsed());
        return formatMegabytes(used) + " / " + formatMegabytes(total) + "  (" + formatMegabytes(free) + " free)";
    }

    static String formatMegabytes(long megabytes)
    {
        if (megabytes < 0) return "Unknown";
        if (megabytes >= 1024L * 1024L)
            return String.format(Locale.ROOT, "%.1f TB", megabytes / (1024.0 * 1024.0));
        if (megabytes >= 1024L)
            return String.format(Locale.ROOT, "%.1f GB", megabytes / 1024.0);
        return megabytes + " MB";
    }

    static String formatDuration(long millis)
    {
        long seconds = Math.max(0, millis) / 1000;
        long minutes = seconds / 60;
        seconds %= 60;
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    private static int clamp(int value, int min, int max)
    {
        return Math.max(min, Math.min(max, value));
    }

    // ---------------------------------------------------------------- keyboard

    private void installKeys()
    {
        bind("UP", "scrollUp", () -> scroll(-1));
        bind("DOWN", "scrollDown", () -> scroll(1));
        bind("LEFT", "previous", () -> horizontal(-1));
        bind("RIGHT", "next", () -> horizontal(1));
        bind("ENTER", "center", this::activate);
        bind("SPACE", "playPause", this::togglePlayback);
        bind("ESCAPE", "escape", () -> {
            if (editing) cancelEdit();
            else back();
        });
        bind("BACK_SPACE", "backspace", () -> {
            if (editing) deleteCharacter();
            else back();
        });

        view.addKeyListener(new KeyAdapter()
        {
            @Override
            public void keyTyped(KeyEvent e)
            {
                if (editing && !e.isControlDown() && !e.isMetaDown())
                    typeCharacter(e.getKeyChar());
            }
        });
    }

    private void bind(String key, String name, Runnable action)
    {
        view.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(key), name);
        view.getActionMap().put(name, new AbstractAction()
        {
            @Override
            public void actionPerformed(ActionEvent e)
            {
                action.run();
            }
        });
    }
}
