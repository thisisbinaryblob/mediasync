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

        return new Entries(
                scanDir(music, Media.Kind.MUSIC),
                scanDir(pictures, Media.Kind.PICTURES),
                scanDir(videos, Media.Kind.VIDEO));
    }

    private static List<Path> scanDir(Path root, Media.Kind wanted)
    {
        if (root == null || !Files.isDirectory(root)) return List.of();

        List<Path> found = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root, 8))
        {
            stream.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .filter(path -> Media.classifyFile(path.toString()) == wanted)
                    .limit(MAX_PER_KIND)
                    .forEach(found::add);
        }
        catch (IOException | RuntimeException ignored)
        {
            return List.of();
        }

        found.sort(Comparator.comparing(path -> path.getFileName().toString().toLowerCase()));
        return List.copyOf(found);
    }
}
