package org.mediasync.ui;

import java.awt.Color;
import java.awt.Font;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** All visual constants for the iPod Classic (5th generation) look. */
public final class IPodTheme
{
    private IPodTheme() {}

    public static final int SCREEN_WIDTH = 320;
    public static final int SCREEN_HEIGHT = 240;

    public static final int STATUS_HEIGHT = 20;
    public static final int HEADER_HEIGHT = 32;
    public static final int LIST_TOP = STATUS_HEIGHT + HEADER_HEIGHT;
    public static final int ROW_HEIGHT = 31;
    public static final int VISIBLE_ROWS = 6;

    public static final int PHOTO_GRID_LEFT = 8;
    public static final int PHOTO_GRID_TOP = 55;
    public static final int PHOTO_COLS = 3;
    public static final int PHOTO_ROWS = 2;
    public static final int PHOTO_CELL_WIDTH = 98;
    public static final int PHOTO_CELL_HEIGHT = 78;
    public static final int PHOTO_GAP = 5;
    public static final int PHOTO_PAGE_SIZE = PHOTO_COLS * PHOTO_ROWS;

    public static final Color WINDOW_TOP = new Color(0x2a2a2d);
    public static final Color WINDOW_BOTTOM = new Color(0x0e0e10);
    public static final Color BODY_TOP = new Color(0xfdfdfd);
    public static final Color BODY_BOTTOM = new Color(0xc9c9c9);
    public static final Color BODY_EDGE = new Color(0x8d8d8d);
    public static final Color BEZEL = new Color(0x141414);

    public static final Color HEADER_TOP = new Color(0x7fa8dc);
    public static final Color HEADER_BOTTOM = new Color(0x2d5b9e);
    public static final Color HEADER_EDGE = new Color(0x214879);

    public static final Color SELECT_TOP = new Color(0x8ec2f5);
    public static final Color SELECT_BOTTOM = new Color(0x2f6fc4);
    public static final Color ACCENT = new Color(0x2e6bb8);

    public static final Color TEXT = new Color(0x151515);
    public static final Color SUBTEXT = new Color(0x686868);
    public static final Color DISABLED = new Color(0xaaaaaa);
    public static final Color SEPARATOR = new Color(0xd5d5d5);
    public static final Color ROW_BACKGROUND = Color.WHITE;
    public static final Color ROW_ALTERNATE = new Color(0xfafafa);
    public static final Color SELECTED_TEXT = Color.WHITE;

    public static final Color GREEN = new Color(0x4b9b3f);
    public static final Color RED = new Color(0xb63a34);

    public static final Color WHEEL_HIGHLIGHT = new Color(0xf8f8f8);
    public static final Color WHEEL_SHADOW = new Color(0xb7b7b7);
    public static final Color WHEEL_LABEL = new Color(0x777777);
    public static final Color WHEEL_EDGE = new Color(0xb0b0b0);

    // Fonts are immutable, so we hand out shared instances instead of building a
    // new one per call. ScreenPainter alternates between ~20 sizes/styles every
    // frame, so a single-entry cache thrashed; key the cache by (style, size).
    private static final ConcurrentMap<FontKey, Font> FONT_CACHE = new ConcurrentHashMap<>();

    private record FontKey(int style, float size) {}

    public static Font font(int style, float size)
    {
        FontKey key = new FontKey(style, size);
        Font cached = FONT_CACHE.get(key);
        if (cached != null) return cached;

        Font font = new Font("SansSerif", style, 10).deriveFont(size);
        // The set of fonts used is small and fixed; a hard cap is only a guard.
        if (FONT_CACHE.size() < 512)
        {
            Font raced = FONT_CACHE.putIfAbsent(key, font);
            if (raced != null) return raced;
        }
        return font;
    }
}
