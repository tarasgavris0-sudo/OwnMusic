package com.ownmusic.debug;

import com.ownmusic.Constants;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Locale;

/**
 * Optional diagnostic log.
 *
 * <p>Disabled by default. When the config contains {@code "debug": true}, every
 * interesting step (folder scan, track choice, OpenAL state, volume, errors) is
 * appended to {@code config/ownmusic/debug.log}, so one game session can be
 * inspected afterwards without guessing.</p>
 *
 * <p>Lines produced before the config is loaded are buffered and flushed as
 * soon as {@link #configure(Path, boolean)} turns the log on.</p>
 */
public final class DebugLog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int EARLY_LIMIT = 200;

    private static final Deque<String> EARLY = new ArrayDeque<>();

    private static volatile boolean enabled;
    private static BufferedWriter out;
    private static boolean broken;

    private DebugLog() {
    }

    /** True when the debug log is active. Callers may skip expensive formatting. */
    public static boolean enabled() {
        return enabled;
    }

    /** Creates (or disables) the log file. A previous run is kept as debug.log.old. */
    public static synchronized void configure(Path path, boolean on) {
        close();
        enabled = on;
        if (!on) {
            EARLY.clear();
            return;
        }
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (Files.exists(path)) {
                Files.move(path, path.resolveSibling(path.getFileName() + ".old"),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            out = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            broken = false;
        } catch (IOException e) {
            enabled = false;
            out = null;
            Constants.LOG.warn("OwnMusic cannot create debug log {}: {}", path, e.toString());
            EARLY.clear();
            return;
        }

        write("===== " + Constants.MOD_NAME + " debug log =====");
        write("started   " + LocalDateTime.now().format(DATE));
        write("mod       " + modVersion());
        write("minecraft " + minecraftVersion());
        write("os        " + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " " + System.getProperty("os.arch"));
        write("java      " + System.getProperty("java.version") + " ("
                + System.getProperty("java.vendor") + ")");
        write("file      " + path);
        while (!EARLY.isEmpty()) {
            write(EARLY.poll());
        }
    }

    public static synchronized void close() {
        if (out != null) {
            try {
                out.flush();
                out.close();
            } catch (IOException ignored) {
                // nothing useful to do while shutting down
            }
            out = null;
        }
    }

    public static void info(String format, Object... args) {
        log("INFO", format, args, null);
    }

    public static void warn(String format, Object... args) {
        log("WARN", format, args, null);
    }

    public static void error(String format, Throwable error, Object... args) {
        log("ERROR", format, args, error);
    }

    private static synchronized void log(String level, String format, Object[] args, Throwable error) {
        if (!enabled) {
            return;
        }
        StringBuilder line = new StringBuilder(128);
        line.append('[').append(LocalTime.now().format(TIME)).append("] [")
                .append(Thread.currentThread().getName()).append("] [").append(level).append("] ")
                .append(render(format, args));
        if (error != null) {
            line.append(" :: ").append(error);
            StringWriter trace = new StringWriter();
            error.printStackTrace(new PrintWriter(trace));
            for (String part : trace.toString().split("\\R")) {
                if (part.trim().isEmpty()) {
                    continue;
                }
                line.append('\n').append("    ").append(part.trim());
            }
        }
        write(line.toString());
    }

    private static void write(String line) {
        if (!enabled) {
            if (EARLY.size() < EARLY_LIMIT) {
                EARLY.add(line);
            }
            return;
        }
        if (out == null || broken) {
            return;
        }
        try {
            out.write(line);
            out.write("\n");
            out.flush();
        } catch (IOException e) {
            broken = true;
            Constants.LOG.warn("OwnMusic debug log write failed: {}", e.toString());
        }
    }

    private static String render(String format, Object[] args) {
        if (format == null) {
            return "";
        }
        if (args == null || args.length == 0) {
            return format;
        }
        try {
            return String.format(Locale.ROOT, format, args);
        } catch (RuntimeException e) {
            return format + " " + Arrays.toString(args);
        }
    }

    private static String modVersion() {
        Package pkg = DebugLog.class.getPackage();
        String version = pkg == null ? null : pkg.getImplementationVersion();
        return version == null ? "unknown (no manifest version)" : version;
    }

    /** Reads the Minecraft version without binding to a specific mapping name. */
    private static String minecraftVersion() {
        try {
            Class<?> shared = Class.forName("net.minecraft.SharedConstants");
            Object current = shared.getMethod("getCurrentVersion").invoke(null);
            for (String method : new String[]{"getName", "name"}) {
                try {
                    Object value = current.getClass().getMethod(method).invoke(current);
                    if (value != null) {
                        return value.toString();
                    }
                } catch (NoSuchMethodException ignored) {
                    // try the next name
                }
            }
            return String.valueOf(current);
        } catch (Throwable t) {
            return "unknown (" + t.getClass().getSimpleName() + ")";
        }
    }
}
