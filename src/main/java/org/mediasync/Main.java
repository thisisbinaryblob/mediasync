package org.mediasync;

import org.mediasync.Adb;
import org.mediasync.Runner;
import org.mediasync.Log;

import java.io.File;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.nio.file.Path;
import org.mediasync.engine.*;
import java.util.Optional;

public class Main
{
    public static final String VERSION = "v0.2.1";

    public record Options(
            String serial,
            String remoteRoot,
            Optional<Path> customLocation,
            boolean noRecursive,
            boolean verbose,
            boolean deleteAfterSync,
            int ttlDays,
            boolean adbTcpEnabled,
            String adbTcpHost,
            int adbTcpPort,
            boolean version,
            boolean about,
            boolean help,
            boolean gui
    )
    {
        public static Options parse(String[] argus)
        {
            String serial = "";
            String remoteRoot = "/sdcard/DCIM";
            Path customLocation = null;
            boolean noRecursive = false;
            boolean verbose = false;
            int ttlDays = 7;
            boolean deleteAfterSync = false;
            boolean version = false;
            boolean about = false;
            boolean help = false;
            boolean gui = false;
            boolean adbEnableTcp = false;
            String adbTcpHost = "";
            int adbTcpPort = 5555;

            for (int i = 0; i < argus.length; i++)
            {
                switch (argus[i])
                {
                    case "-s", "--serial" -> {
                        if (i + 1 < argus.length) serial = argus[++i];
                    }
                    case "-rR", "--remoteRoot" -> {
                        if (i + 1 < argus.length) remoteRoot = argus[++i];
                    }
                    case "--customLocation", "-cL" -> {
                        if (i + 1 < argus.length) customLocation = Path.of(argus[++i]);
                    }
                    case "--ttlDays", "-t" -> {
                        if (i + 1 < argus.length)
                        {
                            String raw = argus[++i];
                            try { ttlDays = Integer.parseInt(raw); }
                            catch (NumberFormatException e)
                            {
                                Log.get("Main.Options").warning("Bad ttl value '%s', resetting to default %d", raw, 7);
                                System.err.println("Bad ttl! Reseting to default...");
                                ttlDays = 7;
                            }
                        }
                    }

                    case "-Th", "--tcpHost" -> {
                        if (i + 1 < argus.length) adbTcpHost = argus[++i];
                    }

                    case "-Tp", "--tcpPort" -> {
                        if (i + 1 < argus.length)
                        {
                            String raw = argus[++i];
                            try { adbTcpPort = Integer.parseInt(raw); }
                            catch (NumberFormatException e)
                            {
                                Log.get("Main.Options").warning("Bad tcpPort value '%s', resetting to default %d", raw, 7);
                                System.err.println("Bad tcp port! Reseting to default...");
                                adbTcpPort = 555;
                            }
                        }
                    }
                    case "-R", "--noRecursive" -> noRecursive = true;
                    case "-V", "--verbose" -> verbose = true;
                    case "-g", "--gui" -> gui = true;
                    case "-T", "--tcp" -> adbEnableTcp = true;
                    case "-v", "--version" -> {
                        System.out.println("MediAsync " + VERSION);
                        version = true;
                    }
                    case "-h", "--help" -> {
                        printHelpMessage();
                        help = true;
                    }
                    case "-a", "--about" -> {
                        printAbout();
                        about = true;
                    }
                    case "-d", "--deleteAfterSync" ->  deleteAfterSync = true;
                    default -> {
                        Log.get("Main.Options").warning("Unknown argument '%s', printing help", argus[i]);
                        printHelpMessage();
                    }
                };
            }
            Log.get("Main.Options").debug("Parsed options: serial=%s remoteRoot=%s customLocation=%s noRecursive=%s verbose=%s deleteAfterSync=%s ttlDays=%d gui=%s",
                    serial, remoteRoot, customLocation, noRecursive, verbose, deleteAfterSync, ttlDays, gui);
            return new Options(serial, remoteRoot, Optional.ofNullable(customLocation), noRecursive, verbose, deleteAfterSync, ttlDays, adbEnableTcp, adbTcpHost, adbTcpPort, version, about, help, gui);
        }

        private static void printHelpMessage()
        {
            //Log.get("Main.Options").debug("Printing help message");
            System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
            System.out.println("\nMediAsync help");
            System.out.println("\t--serial/-s\t\t|Specify a serial that program will be forced to use.");
            System.out.println("\t--remoteRoot/-rR\t|Specify a custom remote root where program will be scanning for media.");
            System.out.println("\t--customLocation/-cL\t|Specify a custom local root where program will be locate the media.");
            System.out.println("\t--noRecursive/-R\t|Say the program to scan your phone only in one parent folder.");
            System.out.println("\t--verbose/-V\t\t|Say the program to print out the debug logs.");
            System.out.println("\t--ttlDays/-t\t\t|Specify the ttl in days which on end will be clearing the cache directory.");
            System.out.println("\t--tcp/-T\t\t|Allow using an TCP connection to sync files.");
            System.out.println("\t--tcpHost/-Th\t\t|Specify TCP connection host.");
            System.out.println("\t--tcpPort/-Tp\t\t|Specify TCP connection port.");
            System.out.println("\t--deleteAfterSync/-d\t|Delete after sync.");
            System.out.println("\t--gui/-g\t\t|Open the iPod-style graphical interface.");
            System.out.println("\t--version/-v\t\t|Show version.");
            System.out.println("\t--help/-h\t\t|Show this message.");
            System.out.println("\t--about/-a\t\t|Show message about mediasync.");
            return;
        }

        private static void printAbout()
        {
            //Log.get("Main.Options").debug("Printing about message");
            System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
            System.out.println("© 2026 MediAsync. The MediAsync Program");
            System.out.println("MediAsync is licensed under GNU GPL v3.");
            System.out.println("Using adb which is licensed under Apache 2.0 as external program, using Adwaita Icon Theme which is license under CC-BY-SA 3.0.");
            try
            {
                String pathStr = Main.class.getProtectionDomain()
                        .getCodeSource()
                        .getLocation()
                        .toURI()
                        .getPath();
                File jarFile = new File(pathStr);
                File jarDir = jarFile.getParentFile();

                System.out.println("Located at: " + jarDir.getAbsolutePath());
            } catch (URISyntaxException e) {
                Log.get("Main.Options").warning("Could not determine own location", e);
                System.out.println("An cause with getting your location: Traceback: " + e.getCause());
            }
            Finder f = new Finder();
            System.out.println("Adb located at: " + f.findAdb().orElse("idk dude"));
            return;
        }
    }

    public static void main(String[] args)
    {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        Log.installDefaultSinks();
        Log.Logger log = Log.get("Main");
        log.info("MediAsync %s starting", VERSION);

        Options opt = Options.parse(args);
        if (opt.version() || opt.about() || opt.help()) return;

        if (opt.gui())
        {
            log.info("Running GUI...");
            org.mediasync.ui.IPodLauncher.launch(opt);
            return;
        }

        var adbParser = new Adb();
        var runner = new Runner();
        var find = new Finder();
        log.debug("Collecting device info...");
        Adb.Device device = adbParser.collect();
        log.info("Device collected: %s", device);

        if (device.serial().isEmpty() || device.serial().contains("Optional") || device.storageTotal() <= 0)
        {
            log.error("No device connected, aborting (serial=%s storageTotal=%d)", device.serial(), device.storageTotal());
            System.err.println("\033[31mError\033[0m: No device connected, aborting");
            return;
        }
        try
        {
            var engine = new ANGin(runner, find, adbParser);

            log.info("Starting sync...");
            Sync.SyncResult sr = engine.run(opt);

            log.info("Sync finished: %s", sr.summary());
            System.out.println(sr.summary());

        } catch (IOException e) {
            log.error("Sync failed", e);
            log.critical("Sync failed: %s", e.getMessage());
            System.err.println("Sync failed: " + e.getMessage());
        } catch (RuntimeException e) {
            log.fatal("Sync crashed", e);
            throw e;
        }
        System.out.println("Device data struct: " + device.toString());
    }
}
