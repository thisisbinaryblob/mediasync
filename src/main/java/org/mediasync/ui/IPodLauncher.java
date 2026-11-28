package org.mediasync.ui;

import org.mediasync.Main;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Entry point for the graphical interface. */
public final class IPodLauncher
{
    private static final org.mediasync.Log.Logger LOG = org.mediasync.Log.get("IPodLauncher");

    private IPodLauncher() {}

    public static void launch(Main.Options options)
    {
        org.mediasync.Log.installDefaultSinks();
        if (GraphicsEnvironment.isHeadless())
        {
            LOG.critical("Headless environment, cannot start GUI");
            System.err.println("The graphical interface needs a desktop environment. "
                    + "Use the command line options instead.");
            return;
        }

        LOG.info("Launching GUI");
        SwingUtilities.invokeLater(() -> {
            try
            {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                LOG.debug("Using system look and feel");
            }
            catch (Exception e) { LOG.warning("Could not set system look and feel; using default", e); }

            try
            {
                IPodFrame frame = new IPodFrame(options);
                frame.setIconImage(createIcon());
                frame.setVisible(true);
                frame.toFront();
                LOG.info("GUI frame shown");
            }
            catch (RuntimeException e)
            {
                LOG.fatal("Failed to create GUI frame", e);
                throw e;
            }
        });
    }

    public static void main(String[] args)
    {
        org.mediasync.Log.installDefaultSinks();
        Main.Options options = Main.Options.parse(args);
        if (options.help() || options.version() || options.about())
        {
            LOG.debug("Exiting after help/version/about flag");
            return;
        }
        launch(options);
    }

    private static BufferedImage createIcon()
    {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try
        {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0x2d5b9e));
            g.fillRoundRect(4, 4, 56, 56, 14, 14);
            g.setColor(Color.WHITE);
            g.fillPolygon(new int[]{25, 25, 44}, new int[]{18, 46, 32}, 3);
        }
        finally
        {
            g.dispose();
        }
        return image;
    }
}
