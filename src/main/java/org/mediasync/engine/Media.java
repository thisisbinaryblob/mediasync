package org.mediasync.engine;

import java.nio.file.*;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;

public class Media
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("Media");
    public enum Kind { PICTURES, MUSIC, VIDEO, OTHER }

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif",
            "tif", "tiff", "dng", "raw", "jfif");
    private static final Set<String> AUDIO_EXTENSIONS = Set.of(
            "mp3", "m4a", "aac", "wav", "wave", "flac", "ogg", "oga",
            "opus", "wma", "aiff", "aif", "mid", "midi", "amr");
    private static final Set<String> VIDEO_EXTENSIONS = Set.of(
            "mp4", "m4v", "mov", "mkv", "avi", "webm", "3gp", "3g2",
            "flv", "wmv", "mpg", "mpeg", "ts", "m2ts", "mts");

    private final Path picturesDir;
    private final Path musicDir;
    private final Path videosDir;
    private final Path other;

    public Media(Path picturesDir, Path musicDir, Path videosDir, Path otherDir)
    {
        this.picturesDir = picturesDir;
        this.musicDir = musicDir;
        this.videosDir = videosDir;
        this.other = otherDir;
    }

    /**
     * Classifies a remote file. The file does not exist on the local disk yet,
     * so the extension is the only reliable source of truth here.
     */
    public Kind classify(String filename)
    {
        return classifyFile(filename);
    }

    public static Kind classifyFile(String filename)
    {
        String extension = extensionOf(filename);

        if (IMAGE_EXTENSIONS.contains(extension)) return Kind.PICTURES;
        if (AUDIO_EXTENSIONS.contains(extension)) return Kind.MUSIC;
        if (VIDEO_EXTENSIONS.contains(extension)) return Kind.VIDEO;

        // Fallback for local files or unusual names: ask the platform.
        try
        {
            Path path = Paths.get(filename);
            if (!Files.exists(path)) return Kind.OTHER;

            String mime = Files.probeContentType(path);
            if (mime == null)
            {
                LOG.debug("probeContentType returned null for %s", path);
                return Kind.OTHER;
            }

            if (mime.startsWith("image/")) return Kind.PICTURES;
            if (mime.startsWith("audio/")) return Kind.MUSIC;
            if (mime.startsWith("video/")) return Kind.VIDEO;
        }
        catch (IOException | RuntimeException e)
        {
            LOG.warning("Content-type probe failed for " + filename + "; classifying as OTHER", e);
        }

        return Kind.OTHER;
    }

    private static String extensionOf(String filename)
    {
        if (filename == null) return "";
        String name = filename;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);

        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public Path targetDir(Kind k)
    {
        return switch (k) {
            case PICTURES -> picturesDir;
            case VIDEO -> videosDir;
            case MUSIC -> musicDir;
            case OTHER -> other;
            default -> other;
        };
    }
}
