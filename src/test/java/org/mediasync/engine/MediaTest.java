package org.mediasync.engine;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MediaTest
{
    @Test
    void classifiesRemotePathsByExtension()
    {
        assertEquals(Media.Kind.PICTURES,
                Media.classifyFile("/sdcard/DCIM/Camera/IMG_0001.JPG"));
        assertEquals(Media.Kind.MUSIC,
                Media.classifyFile("/sdcard/Music/song.mp3"));
        assertEquals(Media.Kind.MUSIC,
                Media.classifyFile("/sdcard/Music/album/track.flac"));
        assertEquals(Media.Kind.VIDEO,
                Media.classifyFile("/sdcard/Movies/clip.MP4"));
        assertEquals(Media.Kind.OTHER,
                Media.classifyFile("/sdcard/Download/archive.xyz"));
    }

    @Test
    void audioGoesToTheMusicFolder()
    {
        Media media = new Media(
                Path.of("Pictures"),
                Path.of("Music"),
                Path.of("Videos"),
                Path.of("Other"));

        assertEquals(Path.of("Music"), media.targetDir(Media.Kind.MUSIC));
        assertEquals(Path.of("Pictures"), media.targetDir(Media.Kind.PICTURES));
        assertEquals(Path.of("Videos"), media.targetDir(Media.Kind.VIDEO));
        assertEquals(Path.of("Other"), media.targetDir(Media.Kind.OTHER));
    }
}
