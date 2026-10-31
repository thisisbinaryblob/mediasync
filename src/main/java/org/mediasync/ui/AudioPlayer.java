package org.mediasync.ui;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import java.nio.file.Path;

/**
 * Tiny preview player based on Java Sound. Java Sound supports WAV/AIFF/AU out
 * of the box; compressed formats such as MP3 are reported as unsupported
 * instead of pretending to play them.
 */
public final class AudioPlayer
{
    private Clip clip;
    private Path track;
    private String error;

    public boolean play(Path path)
    {
        stopClip();
        track = path;
        error = null;

        if (path == null) return false;

        try (AudioInputStream in = AudioSystem.getAudioInputStream(path.toFile()))
        {
            Clip next = AudioSystem.getClip();
            next.open(in);
            next.start();
            clip = next;
            return true;
        }
        catch (Exception e)
        {
            error = "Java Sound cannot preview this file (WAV/AIFF work best).";
            return false;
        }
    }

    public void toggle()
    {
        if (clip == null)
        {
            if (track != null) play(track);
            return;
        }

        if (clip.isRunning()) clip.stop();
        else
        {
            if (clip.getMicrosecondPosition() >= clip.getMicrosecondLength())
                clip.setMicrosecondPosition(0);
            clip.start();
        }
    }

    public void stopClip()
    {
        if (clip != null)
        {
            try { clip.stop(); } catch (RuntimeException ignored) {}
            try { clip.close(); } catch (RuntimeException ignored) {}
            clip = null;
        }
    }

    public Path track() { return track; }
    public boolean hasTrack() { return track != null; }
    public String error() { return error; }

    public boolean isPlaying()
    {
        return clip != null && clip.isRunning();
    }

    public long positionMillis()
    {
        if (clip == null) return 0;
        try { return clip.getMicrosecondPosition() / 1000L; }
        catch (RuntimeException ignored) { return 0; }
    }

    public long lengthMillis()
    {
        if (clip == null) return 0;
        try { return clip.getMicrosecondLength() / 1000L; }
        catch (RuntimeException ignored) { return 0; }
    }

    public boolean canSeek()
    {
        return clip != null && lengthMillis() > 0;
    }
}
