package com.ownmusic;

import com.ownmusic.audio.MusicPlayer;
import com.ownmusic.config.OwnMusicConfig;
import com.ownmusic.music.MusicContext;
import com.ownmusic.music.MusicLibrary;
import com.ownmusic.music.Selection;
import com.ownmusic.music.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.nio.file.Path;
import java.util.List;

/** Client-side coordinator: config, folder scanning, scheduling and playback. */
public final class OwnMusicClient {
    private static final RandomSource RANDOM = RandomSource.create();

    private static boolean initialized;
    private static OwnMusicConfig config;
    private static MusicLibrary library;
    private static MusicPlayer player;

    private static String currentKey;
    private static Track lastTrack;
    private static long nextTrackAt;
    private static long lastRescan;
    private static long lastErrorLog;

    private OwnMusicClient() {
    }

    public static void tick() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return;
            if (!initialized && !init(mc)) return;
            if (!config.enabled) {
                if (player.isActive()) player.stop();
                return;
            }

            long now = System.currentTimeMillis();
            int interval = Math.max(1, config.rescanSeconds) * 1000;
            if (now - lastRescan >= interval) {
                library.scan();
                lastRescan = now;
            }

            Selection selection = library.select(context(mc));
            float volume = musicVolume(mc);

            if (!audioReady()) {
                nextTrackAt = Math.max(nextTrackAt, now + 2000L);
                return;
            }

            if (!selection.key().equals(currentKey)) {
                currentKey = selection.key();
                playNext(selection, volume, now);
            }

            boolean finished = player.tick(volume);
            if (finished) nextTrackAt = now + Math.max(0L, (long) (config.gapSeconds * 1000L));

            if (!player.isActive() && now >= nextTrackAt) {
                playNext(selection, volume, now);
            }
        } catch (Throwable t) {
            long now = System.currentTimeMillis();
            if (now - lastErrorLog > 60_000L) {
                Constants.LOG.error("OwnMusic tick failed", t);
                lastErrorLog = now;
            }
        }
    }

    private static boolean init(Minecraft mc) {
        try {
            Path dir = mc.gameDirectory.toPath().resolve("config").resolve(Constants.MOD_ID);
            config = OwnMusicConfig.load(dir.resolve("config.json"));
            library = new MusicLibrary(dir.resolve("music"));
            library.scan();
            player = new MusicPlayer();
            lastRescan = System.currentTimeMillis();
            initialized = true;
            Constants.LOG.info("OwnMusic ready. Put your music in {}", library.root());
            return true;
        } catch (Throwable t) {
            Constants.LOG.error("OwnMusic could not start: {}", t.toString());
            return false;
        }
    }

    private static void playNext(Selection selection, float volume, long now) {
        List<Track> tracks = selection.tracks();
        if (tracks.isEmpty()) {
            nextTrackAt = now + 1000L;
            return;
        }

        Track chosen;
        if (config.shuffle && tracks.size() > 1) {
            chosen = tracks.get(RANDOM.nextInt(tracks.size()));
            for (int attempt = 0; attempt < 8 && sameTrack(chosen, lastTrack); attempt++) {
                chosen = tracks.get(RANDOM.nextInt(tracks.size()));
            }
        } else {
            int index = 0;
            for (int i = 0; i < tracks.size(); i++) {
                if (sameTrack(tracks.get(i), lastTrack)) {
                    index = (i + 1) % tracks.size();
                    break;
                }
            }
            chosen = tracks.get(index);
        }

        lastTrack = chosen;
        if (!player.play(chosen, volume, config.fadeSeconds)) {
            nextTrackAt = now + 1000L;
        }
    }

    private static boolean sameTrack(Track a, Track b) {
        return a != null && b != null && a.path().equals(b.path());
    }

    private static MusicContext context(Minecraft mc) {
        if (mc.level == null) return MusicContext.menu();
        String dimension = mc.level.dimension().location().getPath();
        String biome = null;
        if (mc.player != null) {
            biome = mc.level.getBiome(mc.player.blockPosition())
                    .unwrapKey()
                    .map(key -> key.location().toString())
                    .orElse(null);
        }
        return new MusicContext(dimension, biome);
    }

    private static boolean audioReady() {
        try {
            var soundManager = Minecraft.getInstance().getSoundManager();
            if (soundManager == null) return false;

            // Fabric runtime uses intermediary names, Forge/NeoForge use mapped names.
            String[] engineFields = {"soundEngine", "field_5590", "field_5552"};
            String[] loadedFields = {"loaded", "field_5563"};

            for (String engineFieldName : engineFields) {
                try {
                    var field = soundManager.getClass().getDeclaredField(engineFieldName);
                    field.setAccessible(true);
                    Object engine = field.get(soundManager);
                    if (engine == null) continue;
                    for (String loadedFieldName : loadedFields) {
                        try {
                            var loadedField = engine.getClass().getDeclaredField(loadedFieldName);
                            loadedField.setAccessible(true);
                            return loadedField.getBoolean(engine);
                        } catch (NoSuchFieldException ignored) {
                        }
                    }
                } catch (NoSuchFieldException ignored) {
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private static float musicVolume(Minecraft mc) {
        if (mc.options == null) return 1.0f;
        return mc.options.getSoundSourceVolume(SoundSource.MUSIC) * config.volumeMultiplier;
    }

    /** Called from the sound engine mixin to silence vanilla music. */
    public static boolean shouldCancelVanillaMusic(SoundInstance sound) {
        return config != null && config.enabled && config.replacesVanilla()
                && sound != null && sound.getSource() == SoundSource.MUSIC;
    }
}
