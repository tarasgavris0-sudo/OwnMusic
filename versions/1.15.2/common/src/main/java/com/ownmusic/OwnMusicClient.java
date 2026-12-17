package com.ownmusic;

import com.ownmusic.audio.MusicPlayer;
import com.ownmusic.config.OwnMusicConfig;
import com.ownmusic.debug.DebugLog;
import com.ownmusic.music.MusicContext;
import com.ownmusic.music.MusicLibrary;
import com.ownmusic.music.Selection;
import com.ownmusic.music.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import java.util.Random;

import java.nio.file.Path;
import java.util.List;

/** Client-side coordinator: config, folder scanning, scheduling and playback. */
public final class OwnMusicClient {
    private static final Random RANDOM = new Random();

    private static boolean initialized;
    private static OwnMusicConfig config;
    private static MusicLibrary library;
    private static MusicPlayer player;

    private static String currentKey;
    private static Track lastTrack;
    private static long nextTrackAt;
    private static long lastRescan;
    private static long lastErrorLog;

    private static String lastContextLabel;
    private static String lastEmptyKey;
    private static int lastVolumePercent = -1;
    private static boolean lastAudioReady = true;
    private static boolean disabledLogged;
    private static long lastVanillaLog;

    private OwnMusicClient() {
    }

    public static void tick() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return;
            if (!initialized && !init(mc)) return;
            if (!config.enabled) {
                if (!disabledLogged) {
                    disabledLogged = true;
                    DebugLog.info("ownmusic is disabled in the config, nothing will be played");
                }
                if (player.isActive()) player.stop();
                return;
            }

            long now = System.currentTimeMillis();
            int interval = Math.max(1, config.rescanSeconds) * 1000;
            if (now - lastRescan >= interval) {
                library.scan();
                lastRescan = now;
            }

            MusicContext context = context(mc);
            Selection selection = library.select(context);
            float volume = musicVolume(mc);

            String contextLabel = context.dimension() + (context.biome() == null ? "" : " / " + context.biome());
            if (!contextLabel.equals(lastContextLabel)) {
                lastContextLabel = contextLabel;
                DebugLog.info("context %s -> playlist \"%s\" (%d tracks, shared %d)",
                        contextLabel, selection.key(), library.sizeOf(selection.key()),
                        library.sizeOf(null));
            }

            int volumePercent = Math.round(volume * 100.0f);
            if (volumePercent != lastVolumePercent) {
                lastVolumePercent = volumePercent;
                DebugLog.info("volume: music slider %.2f x multiplier %.2f -> gain %.2f",
                        config.volumeMultiplier == 0.0f ? 0.0f : volume / config.volumeMultiplier,
                        config.volumeMultiplier, volume);
                if (volumePercent == 0) {
                    DebugLog.warn("music volume is 0, nothing can be heard until the slider is raised");
                }
            }

            boolean ready = audioReady();
            if (!ready && lastAudioReady) {
                DebugLog.warn("sound engine is not ready (still loading or reloading), waiting");
            } else if (ready && !lastAudioReady) {
                DebugLog.info("sound engine is ready");
            }
            lastAudioReady = ready;

            if (!ready) {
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
                DebugLog.error("tick failed", t);
                lastErrorLog = now;
            }
        }
    }

    private static boolean init(Minecraft mc) {
        try {
            Path dir = mc.gameDirectory.toPath().resolve("config").resolve(Constants.MOD_ID);
            config = OwnMusicConfig.load(dir.resolve("config.json"));
            DebugLog.configure(dir.resolve("debug.log"), config.debug);
            DebugLog.info("game directory %s", mc.gameDirectory.getAbsolutePath());
            DebugLog.info("platform %s (%s)",
                    com.ownmusic.platform.Services.PLATFORM.getPlatformName(),
                    com.ownmusic.platform.Services.PLATFORM.getEnvironmentName());
            library = new MusicLibrary(dir.resolve("music"));
            library.scan();
            player = new MusicPlayer();
            lastRescan = System.currentTimeMillis();
            initialized = true;
            Constants.LOG.info("OwnMusic ready. Put your music in {}", library.root());
            DebugLog.info("music folder %s", library.root());
            return true;
        } catch (Throwable t) {
            Constants.LOG.error("OwnMusic could not start: {}", t.toString());
            DebugLog.error("could not start", t);
            return false;
        }
    }

    private static void playNext(Selection selection, float volume, long now) {
        List<Track> tracks = selection.tracks();
        if (tracks.isEmpty()) {
            nextTrackAt = now + 1000L;
            if (!selection.key().equals(lastEmptyKey)) {
                lastEmptyKey = selection.key();
                DebugLog.info("playlist \"%s\" is empty and there are no shared tracks, waiting", selection.key());
            }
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

        if (DebugLog.enabled()) {
            DebugLog.info("pick \"%s\" from \"%s\" (%d candidates, shuffle=%s, previous=%s)",
                    chosen.id(), selection.key(), tracks.size(), config.shuffle,
                    lastTrack == null ? "-" : lastTrack.id());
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
        String dimension = "overworld";
        try {
            Object dim = mc.level.getDimension();
            dimension = String.valueOf(dim);
            if (dimension.toLowerCase().contains("nether")) dimension = "the_nether";
            else if (dimension.toLowerCase().contains("end")) dimension = "the_end";
            else if (dimension.toLowerCase().contains("overworld")) dimension = "overworld";
        } catch (Throwable ignored) {}
        String biome = null;
        try {
            if (mc.player != null) {
                net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(mc.player.getX(), mc.player.getY(), mc.player.getZ());
                net.minecraft.world.level.biome.Biome b = mc.level.getBiome(pos);
                biome = String.valueOf(net.minecraft.core.Registry.BIOME.getKey(b));
            }
        } catch (Throwable ignored) {}
        return new MusicContext(dimension, biome);
    }

    private static boolean audioReady() {
        try {
            net.minecraft.client.sounds.SoundManager soundManager = Minecraft.getInstance().getSoundManager();
            if (soundManager == null) return false;
            net.minecraft.client.sounds.SoundEngine engine = ((com.ownmusic.mixin.SoundManagerAccessor) soundManager).ownmusic$getSoundEngine();
            return engine != null && ((com.ownmusic.mixin.SoundEngineAccessor) engine).ownmusic$isLoaded();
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
        boolean cancel = config != null && config.enabled && config.replacesVanilla()
                && sound != null && sound.getSource() == SoundSource.MUSIC;
        if (cancel) {
            long now = System.currentTimeMillis();
            if (now - lastVanillaLog > 60_000L) {
                lastVanillaLog = now;
                DebugLog.info("vanilla music suppressed");
            }
        }
        return cancel;
    }
}
