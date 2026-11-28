package org.mediasync.ui;

import org.mediasync.Main;
import org.mediasync.engine.Sync;
import org.mediasync.ui.SvgImages;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.Buffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;

/** Paints the 320x240 iPod screen for every screen of the application. */
public final class ScreenPainter
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("ScreenPainter");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static BufferedImage logo = null;
    private static boolean logoLoaded = false;

    private ScreenPainter() {}

    public static void paint(Graphics2D g, IPodFrame app)
    {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        g.setColor(Color.WHITE);
        g.fillRect(0, 0, IPodTheme.SCREEN_WIDTH, IPodTheme.SCREEN_HEIGHT);

        IPodFrame.Screen screen = app.screen();

        if (screen == IPodFrame.Screen.PHOTO_VIEW)
        {
            paintPhotoView(g, app);
        }
        else
        {
            paintStatusBar(g, app);
            paintHeader(g, app.title());

            switch (screen)
            {
                case MAIN, MUSIC, VIDEOS, EXTRAS, SETTINGS, DESTINATION -> paintList(g, app);
                case PHOTOS -> paintPhotoGrid(g, app);
                case SYNC -> paintSync(g, app);
                case ABOUT -> paintAbout(g, app);
                case NOW_PLAYING -> paintNowPlaying(g, app);
                case VIDEO_DETAIL -> paintVideoDetail(g, app);
                default -> {}
            }
        }

        if (app.editing()) paintEditor(g, app);
        if (app.toast() != null) paintToast(g, app.toast());
    }

    // ---------------------------------------------------------------- chrome

    private static void paintStatusBar(Graphics2D g, IPodFrame app)
    {
        g.setColor(new Color(0xf7f7f7));
        g.fillRect(0, 0, IPodTheme.SCREEN_WIDTH, IPodTheme.STATUS_HEIGHT);
        g.setColor(new Color(0xc9c9c9));
        g.drawLine(0, IPodTheme.STATUS_HEIGHT - 1, IPodTheme.SCREEN_WIDTH, IPodTheme.STATUS_HEIGHT - 1);

        if (app.syncing()) drawSyncGlyph(g, 8, 5);
        else if (app.isPlaying()) drawPlayGlyph(g, 9, 5, 7, 10, new Color(0x3b3b3b));

        g.setFont(IPodTheme.font(Font.PLAIN, 9));
        g.setColor(new Color(0x666666));
        String time = LocalTime.now().format(CLOCK);
        int timeWidth = g.getFontMetrics().stringWidth(time);
        g.drawString(time, IPodTheme.SCREEN_WIDTH / 2 - timeWidth / 2, 14);

        drawBattery(g, 291, 5, 21, 10, 0.82f);
    }

    private static void drawSyncGlyph(Graphics2D g, int x, int y)
    {
        g.setColor(new Color(0x3b6fb0));
        g.setStroke(new BasicStroke(1.4f));
        g.drawArc(x, y, 9, 9, 40, 260);
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(x + 8, y + 1);
        arrow.lineTo(x + 11, y + 2);
        arrow.lineTo(x + 8, y + 4);
        arrow.closePath();
        g.fill(arrow);
    }

    private static void drawPlayGlyph(Graphics2D g, int x, int y, int w, int h, Color color)
    {
        Path2D triangle = new Path2D.Double();
        triangle.moveTo(x, y);
        triangle.lineTo(x, y + h);
        triangle.lineTo(x + w, y + h / 2.0);
        triangle.closePath();
        g.setColor(color);
        g.fill(triangle);
    }

    private static void drawBattery(Graphics2D g, int x, int y, int width, int height, float level)
    {
        g.setColor(new Color(0x6f6f6f));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x, y, width, height, 2, 2));
        g.fillRect(x + width + 1, y + 3, 2, 4);

        int innerWidth = Math.round((width - 3) * Math.max(0, Math.min(1, level)));
        g.setColor(new Color(0x77bd45));
        g.fill(new RoundRectangle2D.Double(x + 2, y + 2, innerWidth, height - 3, 1, 1));
    }

    private static void paintHeader(Graphics2D g, String title)
    {
        int y = IPodTheme.STATUS_HEIGHT;
        int height = IPodTheme.HEADER_HEIGHT;

        g.setPaint(new GradientPaint(0, y, IPodTheme.HEADER_TOP, 0, y + height, IPodTheme.HEADER_BOTTOM));
        g.fillRect(0, y, IPodTheme.SCREEN_WIDTH, height);

        g.setColor(new Color(255, 255, 255, 70));
        g.drawLine(0, y + 1, IPodTheme.SCREEN_WIDTH, y + 1);

        g.setFont(IPodTheme.font(Font.BOLD, 14));
        FontMetrics metrics = g.getFontMetrics();
        int textWidth = metrics.stringWidth(title);
        int textX = (IPodTheme.SCREEN_WIDTH - textWidth) / 2;
        int baseline = y + 22;

        g.setColor(new Color(0, 0, 0, 70));
        g.drawString(title, textX + 1, baseline + 1);
        g.setColor(Color.WHITE);
        g.drawString(title, textX, baseline);

        g.setColor(IPodTheme.HEADER_EDGE);
        g.drawLine(0, y + height - 1, IPodTheme.SCREEN_WIDTH, y + height - 1);
    }

    // ---------------------------------------------------------------- list

    private static void paintList(Graphics2D g, IPodFrame app)
    {
        List<IPodFrame.Row> rows = app.rows();
        if (rows.isEmpty())
        {
            String title = switch (app.screen())
            {
                case MUSIC -> "No Music";
                case VIDEOS -> "No Videos";
                case PHOTOS -> "No Photos";
                default -> "Nothing Here";
            };
            String subtitle = switch (app.screen())
            {
                case MUSIC -> "Add songs to your Music folder";
                case VIDEOS -> "Add videos to your Videos folder";
                case PHOTOS -> "Add pictures to your Pictures folder";
                default -> "Sync your device to get started";
            };
            paintEmpty(g, app.screen() == IPodFrame.Screen.VIDEOS
                    ? EmptyIcon.VIDEO : EmptyIcon.MUSIC, title, subtitle);
            return;
        }

        int selected = app.selectedIndex();
        int offset = app.listOffset(IPodTheme.VISIBLE_ROWS);
        int visible = Math.min(IPodTheme.VISIBLE_ROWS, rows.size() - offset);

        for (int slot = 0; slot < visible; slot++)
        {
            int index = offset + slot;
            int y = IPodTheme.LIST_TOP + slot * IPodTheme.ROW_HEIGHT;
            paintRow(g, rows.get(index), y, index == selected);
        }

        paintScrollbar(g, rows.size(), selected, offset, IPodTheme.VISIBLE_ROWS);
    }

    private static void paintRow(Graphics2D g, IPodFrame.Row row, int y, boolean selected)
    {
        int width = IPodTheme.SCREEN_WIDTH;
        int height = IPodTheme.ROW_HEIGHT;

        if (selected)
        {
            g.setPaint(new GradientPaint(0, y, IPodTheme.SELECT_TOP, 0, y + height, IPodTheme.SELECT_BOTTOM));
            g.fillRect(0, y, width, height);

            g.setColor(new Color(255, 255, 255, 45));
            g.drawLine(0, y, width, y);
        }
        else
        {
            g.setColor(IPodTheme.ROW_BACKGROUND);
            g.fillRect(0, y, width, height);
            g.setColor(IPodTheme.SEPARATOR);
            g.drawLine(8, y + height - 1, width - 8, y + height - 1);
        }

        Color textColor;
        if (!row.enabled()) textColor = IPodTheme.DISABLED;
        else textColor = selected ? IPodTheme.SELECTED_TEXT : IPodTheme.TEXT;

        g.setFont(IPodTheme.font(selected ? Font.BOLD : Font.PLAIN, 12.4f));
        g.setColor(textColor);

        int chevronSpace = row.chevron() ? 22 : 8;
        int valueSpace = 0;

        if (row.value() != null && !row.value().isBlank())
        {
            g.setFont(IPodTheme.font(Font.PLAIN, 10.3f));
            String value = elide(g, row.value(), 158);
            valueSpace = g.getFontMetrics().stringWidth(value) + 12;

            g.setColor(selected ? new Color(255, 255, 255, 225)
                    : valueColor(row, row.enabled()));
            g.drawString(value, width - chevronSpace - valueSpace + 2, y + 20);
        }

        g.setFont(IPodTheme.font(selected ? Font.BOLD : Font.PLAIN, 12.4f));
        g.setColor(textColor);
        String title = elide(g, row.title(), Math.max(40, width - 18 - chevronSpace - valueSpace));
        g.drawString(title, 10, y + 20);

        if (row.chevron())
        {
            drawChevron(g, width - 15, y + height / 2.0, selected);
        }
    }

    private static Color valueColor(IPodFrame.Row row, boolean enabled)
    {
        if (!enabled) return IPodTheme.DISABLED;
        if ("On".equals(row.value())) return IPodTheme.ACCENT;
        if ("Off".equals(row.value())) return new Color(0x999999);
        if ("Running".equals(row.value())) return IPodTheme.ACCENT;
        if ("Done".equals(row.value())) return IPodTheme.GREEN;
        if ("Failed".equals(row.value())) return IPodTheme.RED;
        return IPodTheme.SUBTEXT;
    }

    private static void drawChevron(Graphics2D g, double x, double centerY, boolean selected)
    {
        g.setColor(selected ? new Color(255, 255, 255, 230) : new Color(0xa0a0a0));
        g.setStroke(new BasicStroke(selected ? 1.8f : 1.4f));
        g.drawLine((int) x, (int) centerY - 4, (int) x + 4, (int) centerY);
        g.drawLine((int) x + 4, (int) centerY, (int) x, (int) centerY + 4);
    }

    private static void paintScrollbar(Graphics2D g, int count, int selected, int offset, int visible)
    {
        if (count <= visible) return;

        int x = IPodTheme.SCREEN_WIDTH - 4;
        int top = IPodTheme.LIST_TOP + 3;
        int bottom = IPodTheme.SCREEN_HEIGHT - 3;
        int trackHeight = bottom - top;

        g.setColor(new Color(0xd7d7d7));
        g.fillRect(x, top, 2, trackHeight);

        int thumbHeight = Math.max(18, Math.round(trackHeight * (visible / (float) count)));
        int maxOffset = Math.max(1, count - visible);
        int thumbY = top + Math.round((trackHeight - thumbHeight) * (offset / (float) maxOffset));

        g.setColor(new Color(0x5d8fc7));
        g.fillRoundRect(x - 1, thumbY, 3, thumbHeight, 2, 2);
    }

    private enum EmptyIcon {
        MUSIC("/icons/music-note-symbolic.svg"),
        VIDEO("/icons/clapper-symbolic.svg"),
        PHOTO("/icons/image-missing-symbolic.svg"),
        SYNC("/icons/emote-sad-symbolic.svg"),
        SADPC("/icons/computer-fail-symbolic.svg");

        private final String resourcePath;

        EmptyIcon(String resourcePath)
        { this.resourcePath = resourcePath; }
    }

    private record IconCacheKey(EmptyIcon ei, int size, int argb) {}

    private static final java.util.Map<IconCacheKey, BufferedImage> ICON_CACHE = new ConcurrentHashMap<>();

    private static void drawEmptyIconCentered(Graphics2D g2d, EmptyIcon ie, int cx, int cy, int size, Color c)
    {
        BufferedImage img = getTintedIcon(ie, size, c);
        if (img == null) return;
        int dx = cx - img.getWidth() / 2;
        int dy = cy - img.getHeight() / 2;
        g2d.drawImage(img, dx, dy, null);
    }

    private static BufferedImage getTintedIcon(EmptyIcon ei, int size, Color c)
    {
        int clampedSize = Math.max(1,size);
        int argb = c.getRGB();
        IconCacheKey ick = new IconCacheKey(ei, clampedSize, argb);

        BufferedImage bic = ICON_CACHE.get(ick);
        if (bic != null) return bic;

        BufferedImage raw = SvgImages.readResource(
                ScreenPainter.class,
                ei.resourcePath,
                clampedSize,
                clampedSize
        );

        if (raw == null) return null;
        BufferedImage ti = tintIcon(raw, c);
        ICON_CACHE.put(ick, ti);
        return ti;
    }

    private static BufferedImage tintIcon(BufferedImage src, Color color)
    {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = out.createGraphics();
        try
        {
            g2d.drawImage(src, 0, 0, null);
            g2d.setComposite(java.awt.AlphaComposite.SrcIn);
            g2d.setColor(color);
            g2d.fillRect(0, 0, out.getWidth(), out.getHeight());
        }
        finally
        {
            g2d.dispose();
        }
        return out;
    }

    private static void paintEmpty(Graphics2D g, EmptyIcon icon, String title, String subtitle)
    {
        int centerX = IPodTheme.SCREEN_WIDTH / 2;
        int centerY = 112;

        g.setColor(new Color(0xe1e1e1));
        g.fill(new Ellipse2D.Double(centerX - 30, centerY - 38, 60, 60));

        drawEmptyIconCentered(g,icon,centerX,centerY - 8, 28, new Color(0xaaaaaa));
        g.setFont(IPodTheme.font(Font.BOLD, 14));
        g.setColor(new Color(0x555555));
        int titleWidth = g.getFontMetrics().stringWidth(title);
        g.drawString(title, centerX - titleWidth / 2, 150);

        g.setFont(IPodTheme.font(Font.PLAIN, 10));
        g.setColor(new Color(0x8a8a8a));
        int subtitleWidth = g.getFontMetrics().stringWidth(subtitle);
        g.drawString(subtitle, centerX - subtitleWidth / 2, 167);
    }

    // ---------------------------------------------------------------- photos

    private static void paintPhotoGrid(Graphics2D g, IPodFrame app)
    {
        List<Path> photos = app.photoLibrary();
        if (photos.isEmpty())
        {
            paintEmpty(g, EmptyIcon.PHOTO, "No Photos", "Add pictures to your Pictures folder");
            return;
        }

        int selected = app.photoIndex();
        int page = selected / IPodTheme.PHOTO_PAGE_SIZE;
        int start = page * IPodTheme.PHOTO_PAGE_SIZE;

        for (int slot = 0; slot < IPodTheme.PHOTO_PAGE_SIZE; slot++)
        {
            int index = start + slot;
            if (index >= photos.size()) break;

            int column = slot % IPodTheme.PHOTO_COLS;
            int row = slot / IPodTheme.PHOTO_COLS;
            int x = IPodTheme.PHOTO_GRID_LEFT + column * (IPodTheme.PHOTO_CELL_WIDTH + IPodTheme.PHOTO_GAP);
            int y = IPodTheme.PHOTO_GRID_TOP + row * (IPodTheme.PHOTO_CELL_HEIGHT + IPodTheme.PHOTO_GAP);

            boolean isSelected = index == selected;
            Path path = photos.get(index);

            g.setColor(isSelected ? new Color(0xdcecfb) : new Color(0xf3f3f3));
            g.fillRoundRect(x, y, IPodTheme.PHOTO_CELL_WIDTH, IPodTheme.PHOTO_CELL_HEIGHT, 4, 4);

            BufferedImage image = app.images().get(path,
                    IPodTheme.PHOTO_CELL_WIDTH - 6, IPodTheme.PHOTO_CELL_HEIGHT - 6, app::repaint);

            if (image != null)
            {
                int imageX = x + (IPodTheme.PHOTO_CELL_WIDTH - image.getWidth()) / 2;
                int imageY = y + (IPodTheme.PHOTO_CELL_HEIGHT - image.getHeight()) / 2;
                g.drawImage(image, imageX, imageY, null);
            }
            else
            {
                drawPhotoPlaceholder(g, x + 8, y + 8,
                        IPodTheme.PHOTO_CELL_WIDTH - 16, IPodTheme.PHOTO_CELL_HEIGHT - 16);
            }

            g.setStroke(new BasicStroke(isSelected ? 3f : 1f));
            g.setColor(isSelected ? IPodTheme.ACCENT : new Color(0xbdbdbd));
            g.drawRoundRect(x, y, IPodTheme.PHOTO_CELL_WIDTH, IPodTheme.PHOTO_CELL_HEIGHT, 4, 4);
        }

        Path selectedPath = photos.get(selected);
        g.setFont(IPodTheme.font(Font.PLAIN, 9.3f));
        g.setColor(new Color(0x555555));
        String name = elide(g, selectedPath.getFileName().toString(), 250);
        g.drawString(name, IPodTheme.PHOTO_GRID_LEFT, 230);

        int pageCount = (photos.size() + IPodTheme.PHOTO_PAGE_SIZE - 1) / IPodTheme.PHOTO_PAGE_SIZE;
        String pageLabel = (page + 1) + " / " + pageCount;
        int pageWidth = g.getFontMetrics().stringWidth(pageLabel);
        g.setColor(new Color(0x777777));
        g.drawString(pageLabel, IPodTheme.SCREEN_WIDTH - 8 - pageWidth, 230);
    }

    private static void drawPhotoPlaceholder(Graphics2D g, int x, int y, int width, int height)
    {
        g.setColor(new Color(0xd7d7d7));
        g.fillRoundRect(x, y, width, height, 3, 3);

        g.setColor(new Color(0xa8a8a8));
        g.setStroke(new BasicStroke(1.4f));
        g.draw(new RoundRectangle2D.Double(x + 2, y + 2, width - 4, height - 4, 3, 3));

        Path2D mountain = new Path2D.Double();
        mountain.moveTo(x + 6, y + height - 7);
        mountain.lineTo(x + width * 0.4, y + height * 0.45);
        mountain.lineTo(x + width * 0.65, y + height - 7);
        mountain.closePath();
        g.fill(mountain);
    }

    private static void paintPhotoView(Graphics2D g, IPodFrame app)
    {
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, IPodTheme.SCREEN_WIDTH, IPodTheme.SCREEN_HEIGHT);

        List<Path> photos = app.photoLibrary();
        if (photos.isEmpty())
        {
            paintEmpty(g, EmptyIcon.PHOTO, "No Photos", "Add pictures to your Pictures folder");
            return;
        }

        int index = app.photoIndex();
        Path path = photos.get(index);
        BufferedImage image = app.images().get(path,
                IPodTheme.SCREEN_WIDTH, IPodTheme.SCREEN_HEIGHT, app::repaint);

        if (image != null)
        {
            int x = (IPodTheme.SCREEN_WIDTH - image.getWidth()) / 2;
            int y = (IPodTheme.SCREEN_HEIGHT - image.getHeight()) / 2;
            g.drawImage(image, x, y, null);
        }
        else
        {
            g.setFont(IPodTheme.font(Font.PLAIN, 11));
            g.setColor(new Color(0x9a9a9a));
            String loading = "Loading photo...";
            int width = g.getFontMetrics().stringWidth(loading);
            g.drawString(loading, (IPodTheme.SCREEN_WIDTH - width) / 2, IPodTheme.SCREEN_HEIGHT / 2);
        }

        g.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 170), 0, 28, new Color(0, 0, 0, 0)));
        g.fillRect(0, 0, IPodTheme.SCREEN_WIDTH, 28);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.3f));
        g.setColor(new Color(255, 255, 255, 220));
        String name = elide(g, path.getFileName().toString(), 235);
        g.drawString(name, 8, 14);

        String counter = (index + 1) + " / " + photos.size();
        int counterWidth = g.getFontMetrics().stringWidth(counter);
        g.drawString(counter, IPodTheme.SCREEN_WIDTH - 8 - counterWidth, 14);

        if (index > 0) drawPhotoArrow(g, 8, IPodTheme.SCREEN_HEIGHT / 2, false);
        if (index < photos.size() - 1)
            drawPhotoArrow(g, IPodTheme.SCREEN_WIDTH - 8, IPodTheme.SCREEN_HEIGHT / 2, true);

        g.setPaint(new GradientPaint(0, IPodTheme.SCREEN_HEIGHT - 22, new Color(0, 0, 0, 0),
                0, IPodTheme.SCREEN_HEIGHT, new Color(0, 0, 0, 150)));
        g.fillRect(0, IPodTheme.SCREEN_HEIGHT - 22, IPodTheme.SCREEN_WIDTH, 22);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.5f));
        g.setColor(new Color(255, 255, 255, 190));
        String hint = "MENU: back    \u25C0 \u25B6: browse";
        int hintWidth = g.getFontMetrics().stringWidth(hint);
        g.drawString(hint, (IPodTheme.SCREEN_WIDTH - hintWidth) / 2, IPodTheme.SCREEN_HEIGHT - 7);
    }

    private static void drawPhotoArrow(Graphics2D g, int x, int centerY, boolean right)
    {
        g.setColor(new Color(255, 255, 255, 120));
        Path2D arrow = new Path2D.Double();
        if (right)
        {
            arrow.moveTo(x - 3, centerY - 9);
            arrow.lineTo(x + 4, centerY);
            arrow.lineTo(x - 3, centerY + 9);
        }
        else
        {
            arrow.moveTo(x + 3, centerY - 9);
            arrow.lineTo(x - 4, centerY);
            arrow.lineTo(x + 3, centerY + 9);
        }
        arrow.closePath();
        g.fill(arrow);
    }

    // ---------------------------------------------------------------- now playing

    private static void paintNowPlaying(Graphics2D g, IPodFrame app)
    {
        g.setPaint(new GradientPaint(0, IPodTheme.LIST_TOP, new Color(0xf7f7f7),
                0, IPodTheme.SCREEN_HEIGHT, new Color(0xe7e7e7)));
        g.fillRect(0, IPodTheme.LIST_TOP, IPodTheme.SCREEN_WIDTH,
                IPodTheme.SCREEN_HEIGHT - IPodTheme.LIST_TOP);

        if (!app.hasTrack())
        {
            paintEmpty(g, EmptyIcon.MUSIC, "Nothing Playing", "Choose a song in Music");
            return;
        }

        int artX = 14;
        int artY = 64;
        int artSize = 88;

        g.setColor(new Color(0xcecece));
        g.fillRoundRect(artX, artY, artSize, artSize, 4, 4);

        BufferedImage art = app.images().get(app.artworkPath(), artSize - 4, artSize - 4, app::repaint);
        if (art != null)
        {
            int x = artX + (artSize - art.getWidth()) / 2;
            int y = artY + (artSize - art.getHeight()) / 2;
            g.drawImage(art, x, y, null);
        }
        else
        {
            g.setColor(new Color(0xe3e3e3));
            g.fillRoundRect(artX + 3, artY + 3, artSize - 6, artSize - 6, 3, 3);
            g.setColor(new Color(0x9c9c9c));
            drawEmptyIconCentered(g, EmptyIcon.MUSIC, artX + artSize / 2,artY + artSize / 2 - 2, 32, new Color(0x9c9c9c));
        }

        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0xb7b7b7));
        g.drawRoundRect(artX, artY, artSize, artSize, 4, 4);

        int textX = 114;
        int textWidth = 196;

        g.setFont(IPodTheme.font(Font.BOLD, 13));
        g.setColor(IPodTheme.TEXT);
        int nextY = drawWrapped(g, app.trackTitle(), textX, 74, textWidth, 2, 15);

        g.setFont(IPodTheme.font(Font.PLAIN, 10.5f));
        g.setColor(IPodTheme.SUBTEXT);
        g.drawString(elide(g, app.trackArtist(), textWidth), textX, Math.min(nextY + 4, 118));

        g.setFont(IPodTheme.font(Font.PLAIN, 9.5f));
        g.setColor(new Color(0x8d8d8d));
        g.drawString(elide(g, app.trackAlbum(), textWidth), textX, Math.min(nextY + 18, 132));

        long length = app.trackLengthMillis();
        long position = app.trackPositionMillis();
        float progress = length > 0 ? Math.max(0, Math.min(1, position / (float) length)) : 0f;

        int barX = 14;
        int barY = 166;
        int barWidth = 292;
        int barHeight = 7;

        g.setColor(new Color(0xc9c9c9));
        g.fillRoundRect(barX, barY, barWidth, barHeight, 4, 4);

        if (progress > 0)
        {
            g.setPaint(new GradientPaint(0, barY, new Color(0x85bcf2),
                    0, barY + barHeight, new Color(0x2e6dbd)));
            g.fillRoundRect(barX, barY, Math.max(4, Math.round(barWidth * progress)),
                    barHeight, 4, 4);
        }

        g.setStroke(new BasicStroke(0.8f));
        g.setColor(new Color(0x9d9d9d));
        g.drawRoundRect(barX, barY, barWidth, barHeight, 4, 4);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.8f));
        g.setColor(new Color(0x666666));
        g.drawString(IPodFrame.formatDuration(position), barX, barY + 20);

        String total = length > 0 ? IPodFrame.formatDuration(length) : "--:--";
        int totalWidth = g.getFontMetrics().stringWidth(total);
        g.drawString(total, barX + barWidth - totalWidth, barY + 20);

        if (length <= 0)
        {
            g.setColor(new Color(0x9a6b32));
            String note = "Preview unavailable for this format";
            int noteWidth = g.getFontMetrics().stringWidth(note);
            g.drawString(note, (IPodTheme.SCREEN_WIDTH - noteWidth) / 2, 200);
        }

        drawShuffleRepeat(g, 130, 211);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.3f));
        g.setColor(new Color(0x8a8a8a));
        String hint = "Center: play/pause    \u25C0 \u25B6: track";
        int hintWidth = g.getFontMetrics().stringWidth(hint);
        g.drawString(hint, (IPodTheme.SCREEN_WIDTH - hintWidth) / 2, 228);
    }

    private static void drawShuffleRepeat(Graphics2D g, int x, int y)
    {
        g.setColor(new Color(0xb2b2b2));
        g.setStroke(new BasicStroke(1.3f));

        Path2D shuffle = new Path2D.Double();
        shuffle.moveTo(x, y);
        shuffle.lineTo(x + 8, y);
        shuffle.lineTo(x + 14, y + 7);
        g.draw(shuffle);

        Path2D shuffle2 = new Path2D.Double();
        shuffle2.moveTo(x, y + 7);
        shuffle2.lineTo(x + 4, y + 7);
        shuffle2.lineTo(x + 10, y);
        g.draw(shuffle2);

        g.fill(new Path2D.Double()
        {{
            moveTo(x + 14, y + 4);
            lineTo(x + 18, y + 7);
            lineTo(x + 14, y + 10);
            closePath();
        }});

        int rx = x + 34;
        g.draw(new RoundRectangle2D.Double(rx, y - 1, 15, 9, 4, 4));
        Path2D repeatArrow = new Path2D.Double();
        repeatArrow.moveTo(rx + 15, y + 2);
        repeatArrow.lineTo(rx + 18, y + 4);
        repeatArrow.lineTo(rx + 15, y + 6);
        repeatArrow.closePath();
        g.fill(repeatArrow);
    }

    // ---------------------------------------------------------------- sync

    private static void paintSync(Graphics2D g, IPodFrame app)
    {
        g.setPaint(new GradientPaint(0, IPodTheme.LIST_TOP, Color.WHITE,
                0, IPodTheme.SCREEN_HEIGHT, new Color(0xededed)));
        g.fillRect(0, IPodTheme.LIST_TOP, IPodTheme.SCREEN_WIDTH,
                IPodTheme.SCREEN_HEIGHT - IPodTheme.LIST_TOP);

        if (app.syncing()) paintSyncing(g, app);
        else if (app.syncError() != null) paintSyncError(g, app);
        else if (app.syncResult() != null) paintSyncDone(g, app);
        else paintSyncReady(g, app);
    }

    private static void paintSyncing(Graphics2D g, IPodFrame app)
    {
        g.setFont(IPodTheme.font(Font.BOLD, 15));
        g.setColor(IPodTheme.TEXT);
        centered(g, "Syncing your media", 78);

        g.setFont(IPodTheme.font(Font.PLAIN, 10));
        g.setColor(IPodTheme.SUBTEXT);
        centered(g, app.syncPhase(), 96);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.5f));
        g.setColor(new Color(0x7a7a7a));
        String file = app.syncFile() == null || app.syncFile().isBlank()
                ? "Looking for new files..." : app.syncFile();
        centered(g, elide(g, file, 286), 116);

        int barX = 30;
        int barY = 132;
        int barWidth = 260;
        int barHeight = 12;

        g.setColor(new Color(0xcfcfcf));
        g.fillRoundRect(barX, barY, barWidth, barHeight, 6, 6);

        if (app.syncTotal() > 0)
        {
            float progress = Math.max(0f, Math.min(1f, app.syncCurrent() / (float) app.syncTotal()));
            g.setPaint(new GradientPaint(0, barY, new Color(0x8ec2f5),
                    0, barY + barHeight, new Color(0x2f6fc4)));
            g.fillRoundRect(barX + 1, barY + 1,
                    Math.max(4, Math.round((barWidth - 2) * progress)), barHeight - 2, 5, 5);
        }
        else
        {
            int stripeWidth = 52;
            int offset = (int) ((app.tick() * 9) % (barWidth + stripeWidth)) - stripeWidth;
            Shape oldClip = g.getClip();
            g.clip(new RoundRectangle2D.Double(barX + 1, barY + 1, barWidth - 2, barHeight - 2, 5, 5));
            g.setPaint(new GradientPaint(offset, 0, new Color(0x8ec2f5, true),
                    offset + stripeWidth, 0, new Color(0x2f6fc4)));
            g.fillRect(barX + offset, barY + 1, stripeWidth, barHeight - 2);
            g.setClip(oldClip);
        }

        g.setStroke(new BasicStroke(0.8f));
        g.setColor(new Color(0x9b9b9b));
        g.drawRoundRect(barX, barY, barWidth, barHeight, 6, 6);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.5f));
        g.setColor(new Color(0x555555));
        String count = app.syncTotal() > 0
                ? app.syncCurrent() + " of " + app.syncTotal() + " new files"
                : "Scanning device...";
        centered(g, count, 160);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.5f));
        g.setColor(new Color(0x8a8a8a));
        centered(g, "Already synced files are skipped automatically", 181);
        centered(g, "MENU: run in the background", 225);
    }

    private static void paintSyncError(Graphics2D g, IPodFrame app)
    {
        drawEmptyIconCentered(g, EmptyIcon.SADPC, IPodTheme.SCREEN_WIDTH / 2, 76, 28, IPodTheme.RED);
//        drawCross(g, IPodTheme.SCREEN_WIDTH / 2, 76, 13);

        g.setFont(IPodTheme.font(Font.BOLD, 15));
        g.setColor(IPodTheme.RED);
        centered(g, "Sync failed", 108);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.8f));
        g.setColor(new Color(0x555555));
        int nextY = drawWrapped(g, app.syncError(), 24, 128, 272, 3, 13);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.6f));
        g.setColor(new Color(0x8a8a8a));
        g.drawString("Check that adb is installed and a device is connected.",
                24, Math.min(nextY + 10, 188));

        centered(g, "Center: retry    MENU: back", 225);
    }

    private static void paintSyncDone(Graphics2D g, IPodFrame app)
    {
        Sync.SyncResult result = app.syncResult();

        drawCheck(g, IPodTheme.SCREEN_WIDTH / 2, 73, 13);

        g.setFont(IPodTheme.font(Font.BOLD, 15));
        g.setColor(IPodTheme.GREEN);
        centered(g, "Sync complete", 104);

        int leftX = 38;
        int rightX = 178;
        int firstRow = 128;
        int rowGap = 18;

        g.setFont(IPodTheme.font(Font.PLAIN, 9.6f));
        stat(g, "Copied", String.valueOf(result.copied().size()), leftX, firstRow);
        stat(g, "Already synced", String.valueOf(result.alreadySynced()), rightX, firstRow);

        stat(g, "Skipped", String.valueOf(result.skipped().size()), leftX, firstRow + rowGap);
        stat(g, "Deleted", String.valueOf(result.deleted().size()), rightX, firstRow + rowGap);

        int failed = result.failedPull().size() + result.failedMove().size()
                + result.failedDelete().size();
        stat(g, "Failed", String.valueOf(failed), leftX, firstRow + rowGap * 2);
        stat(g, "Time", String.format(Locale.ROOT, "%.1fs", result.durationMillis() / 1000.0),
                rightX, firstRow + rowGap * 2);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.5f));
        g.setColor(failed > 0 ? IPodTheme.RED : new Color(0x8a8a8a));
        String footnote = failed > 0
                ? failed + " file(s) failed. See the console for details."
                : "All new media has been copied.";
        centered(g, footnote, 194);

        centered(g, "Center: sync again    MENU: back", 225);
    }

    private static void stat(Graphics2D g, String label, String value, int x, int y)
    {
        g.setColor(new Color(0x777777));
        g.drawString(label, x, y);

        g.setFont(IPodTheme.font(Font.BOLD, 9.6f));
        g.setColor(IPodTheme.TEXT);
        int valueWidth = g.getFontMetrics().stringWidth(value);
        g.drawString(value, x + 84 - valueWidth, y);
        g.setFont(IPodTheme.font(Font.PLAIN, 9.6f));
    }

    private static void paintSyncReady(Graphics2D g, IPodFrame app)
    {
        g.setFont(IPodTheme.font(Font.BOLD, 15));
        g.setColor(IPodTheme.TEXT);
        centered(g, "Ready to sync", 88);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.6f));
        g.setColor(IPodTheme.SUBTEXT);
        centered(g, "Remote: " + app.settings().remoteRoot(), 112);
        centered(g, elide(g, "Destination: " + app.settings().destinationLabel(), 286), 128);

        g.setFont(IPodTheme.font(Font.PLAIN, 9));
        g.setColor(new Color(0x8a8a8a));
        centered(g, "Connect an Android device and press center.", 154);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.5f));
        centered(g, app.deviceLoading() ? "Looking for device..."
                : app.device() != null ? "Device ready" : "No device connected", 175);

        centered(g, "Center: start sync    MENU: back", 225);
    }

    private static void drawCheck(Graphics2D g, int cx, int cy, int radius)
    {
        g.setColor(IPodTheme.GREEN);
        g.fill(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(cx - 6, cy, cx - 2, cy + 4);
        g.drawLine(cx - 2, cy + 4, cx + 6, cy - 5);
    }

    private static void drawCross(Graphics2D g, int cx, int cy, int radius)
    {
        g.setColor(IPodTheme.RED);
        g.fill(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(cx - 5, cy - 5, cx + 5, cy + 5);
        g.drawLine(cx + 5, cy - 5, cx - 5, cy + 5);
    }

    // ---------------------------------------------------------------- video / about

    private static void paintVideoDetail(Graphics2D g, IPodFrame app)
    {
        Path video = app.videoDetail();
        if (video == null)
        {
            paintEmpty(g, EmptyIcon.VIDEO, "No Video", "Choose a video first");
            return;
        }

        g.setColor(new Color(0xf4f4f4));
        g.fillRoundRect(46, 62, 228, 84, 6, 6);
        g.setColor(new Color(0xc2c2c2));
        g.setStroke(new BasicStroke(1f));
        g.drawRoundRect(46, 62, 228, 84, 6, 6);

        g.setColor(new Color(0x9b9b9b));
        drawEmptyIconCentered(g, EmptyIcon.VIDEO, IPodTheme.SCREEN_WIDTH / 2, 99, 34, new Color(0x9b9b9b));

        g.setFont(IPodTheme.font(Font.BOLD, 10.5f));
        g.setColor(IPodTheme.TEXT);
        drawWrapped(g, video.getFileName().toString(), 20, 162, 280, 2, 13);

        g.setFont(IPodTheme.font(Font.PLAIN, 9));
        g.setColor(IPodTheme.SUBTEXT);
        g.drawString("Size: " + fileSize(video), 20, 190);
        Path parent = video.getParent();
        g.drawString("Folder: " + (parent == null ? "Unknown" : parent.getFileName()), 20, 203);

        g.setPaint(new GradientPaint(0, 210, IPodTheme.SELECT_TOP, 0, 232, IPodTheme.SELECT_BOTTOM));
        g.fillRoundRect(62, 209, 196, 22, 5, 5);
        g.setFont(IPodTheme.font(Font.BOLD, 9.8f));
        g.setColor(Color.WHITE);
        centered(g, "Open with system player", 224);
    }

    // Called during painting; cache so we don't stat the file every frame.
    private static final java.util.concurrent.ConcurrentMap<Path, String> SIZE_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static String fileSize(Path path)
    {
        String cached = SIZE_CACHE.get(path);
        if (cached != null) return cached;
        try
        {
            long bytes = Files.size(path);
            String label;
            if (bytes >= 1024L * 1024L)
                label = String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
            else if (bytes >= 1024L) label = String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
            else label = bytes + " B";
            SIZE_CACHE.put(path, label);
            return label;
        }
        catch (Exception e)
        {
            LOG.warning("Could not read size of " + path, e);
            SIZE_CACHE.put(path, "Unknown");
            return "Unknown";
        }
    }

    private static void paintAbout(Graphics2D g, IPodFrame app)
    {
        if (!logoLoaded)
        {
            logoLoaded = true;
            try (InputStream in = ScreenPainter.class.getResourceAsStream("/images/MediAsync.png"))
            {
                if (in != null) logo = ImageIO.read(in);
                if (in == null) LOG.warning("Logo resource /images/MediAsync.png not found");
            }
            catch (IOException e) { LOG.warning("Could not load logo image", e); }
        }

        if (logo != null)
        {        
            int maxWidth = 140;
            float ratio = logo.getHeight() / (float) logo.getWidth();
            int drawWidth = maxWidth;
            int drawHeight = Math.round(drawWidth * ratio);

            int logoX = (IPodTheme.SCREEN_WIDTH - drawWidth) / 2;
            int logoY = 78 - drawHeight / 2;

            g.drawImage(logo, logoX, logoY, drawWidth, drawHeight, null);
        }
        else
        {
            Point2D center = new Point2D.Double(IPodTheme.SCREEN_WIDTH / 2.0, 78);
            g.setPaint(new RadialGradientPaint(center, 28,
                    new float[]{0f, 1f},
                    new Color[]{new Color(0x8fc2f5), new Color(0x2d5b9e)}));
            g.fill(new Ellipse2D.Double(center.getX() - 23, center.getY() - 23, 46, 46));
            g.setColor(new Color(255, 255, 255, 220));
            drawPlayGlyph(g, (int) center.getX() - 6, (int) center.getY() - 9, 13, 18, Color.WHITE);
        }

        g.setFont(IPodTheme.font(Font.BOLD, 18));
        g.setColor(IPodTheme.TEXT);
        centered(g, "MediAsync", 128);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.5f));
        g.setColor(IPodTheme.SUBTEXT);
        centered(g, Main.VERSION, 144);

        g.setFont(IPodTheme.font(Font.PLAIN, 9.2f));
        g.setColor(new Color(0x666666));
        centered(g, "iPod Classic 5 interface", 166);
        centered(g, "GNU GPL v3  \u00B7  Java Swing", 180);
        centered(g, "ADB by Google (Apache 2.0)", 194);
        centered(g, "photos, music and videos", 208);

        g.setFont(IPodTheme.font(Font.PLAIN, 8.3f));
        g.setColor(new Color(0x9a9a9a));
        centered(g, "MENU: back", 228);
    }

    // ---------------------------------------------------------------- overlays

    private static void paintEditor(Graphics2D g, IPodFrame app)
    {
        g.setColor(new Color(0, 0, 0, 105));
        g.fillRect(0, 0, IPodTheme.SCREEN_WIDTH, IPodTheme.SCREEN_HEIGHT);

        int x = 22;
        int y = 76;
        int width = 276;
        int height = 90;

        g.setColor(new Color(0, 0, 0, 55));
        g.fillRoundRect(x + 3, y + 3, width, height, 9, 9);

        g.setColor(Color.WHITE);
        g.fillRoundRect(x, y, width, height, 9, 9);

        g.setColor(IPodTheme.HEADER_BOTTOM);
        g.fillRoundRect(x, y, width, 26, 9, 9);
        g.fillRect(x, y + 13, width, 13);

        g.setFont(IPodTheme.font(Font.BOLD, 11));
        g.setColor(Color.WHITE);
        g.drawString(elide(g, app.editTitle(), width - 18), x + 9, y + 17);

        g.setFont(IPodTheme.font(Font.PLAIN, 13));
        g.setColor(IPodTheme.TEXT);
        String value = app.editValue();
        FontMetrics metrics = g.getFontMetrics();
        int start = 0;
        while (start < value.length() - 1 && metrics.stringWidth(value.substring(start)) > width - 28)
            start++;
        if (start > 0) value = value.substring(start);

        int textX = x + 12;
        int textY = y + 50;
        g.drawString(value, textX, textY);

        int caretX = textX + metrics.stringWidth(value);
        if ((app.tick() / 2) % 2 == 0)
        {
            g.setColor(IPodTheme.ACCENT);
            g.drawLine(caretX + 1, textY - 12, caretX + 1, textY + 2);
        }

        g.setFont(IPodTheme.font(Font.PLAIN, 8.5f));
        g.setColor(new Color(0x8a8a8a));
        g.drawString("Enter: save    MENU: cancel", x + 12, y + 75);

        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0xb8b8b8));
        g.drawRoundRect(x, y, width, height, 9, 9);
    }

    private static void paintToast(Graphics2D g, String message)
    {
        g.setFont(IPodTheme.font(Font.PLAIN, 9.2f));
        List<String> lines = wrap(g, message, 286, 2);

        int lineHeight = 12;
        int height = 8 + lines.size() * lineHeight;
        int y = IPodTheme.SCREEN_HEIGHT - height - 6;

        g.setColor(new Color(0, 0, 0, 195));
        g.fillRoundRect(12, y, IPodTheme.SCREEN_WIDTH - 24, height, 7, 7);

        g.setColor(Color.WHITE);
        int baseline = y + 13;
        for (String line : lines)
        {
            int width = g.getFontMetrics().stringWidth(line);
            g.drawString(line, (IPodTheme.SCREEN_WIDTH - width) / 2, baseline);
            baseline += lineHeight;
        }
    }

    // ---------------------------------------------------------------- text helpers

    private static void centered(Graphics2D g, String text, int y)
    {
        int width = g.getFontMetrics().stringWidth(text);
        g.drawString(text, (IPodTheme.SCREEN_WIDTH - width) / 2, y);
    }

    private static String elide(Graphics2D g, String text, int maxWidth)
    {
        if (text == null) return "";

        // Fetch metrics once; rendered width is (in practice) monotonic in the
        // number of kept characters, so binary search beats the old O(n^2)
        // linear scan that re-measured on every single iteration.
        FontMetrics metrics = g.getFontMetrics();
        if (metrics.stringWidth(text) <= maxWidth) return text;

        String ellipsis = "\u2026";
        int lo = 0;
        int hi = text.length();
        while (lo < hi)
        {
            int mid = (lo + hi + 1) >>> 1;
            if (metrics.stringWidth(text.substring(0, mid) + ellipsis) <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        return text.substring(0, lo) + ellipsis;
    }

    private static int drawWrapped(Graphics2D g, String text, int x, int y,
                                   int maxWidth, int maxLines, int lineHeight)
    {
        List<String> lines = wrap(g, text, maxWidth, maxLines);
        int baseline = y;
        for (String line : lines)
        {
            g.drawString(line, x, baseline);
            baseline += lineHeight;
        }
        return baseline;
    }

    private static List<String> wrap(Graphics2D g, String text, int maxWidth, int maxLines)
    {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank())
        {
            lines.add("");
            return lines;
        }

        FontMetrics metrics = g.getFontMetrics();
        for (String paragraph : text.split("\\R"))
        {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.strip().split("\\s+"))
            {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (metrics.stringWidth(candidate) <= maxWidth)
                {
                    line.setLength(0);
                    line.append(candidate);
                }
                else
                {
                    if (!line.isEmpty()) lines.add(line.toString());
                    line.setLength(0);
                    line.append(elide(g, word, maxWidth));
                }
            }
            if (!line.isEmpty()) lines.add(line.toString());
        }

        if (lines.size() > maxLines)
        {
            List<String> limited = new ArrayList<>(lines.subList(0, maxLines));
            String last = limited.get(maxLines - 1);
            limited.set(maxLines - 1, elide(g, last + "\u2026", maxWidth));
            return limited;
        }

        return lines;
    }
}
