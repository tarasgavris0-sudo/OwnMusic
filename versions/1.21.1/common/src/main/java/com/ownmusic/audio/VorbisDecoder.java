package com.ownmusic.audio;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.client.sounds.JOrbisAudioStream;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.io.InputStream;

/** OGG Vorbis decoder built on the JOrbis stream that Minecraft itself ships. */
public final class VorbisDecoder implements AudioDecoder {
    private static final int CHUNK_FLOATS = 65536;

    private final JOrbisAudioStream stream;
    private final int channels;
    private final int sampleRate;
    private final float[] pending = new float[CHUNK_FLOATS];
    private int pendingPos;
    private int pendingLen;
    private boolean finished;

    public VorbisDecoder(InputStream input) throws IOException {
        this.stream = new JOrbisAudioStream(input);
        AudioFormat format = stream.getFormat();
        this.channels = format.getChannels();
        this.sampleRate = (int) format.getSampleRate();
    }

    @Override
    public int channels() {
        return channels;
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public int read(short[] out, int offset, int length) throws IOException {
        int written = 0;
        while (written < length) {
            while (pendingPos < pendingLen && written < length) {
                out[offset + written++] = toShort(pending[pendingPos++]);
            }
            if (written >= length || finished) break;

            int[] count = {0};
            FloatConsumer consumer = value -> {
                if (count[0] < pending.length) pending[count[0]++] = value;
            };
            boolean more = stream.readChunk(consumer);
            pendingPos = 0;
            pendingLen = count[0];
            if (pendingLen == 0 && !more) {
                finished = true;
                break;
            }
        }
        return written == 0 ? -1 : written;
    }

    private static short toShort(float value) {
        int scaled = Math.round(value * 32767.0f);
        if (scaled > Short.MAX_VALUE) return Short.MAX_VALUE;
        if (scaled < Short.MIN_VALUE) return Short.MIN_VALUE;
        return (short) scaled;
    }

    @Override
    public void close() {
        try {
            stream.close();
        } catch (IOException ignored) {
        }
    }
}
