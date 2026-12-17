package com.ownmusic.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.ownmusic.Constants;
import com.ownmusic.debug.DebugLog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Settings for OwnMusic. The file is created automatically with these defaults,
 * so the mod works without any manual configuration.
 */
public final class OwnMusicConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Master switch. */
    public boolean enabled = true;
    /** "replace" stops vanilla music, "additive" lets it play alongside ours. */
    public String mode = "replace";
    /** Random track order. */
    public boolean shuffle = true;
    /** Extra multiplier applied on top of the in-game Music volume slider. */
    public float volumeMultiplier = 1.0f;
    /** How often the music folder is checked for new files, in seconds. */
    public int rescanSeconds = 5;
    /** Silence between tracks, in seconds. */
    public float gapSeconds = 1.0f;
    /** Short fade at track edges to avoid clicks, in seconds. */
    public float fadeSeconds = 0.1f;
    /**
     * Writes config/ownmusic/debug.log with everything the mod does: track scan,
     * playlist choice, OpenAL state, volume and errors. Turn on when something
     * does not work, then send that file. Off by default.
     */
    public boolean debug = false;

    public static OwnMusicConfig load(Path file) {
        OwnMusicConfig config = new OwnMusicConfig();
        boolean created = false;
        if (!Files.isRegularFile(file)) {
            created = true;
            config.save(file);
        } else {
            try {
                byte[] bytes = Files.readAllBytes(file);
                String json = new String(bytes, StandardCharsets.UTF_8);
                OwnMusicConfig parsed = GSON.fromJson(json, OwnMusicConfig.class);
                if (parsed != null) {
                    config.enabled = parsed.enabled;
                    config.mode = parsed.mode == null ? "replace" : parsed.mode;
                    config.shuffle = parsed.shuffle;
                    config.volumeMultiplier = parsed.volumeMultiplier;
                    config.rescanSeconds = parsed.rescanSeconds;
                    config.gapSeconds = parsed.gapSeconds;
                    config.fadeSeconds = parsed.fadeSeconds;
                    config.debug = parsed.debug;
                }
            } catch (Exception e) {
                Constants.LOG.warn("Could not read {}, using defaults: {}", file, e.getMessage());
                DebugLog.warn("could not read %s, using defaults: %s", file, e.toString());
            }
        }

        DebugLog.info("config file %s (%s)", file, created ? "created with defaults" : "loaded");
        DebugLog.info("config enabled=%s mode=%s shuffle=%s volumeMultiplier=%.2f "
                        + "rescanSeconds=%d gapSeconds=%.2f fadeSeconds=%.2f debug=%s",
                config.enabled, config.mode, config.shuffle, config.volumeMultiplier,
                config.rescanSeconds, config.gapSeconds, config.fadeSeconds, config.debug);
        return config;
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Constants.LOG.warn("Could not write {}: {}", file, e.getMessage());
        }
    }

    public boolean replacesVanilla() {
        return "replace".equalsIgnoreCase(mode);
    }
}
