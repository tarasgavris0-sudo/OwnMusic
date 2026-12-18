package com.ownmusic.music;

import java.util.List;

/** A playlist chosen for the current game context. */
public final class Selection {
    private final String key;
    private final List<Track> tracks;

    public Selection(String key, List<Track> tracks) {
        this.key = key;
        this.tracks = tracks;
    }

    public String key() {
        return key;
    }

    public List<Track> tracks() {
        return tracks;
    }

    public boolean isEmpty() {
        return tracks.isEmpty();
    }
}
