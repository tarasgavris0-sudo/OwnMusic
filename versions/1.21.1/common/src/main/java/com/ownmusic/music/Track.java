package com.ownmusic.music;

import java.nio.file.Path;

/** One music file found in the configured folder. */
public final class Track {
    private final Path path;
    private final String id;
    private final String key;
    private final long size;
    private final long lastModified;

    public Track(Path path, String id, String key, long size, long lastModified) {
        this.path = path;
        this.id = id;
        this.key = key;
        this.size = size;
        this.lastModified = lastModified;
    }

    public Path path() {
        return path;
    }

    public String id() {
        return id;
    }

    /** Playlist key this track belongs to, for example "menu" or "biome:plains". */
    public String key() {
        return key;
    }

    public long size() {
        return size;
    }

    public long lastModified() {
        return lastModified;
    }

    @Override
    public String toString() {
        return id;
    }
}
