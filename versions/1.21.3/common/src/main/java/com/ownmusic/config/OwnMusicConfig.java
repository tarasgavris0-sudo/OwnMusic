package com.ownmusic.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.ownmusic.Constants;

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

    public static OwnMusicConfig load(Path file) {
        OwnMusicConfig config = new OwnMusicConfig();
        if (!Files.isRegularFile(file)) {
            config.save(file);
            return config;
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            OwnMusicConfig parsed = GSON.fromJson(json, OwnMusicConfig.class);
            if (parsed != null) {
                config.enabled = parsed.enabled;
                config.mode = parsed.mode == null ? "replace" : parsed.mode;
                config.shuffle = parsed.shuffle;
                config.volumeMultiplier = parsed.volumeMultiplier;
                config.rescanSeconds = parsed.rescanSeconds;
                config.gapSeconds = parsed.gapSeconds;
                config.fadeSeconds = parsed.fadeSeconds;
            }
        } catch (Exception e) {
            Constants.LOG.warn("Could not read {}, using defaults: {}", file, e.getMessage());
        }
        return config;
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Constants.LOG.warn("Could not write {}: {}", file, e.getMessage());
        }
    }

    public boolean replacesVanilla() {
        return "replace".equalsIgnoreCase(mode);
    }
}
