package com.ownmusic.audio;

import com.mojang.blaze3d.audio.OggAudioStream;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** OGG Vorbis decoder built on the Ogg stream that Minecraft itself ships. */
public final class VorbisDecoder implements AudioDecoder {
    private final OggAudioStream stream;
    private final int channels;
    private final int sampleRate;
    private ByteBuffer pending;
    private boolean finished;

    public VorbisDecoder(InputStream input) throws IOException {
        this.stream = new OggAudioStream(input);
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
            if (pending == null || !pending.hasRemaining()) {
                if (finished) break;
                // OggAudioStream returns at least this many bytes unless the stream ended.
                pending = stream.read((length - written) * 2);
                if (pending == null || !pending.hasRemaining()) {
                    finished = true;
                    break;
                }
            }
            while (pending.hasRemaining() && written < length) {
                out[offset + written++] = pending.getShort();
            }
        }
        return written == 0 ? -1 : written;
    }

    @Override
    public void close() {
        try {
            stream.close();
        } catch (IOException ignored) {
        }
    }
}
