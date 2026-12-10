package com.ownmusic.music;

/** Where the player currently is, used to pick a playlist. */
public final class MusicContext {
    public static final String MENU = "menu";
    public static final String OVERWORLD = "overworld";
    public static final String NETHER = "nether";
    public static final String END = "end";

    private final String dimension;
    private final String biome;

    public MusicContext(String dimension, String biome) {
        this.dimension = dimension;
        this.biome = biome;
    }

    public static MusicContext menu() {
        return new MusicContext(MENU, null);
    }

    public String dimension() {
        return dimension;
    }

    public String biome() {
        return biome;
    }
}
