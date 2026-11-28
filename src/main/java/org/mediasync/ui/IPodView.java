package org.mediasync.ui;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * Draws the physical iPod: white body, inset screen and the click wheel.
 * The wheel supports both button clicks and circular drag scrolling.
 */
public final class IPodView extends JPanel
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("IPodView");

    public enum WheelZone { MENU, PREV, NEXT, PLAY, CENTER }

    private static final double BODY_WIDTH = 388;
    private static final double BODY_HEIGHT = 634;

    private static final double SCREEN_X = 34;
    private static final double SCREEN_Y = 34;
    private static final double SCREEN_WIDTH = IPodTheme.SCREEN_WIDTH;
    private static final double SCREEN_HEIGHT = IPodTheme.SCREEN_HEIGHT;

    private static final double WHEEL_CX = BODY_WIDTH / 2.0;
    private static final double WHEEL_CY = 444;
    private static final double WHEEL_RADIUS = 146;
    private static final double WHEEL_INNER = 62;

    private static final double DRAG_STEP = 0.20;

    // Paints are immutable; share instances instead of rebuilding per frame.
    private static final java.awt.Paint BODY_PAINT =
            new GradientPaint(0f, 0f, IPodTheme.BODY_TOP, 0f, (float) BODY_HEIGHT, IPodTheme.BODY_BOTTOM);
    private static final java.awt.Paint WHEEL_PAINT =
            new RadialGradientPaint(
                    new Point2D.Double(WHEEL_CX - 45, WHEEL_CY - 60),
                    (float) (WHEEL_RADIUS * 1.75),
                    new float[]{0f, 0.55f, 1f},
                    new Color[]{
                            IPodTheme.WHEEL_HIGHLIGHT,
                            new Color(0xe9e9e9),
                            IPodTheme.WHEEL_SHADOW
                    });
    private static final java.awt.Paint CENTER_PAINT =
            new RadialGradientPaint(
                    new Point2D.Double(WHEEL_CX - 18, WHEEL_CY - 24),
                    (float) (WHEEL_INNER * 2.2),
                    new float[]{0f, 1f},
                    new Color[]{new Color(0xfcfcfc), new Color(0xd2d2d2)});

    private final IPodFrame app;

    private boolean wheelDown;
    private boolean centerDown;
    private boolean screenDown;
    private boolean rotated;
    private double lastAngle;
    private double rotationAccumulator;
    private Point pressPoint;
    private WheelZone pressedZone;

    public IPodView(IPodFrame app)
    {
        this.app = app;
        setOpaque(true);
        setFocusable(true);
        setBackground(IPodTheme.WINDOW_BOTTOM);

        MouseAdapter mouse = new MouseAdapter()
        {
            @Override
            public void mousePressed(MouseEvent e)
            {
                handlePress(e.getPoint());
            }

            @Override
            public void mouseDragged(MouseEvent e)
            {
                handleDrag(e.getPoint());
            }

            @Override
            public void mouseReleased(MouseEvent e)
            {
                handleRelease(e.getPoint());
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e)
            {
                requestFocusInWindow();
                app.scroll(e.getWheelRotation() > 0 ? 1 : -1);
            }
        };

        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    @Override
    protected void paintComponent(Graphics graphics)
    {
        super.paintComponent(graphics);

        Graphics2D g = (Graphics2D) graphics.create();
        try
        {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            double[] geometry = geometry();
            int width = getWidth();
            int height = getHeight();
            if (width > 0 && height > 0)
            {
                // Static chrome (background + shadow + body) is rendered once per
                // component size and re-blitted; only screen + wheel are dynamic.
                g.drawImage(chromeImage(width, height, geometry), 0, 0, null);
            }

            g.translate(geometry[1], geometry[2]);
            g.scale(geometry[0], geometry[0]);

            paintScreen(g);
            paintWheel(g);
        }
        finally
        {
            g.dispose();
        }
    }

    private void paintBackground(Graphics2D g)
    {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        g.setPaint(new GradientPaint(0, 0, IPodTheme.WINDOW_TOP, 0, height, IPodTheme.WINDOW_BOTTOM));
        g.fillRect(0, 0, width, height);

        Point2D center = new Point2D.Double(width / 2.0, height * 0.42);
        float radius = (float) Math.max(width, height) * 0.62f;
        g.setPaint(new RadialGradientPaint(center, radius,
                new float[]{0f, 1f},
                new Color[]{new Color(120, 125, 140, 70), new Color(0, 0, 0, 0)}));
        g.fillRect(0, 0, width, height);
    }

    // Cached static layer; built with the exact same drawing code and hints as
    // before, then re-blitted 1:1 so output is unchanged.
    private volatile BufferedImage chromeCache;
    private int chromeWidth;
    private int chromeHeight;

    private BufferedImage chromeImage(int width, int height, double[] geometry)
    {
        BufferedImage cached = chromeCache;
        if (cached != null && chromeWidth == width && chromeHeight == height) return cached;

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D cg = image.createGraphics();
        try
        {
            cg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            cg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            cg.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            paintBackground(cg);

            cg.translate(geometry[1], geometry[2]);
            cg.scale(geometry[0], geometry[0]);

            paintShadow(cg);
            paintBody(cg);
        }
        finally
        {
            cg.dispose();
        }

        chromeCache = image;
        chromeWidth = width;
        chromeHeight = height;
        return image;
    }

    private void paintShadow(Graphics2D g)
    {
        for (int i = 14; i >= 1; i--)
        {
            g.setColor(new Color(0, 0, 0, 9));
            g.fill(new RoundRectangle2D.Double(
                    -i, 4 + i * 0.55,
                    BODY_WIDTH + i * 2, BODY_HEIGHT + i,
                    36 + i * 2, 36 + i * 2));
        }
    }

    private void paintBody(Graphics2D g)
    {
        RoundRectangle2D body = new RoundRectangle2D.Double(
                0, 0, BODY_WIDTH, BODY_HEIGHT, 36, 36);

        g.setPaint(BODY_PAINT);
        g.fill(body);

        g.setStroke(new BasicStroke(1.5f));
        g.setColor(IPodTheme.BODY_EDGE);
        g.draw(body);

        RoundRectangle2D highlight = new RoundRectangle2D.Double(
                1.4, 1.4, BODY_WIDTH - 2.8, BODY_HEIGHT - 2.8, 34, 34);
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(255, 255, 255, 170));
        g.draw(highlight);
    }

    private void paintScreen(Graphics2D g)
    {
        RoundRectangle2D bezel = new RoundRectangle2D.Double(
                SCREEN_X - 8, SCREEN_Y - 8,
                SCREEN_WIDTH + 16, SCREEN_HEIGHT + 16,
                14, 14);

        g.setColor(IPodTheme.BEZEL);
        g.fill(bezel);
        g.setStroke(new BasicStroke(1.3f));
        g.setColor(new Color(0x3b3b3b));
        g.draw(bezel);

        RoundRectangle2D screen = new RoundRectangle2D.Double(
                SCREEN_X, SCREEN_Y, SCREEN_WIDTH, SCREEN_HEIGHT, 3, 3);

        Graphics2D screenGraphics = (Graphics2D) g.create();
        try
        {
            screenGraphics.clip(screen);
            screenGraphics.translate(SCREEN_X, SCREEN_Y);
            ScreenPainter.paint(screenGraphics, app);
        }
        finally
        {
            screenGraphics.dispose();
        }

        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0x060606));
        g.draw(screen);
    }

    private void paintWheel(Graphics2D g)
    {
        double cx = WHEEL_CX;
        double cy = WHEEL_CY;

        g.setColor(new Color(0, 0, 0, 25));
        g.fill(new Ellipse2D.Double(
                cx - WHEEL_RADIUS + 1, cy - WHEEL_RADIUS + 4,
                WHEEL_RADIUS * 2, WHEEL_RADIUS * 2));

        g.setPaint(WHEEL_PAINT);
        g.fill(new Ellipse2D.Double(
                cx - WHEEL_RADIUS, cy - WHEEL_RADIUS,
                WHEEL_RADIUS * 2, WHEEL_RADIUS * 2));

        g.setStroke(new BasicStroke(1.4f));
        g.setColor(IPodTheme.WHEEL_EDGE);
        g.draw(new Ellipse2D.Double(
                cx - WHEEL_RADIUS, cy - WHEEL_RADIUS,
                WHEEL_RADIUS * 2, WHEEL_RADIUS * 2));

        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0xc8c8c8));
        g.draw(new Ellipse2D.Double(
                cx - WHEEL_INNER - 1, cy - WHEEL_INNER - 1,
                (WHEEL_INNER + 1) * 2, (WHEEL_INNER + 1) * 2));

        paintPressedFeedback(g, cx, cy);
        paintWheelLabels(g, cx, cy);

        g.setPaint(CENTER_PAINT);
        g.fill(new Ellipse2D.Double(
                cx - WHEEL_INNER, cy - WHEEL_INNER,
                WHEEL_INNER * 2, WHEEL_INNER * 2));

        g.setStroke(new BasicStroke(1.2f));
        g.setColor(new Color(0xb5b5b5));
        g.draw(new Ellipse2D.Double(
                cx - WHEEL_INNER, cy - WHEEL_INNER,
                WHEEL_INNER * 2, WHEEL_INNER * 2));

        if (centerDown)
        {
            g.setColor(new Color(0, 0, 0, 18));
            g.fill(new Ellipse2D.Double(
                    cx - WHEEL_INNER, cy - WHEEL_INNER,
                    WHEEL_INNER * 2, WHEEL_INNER * 2));
        }
    }

    private void paintPressedFeedback(Graphics2D g, double cx, double cy)
    {
        if (pressedZone == null || pressedZone == WheelZone.CENTER) return;

        double x = cx;
        double y = cy;
        switch (pressedZone)
        {
            case MENU -> y -= 104;
            case PREV -> x -= 104;
            case NEXT -> x += 104;
            case PLAY -> y += 104;
            default -> {}
        }

        g.setColor(new Color(0, 0, 0, 16));
        g.fill(new Ellipse2D.Double(x - 22, y - 18, 44, 36));
    }

    private void paintWheelLabels(Graphics2D g, double cx, double cy)
    {
        g.setColor(IPodTheme.WHEEL_LABEL);

        g.setFont(IPodTheme.font(java.awt.Font.BOLD, 11.5f));
        drawCentered(g, "MENU", cx, cy - 106);

        drawPrevious(g, cx - 104, cy);
        drawNext(g, cx + 104, cy);
        drawPlayPause(g, cx, cy + 106, app.isPlaying());
    }

    private void drawCentered(Graphics2D g, String text, double x, double y)
    {
        int width = g.getFontMetrics().stringWidth(text);
        g.drawString(text, (float) (x - width / 2.0), (float) (y + 4));
    }

    private void drawPrevious(Graphics2D g, double cx, double cy)
    {
        g.fillRect((int) (cx - 10), (int) (cy - 5), 2, 10);
        drawTriangle(g, cx - 6, cy - 5, 6, 10, false);
        drawTriangle(g, cx, cy - 5, 6, 10, false);
    }

    private void drawNext(Graphics2D g, double cx, double cy)
    {
        drawTriangle(g, cx - 6, cy - 5, 6, 10, true);
        drawTriangle(g, cx, cy - 5, 6, 10, true);
        g.fillRect((int) (cx + 8), (int) (cy - 5), 2, 10);
    }

    private void drawPlayPause(Graphics2D g, double cx, double cy, boolean playing)
    {
        if (playing)
        {
            g.fillRect((int) (cx - 5), (int) (cy - 6), 3, 12);
            g.fillRect((int) (cx + 2), (int) (cy - 6), 3, 12);
        }
        else
        {
            drawTriangle(g, cx - 4, cy - 6, 9, 12, true);
        }
    }

    private void drawTriangle(Graphics2D g, double x, double y, double width, double height,
                              boolean pointsRight)
    {
        Path2D path = new Path2D.Double();
        if (pointsRight)
        {
            path.moveTo(x, y);
            path.lineTo(x, y + height);
            path.lineTo(x + width, y + height / 2.0);
        }
        else
        {
            path.moveTo(x + width, y);
            path.lineTo(x + width, y + height);
            path.lineTo(x, y + height / 2.0);
        }
        path.closePath();
        g.fill(path);
    }

    // ---------------------------------------------------------------- mouse handling

    private void handlePress(Point point)
    {
        requestFocusInWindow();
        //LOG.debug("mousePressed at %s", point);

        double[] geometry = geometry();
        double x = (point.x - geometry[1]) / geometry[0];
        double y = (point.y - geometry[2]) / geometry[0];

        if (screenContains(x, y))
        {
            screenDown = true;
            pressPoint = point;
            repaint();
            return;
        }

        double dx = x - WHEEL_CX;
        double dy = y - WHEEL_CY;
        double distance = Math.hypot(dx, dy);

        if (distance <= WHEEL_INNER)
        {
            centerDown = true;
            pressedZone = WheelZone.CENTER;
        }
        else if (distance <= WHEEL_RADIUS)
        {
            wheelDown = true;
            rotated = false;
            lastAngle = Math.atan2(dy, dx);
            rotationAccumulator = 0;
            pressedZone = zoneAt(lastAngle);
        }

        repaint();
    }

    public void repaintScreen()
    {
        double[] geo = geometry();
        int x = (int) Math.floor(geo[1] + SCREEN_X * geo[0]) - 2;
        int y = (int) Math.floor(geo[2] + SCREEN_Y * geo[0]) - 2;
        int w = (int) Math.ceil(SCREEN_WIDTH * geo[0]) + 4;
        int h = (int) Math.ceil(SCREEN_HEIGHT * geo[0]) + 4;
        repaint(x, y, w, h);
    }

    private void handleDrag(Point point)
    {
        if (screenDown)
        {
            if (pressPoint != null && pressPoint.distance(point) > 5) screenDown = false;
            return;
        }

        if (!wheelDown) return;

        double[] geometry = geometry();
        double x = (point.x - geometry[1]) / geometry[0];
        double y = (point.y - geometry[2]) / geometry[0];

        double dx = x - WHEEL_CX;
        double dy = y - WHEEL_CY;
        if (Math.hypot(dx, dy) > WHEEL_RADIUS + 30) return;

        double angle = Math.atan2(dy, dx);
        double delta = angle - lastAngle;

        while (delta > Math.PI) delta -= Math.PI * 2;
        while (delta < -Math.PI) delta += Math.PI * 2;

        lastAngle = angle;
        rotationAccumulator += delta;

        if (Math.abs(delta) > 0.002) rotated = true;
        pressedZone = null;

        while (rotationAccumulator >= DRAG_STEP)
        {
            rotationAccumulator -= DRAG_STEP;
            app.scroll(1);
        }

        while (rotationAccumulator <= -DRAG_STEP)
        {
            rotationAccumulator += DRAG_STEP;
            app.scroll(-1);
        }

        repaint();
    }

    private void handleRelease(Point point)
    {
        LOG.debug("mouseReleased at %s (screenDown=%s centerDown=%s wheelDown=%s rotated=%s pressedZone=%s)",
                point, screenDown, centerDown, wheelDown, rotated, pressedZone);
        if (screenDown)
        {
            screenDown = false;
            handleScreenClick(point);
        }
        else if (centerDown)
        {
            app.wheelButton(WheelZone.CENTER);
        }
        else if (wheelDown && !rotated && pressedZone != null)
        {
            app.wheelButton(pressedZone);
        }

        wheelDown = false;
        centerDown = false;
        pressedZone = null;
        pressPoint = null;
        repaint();
    }

    private void handleScreenClick(Point point)
    {
        double[] geometry = geometry();
        double localX = (point.x - geometry[1]) / geometry[0];
        double localY = (point.y - geometry[2]) / geometry[0];

        if (!screenContains(localX, localY)) return;

        int x = (int) Math.floor(localX - SCREEN_X);
        int y = (int) Math.floor(localY - SCREEN_Y);

        if (app.isListScreen() && y >= IPodTheme.LIST_TOP)
        {
            int offset = app.listOffset(IPodTheme.VISIBLE_ROWS);
            int row = offset + (y - IPodTheme.LIST_TOP) / IPodTheme.ROW_HEIGHT;
            if (row == app.selectedIndex()) app.activateRow(row);
            else app.selectRow(row);
            return;
        }

        if (app.screen() == IPodFrame.Screen.PHOTOS)
        {
            int index = photoCellAt(x, y);
            if (index >= 0 && index < app.photoLibrary().size())
            {
                if (index == app.photoIndex()) app.activate();
                else app.selectPhoto(index);
            }
            return;
        }

        switch (app.screen())
        {
            case PHOTO_VIEW, NOW_PLAYING, SYNC, VIDEO_DETAIL -> app.activate();
            default -> {}
        }
    }

    private int photoCellAt(int x, int y)
    {
        int gridX = x - IPodTheme.PHOTO_GRID_LEFT;
        int gridY = y - IPodTheme.PHOTO_GRID_TOP;
        if (gridX < 0 || gridY < 0) return -1;

        int stepX = IPodTheme.PHOTO_CELL_WIDTH + IPodTheme.PHOTO_GAP;
        int stepY = IPodTheme.PHOTO_CELL_HEIGHT + IPodTheme.PHOTO_GAP;

        int column = gridX / stepX;
        int row = gridY / stepY;
        if (column < 0 || column >= IPodTheme.PHOTO_COLS) return -1;
        if (row < 0 || row >= IPodTheme.PHOTO_ROWS) return -1;

        if (gridX % stepX >= IPodTheme.PHOTO_CELL_WIDTH) return -1;
        if (gridY % stepY >= IPodTheme.PHOTO_CELL_HEIGHT) return -1;

        int page = app.photoIndex() / IPodTheme.PHOTO_PAGE_SIZE;
        return page * IPodTheme.PHOTO_PAGE_SIZE + row * IPodTheme.PHOTO_COLS + column;
    }

    private static boolean screenContains(double x, double y)
    {
        return x >= SCREEN_X && x <= SCREEN_X + SCREEN_WIDTH
                && y >= SCREEN_Y && y <= SCREEN_Y + SCREEN_HEIGHT;
    }

    private static WheelZone zoneAt(double angle)
    {
        double degrees = Math.toDegrees(angle);
        if (degrees < 0) degrees += 360;

        if (degrees >= 45 && degrees < 135) return WheelZone.PLAY;
        if (degrees >= 135 && degrees < 225) return WheelZone.PREV;
        if (degrees >= 225 && degrees < 315) return WheelZone.MENU;
        return WheelZone.NEXT;
    }

    private double[] geometry()
    {
        double padding = 18;
        double scale = Math.min(
                (getWidth() - padding * 2) / BODY_WIDTH,
                (getHeight() - padding * 2) / BODY_HEIGHT);
        if (!Double.isFinite(scale) || scale <= 0) scale = 1;

        double x = (getWidth() - BODY_WIDTH * scale) / 2.0;
        double y = (getHeight() - BODY_HEIGHT * scale) / 2.0;
        return new double[]{scale, x, y};
    }
}
