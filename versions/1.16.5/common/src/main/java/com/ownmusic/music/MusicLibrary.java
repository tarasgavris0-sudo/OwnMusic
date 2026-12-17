package com.ownmusic.music;

import com.ownmusic.Constants;
import com.ownmusic.debug.DebugLog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Watches the music folder and groups files into playlists by their folder name.
 * No JSON or manual registration is needed: dropping a file in is enough.
 *
 * <pre>
 * ownmusic/
 *   menu/           main menu
 *   world/          overworld
 *   nether/         the nether
 *   end/            the end
 *   biome/plains/   a specific biome (also biome/minecraft/plains/)
 *   song.ogg        fallback, plays everywhere
 * </pre>
 */
public final class MusicLibrary {
    private static final Set<String> SUPPORTED;
    static {
        Set<String> s = new LinkedHashSet<String>();
        for (String e : new String[]{"ogg", "oga", "opus", "wav", "mp3", "flac", "m4a", "aac"}) s.add(e);
        SUPPORTED = Collections.unmodifiableSet(s);
    }

    private final Path root;
    private final Map<Path, Stamp> stamps = new HashMap<>();

    private List<Track> menu = Collections.<Track>emptyList();
    private List<Track> overworld = Collections.<Track>emptyList();
    private List<Track> nether = Collections.<Track>emptyList();
    private List<Track> end = Collections.<Track>emptyList();
    private List<Track> global = Collections.<Track>emptyList();
    private Map<String, List<Track>> biomes = Collections.<String, List<Track>>emptyMap();
    private boolean firstScan = true;

    public MusicLibrary(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    /** Rescans the folder and reports whether the set of files actually changed. */
    public boolean scan() {
        boolean initial = firstScan;
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            Constants.LOG.warn("Cannot create music folder {}: {}", root, e.getMessage());
            DebugLog.warn("cannot create music folder %s: %s", root, e.toString());
            return false;
        }

        Map<Path, Stamp> current = new HashMap<>();
        Set<Track> found = new LinkedHashSet<>();
        try (Stream<Path> stream = Files.walk(root, 4)) {
            stream.filter(Files::isRegularFile).forEach(path -> {
                String ext = extension(path.getFileName().toString());
                if (!SUPPORTED.contains(ext)) {
                    Constants.LOG.warn("Skipping unsupported file {} (supported: ogg, oga, opus, wav, mp3, flac, m4a, aac)", path.getFileName());
                    DebugLog.warn("skipping unsupported file %s (supported: ogg, oga, opus, wav, mp3, flac, m4a, aac)",
                            path.getFileName());
                    return;
                }
                try {
                    long size = Files.size(path);
                    long modified = Files.getLastModifiedTime(path).toMillis();
                    current.put(path, new Stamp(size, modified));
                    Path relative = root.relativize(path);
                    String key = categorize(relative);
                    found.add(new Track(path, relative.toString().replace('\\', '/'), key, size, modified));
                } catch (IOException ignored) {
                    // A file that disappears while scanning is simply skipped.
                }
            });
        } catch (IOException e) {
            Constants.LOG.warn("Cannot scan {}: {}", root, e.getMessage());
            DebugLog.warn("cannot scan %s: %s", root, e.toString());
            return false;
        }

        firstScan = false;
        boolean changed = !current.equals(stamps);
        stamps.clear();
        stamps.putAll(current);
        if (!changed && !initial) {
            return false;
        }

        List<Track> newMenu = new ArrayList<>();
        List<Track> newOverworld = new ArrayList<>();
        List<Track> newNether = new ArrayList<>();
        List<Track> newEnd = new ArrayList<>();
        List<Track> newGlobal = new ArrayList<>();
        Map<String, List<Track>> newBiomes = new HashMap<>();

        for (Track track : found) {
            String key = track.key();
            if (key.equals(MusicContext.MENU)) newMenu.add(track);
            else if (key.equals(MusicContext.OVERWORLD)) newOverworld.add(track);
            else if (key.equals(MusicContext.NETHER)) newNether.add(track);
            else if (key.equals(MusicContext.END)) newEnd.add(track);
            else if (key.startsWith("biome:")) newBiomes.computeIfAbsent(key.substring(6), k -> new ArrayList<>()).add(track);
            else newGlobal.add(track);
        }

        menu = sort(newMenu);
        overworld = sort(newOverworld);
        nether = sort(newNether);
        end = sort(newEnd);
        global = sort(newGlobal);
        Map<String, List<Track>> sortedBiomes = new HashMap<>();
        newBiomes.forEach((k, v) -> sortedBiomes.put(k, sort(v)));
        biomes = sortedBiomes;

        Constants.LOG.info("OwnMusic found {} tracks (menu {}, world {}, nether {}, end {}, biome {}, shared {})",
                found.size(), menu.size(), overworld.size(), nether.size(), end.size(), biomes.size(), global.size());

        if (DebugLog.enabled()) {
            DebugLog.info("library scan: %s", root);
            for (Track track : found) {
                DebugLog.info("track %s | %.1f MB | playlist %s", track.id(), track.size() / 1048576.0, track.key());
            }
            if (found.isEmpty()) {
                DebugLog.warn("no supported audio files found, the mod will stay silent "
                        + "(supported: ogg, oga, opus, wav, mp3, flac, m4a, aac)");
            }
            DebugLog.info("library totals: %d tracks (menu %d, world %d, nether %d, end %d, biome %d, shared %d)",
                    found.size(), menu.size(), overworld.size(), nether.size(), end.size(), biomes.size(), global.size());
            if (!biomes.isEmpty()) {
                DebugLog.info("biome playlists: %s", biomes.keySet());
            }
        }
        return true;
    }

    public Selection select(MusicContext context) {
        List<Track> primary;
        String key;

        if (MusicContext.MENU.equals(context.dimension())) {
            primary = menu;
            key = MusicContext.MENU;
        } else {
            String dimension = context.dimension();
            if ("the_nether".equals(dimension)) {
                primary = nether;
                key = MusicContext.NETHER;
            } else if ("the_end".equals(dimension)) {
                primary = end;
                key = MusicContext.END;
            } else {
                primary = overworld;
                key = MusicContext.OVERWORLD;
            }

            if (context.biome() != null) {
                String biomeKey = normalizeBiome(context.biome());
                List<Track> biomeTracks = biomes.get(biomeKey);
                if (biomeTracks != null && !biomeTracks.isEmpty()) {
                    primary = biomeTracks;
                    key = "biome:" + biomeKey;
                }
            }
        }

        List<Track> tracks = new ArrayList<>(primary);
        tracks.addAll(global);
        return new Selection(key, tracks);
    }

    /** Number of tracks in a playlist key, used by the debug log. */
    public int sizeOf(String key) {
        if (key == null) return 0;
        if (MusicContext.MENU.equals(key)) return menu.size();
        if (MusicContext.OVERWORLD.equals(key)) return overworld.size();
        if (MusicContext.NETHER.equals(key)) return nether.size();
        if (MusicContext.END.equals(key)) return end.size();
        if (key.startsWith("biome:")) {
            List<Track> tracks = biomes.get(key.substring(6));
            return tracks == null ? 0 : tracks.size();
        }
        return global.size();
    }

    private static String categorize(Path relative) {
        String[] parts = relative.toString().replace('\\', '/').split("/");
        if (parts.length < 2) return "global";
        String folder = parts[0].toLowerCase(Locale.ROOT);
        if ("menu".equals(folder)) return MusicContext.MENU;
        if ("world".equals(folder) || "overworld".equals(folder)) return MusicContext.OVERWORLD;
        if ("nether".equals(folder)) return MusicContext.NETHER;
        if ("end".equals(folder)) return MusicContext.END;
        if ("biome".equals(folder)) return "biome:" + normalizeBiome(stripExtension(String.join("/", rest(parts))));
        return "global";
    }

    private static String[] rest(String[] parts) {
        String[] result = new String[parts.length - 1];
        System.arraycopy(parts, 1, result, 0, result.length);
        return result;
    }

    private static String stripExtension(String value) {
        int dot = value.lastIndexOf('.');
        return dot > 0 ? value.substring(0, dot) : value;
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String normalizeBiome(String value) {
        String normalized = value.toLowerCase(Locale.ROOT).replace(':', '/');
        return normalized.startsWith("minecraft/") ? normalized.substring("minecraft/".length()) : normalized;
    }

    private static List<Track> sort(List<Track> tracks) {
        tracks.sort((a, b) -> a.id().compareToIgnoreCase(b.id()));
        return Collections.unmodifiableList(tracks);
    }

    private static final class Stamp {
        final long size;
        final long modified;
        Stamp(long size, long modified) { this.size = size; this.modified = modified; }
        static Stamp of(Path path) {
            try {
                return new Stamp(Files.size(path), Files.getLastModifiedTime(path).toMillis());
            } catch (IOException e) {
                return new Stamp(-1, -1);
            }
        }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Stamp)) return false;
            Stamp other = (Stamp) o;
            return size == other.size && modified == other.modified;
        }
        @Override public int hashCode() { return java.util.Objects.hash(size, modified); }
    }
}
