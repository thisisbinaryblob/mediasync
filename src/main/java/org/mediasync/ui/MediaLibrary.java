package org.mediasync.ui;

import org.mediasync.Finder;
import org.mediasync.engine.Media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Finds the media that lives in the user's local Pictures / Music / Videos
 * folders. The scan runs off the EDT; this class itself is just plain data.
 */
public final class MediaLibrary
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("MediaLibrary");

    public record Entries(List<Path> music, List<Path> photos, List<Path> videos)
    {
        public static Entries empty()
        {
            return new Entries(List.of(), List.of(), List.of());
        }
    }

    private static final int MAX_PER_KIND = 2000;

    private MediaLibrary() {}

    public static Entries scan()
    {
        Finder finder = new Finder();

        Path music = Path.of(finder.findMusic().orElse("Music"));
        Path pictures = Path.of(finder.findPictures().orElse("Pictures"));
        Path videos = Path.of(finder.findVideos().orElse("Videos"));

        LOG.debug("Scanning music=%s pictures=%s videos=%s", music, pictures, videos);
        Entries entries = new Entries(
                scanDir(music, Media.Kind.MUSIC),
                scanDir(pictures, Media.Kind.PICTURES),
                scanDir(videos, Media.Kind.VIDEO));
        LOG.info("Scan complete: %d music, %d photos, %d videos",
                entries.music().size(), entries.photos().size(), entries.videos().size());
        return entries;
    }

    private static List<Path> scanDir(Path root, Media.Kind wanted)
    {
        if (root == null || !Files.isDirectory(root))
        {
            LOG.debug("Skipping %s for %s: not a directory", root, wanted);
            return List.of();
        }

        List<Path> found = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root, 8))
        {
            stream.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .filter(path -> Media.classifyFile(path.toString()) == wanted)
                    .limit(MAX_PER_KIND)
                    .forEach(found::add);
        }
        catch (IOException | RuntimeException e)
        {
            LOG.error("Failed scanning " + root, e);
            return List.of();
        }

        found.sort(Comparator.comparing(path -> path.getFileName().toString().toLowerCase()));
        return List.copyOf(found);
    }
}
