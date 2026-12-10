package com.ownmusic.audio;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.DecoderException;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Streaming MP3 decoder backed by JLayer. */
public final class Mp3Decoder implements AudioDecoder {
    private final Bitstream bitstream;
    private final Decoder decoder = new Decoder();
    private final int channels;
    private final int sampleRate;
    private short[] leftover;
    private int leftoverPos;

    public Mp3Decoder(InputStream input) throws IOException, BitstreamException, DecoderException {
        bitstream = new Bitstream(new BufferedInputStream(input));
        Header first = bitstream.readFrame();
        if (first == null) throw new IOException("Empty or invalid MP3 file");
        channels = first.mode() == Header.SINGLE_CHANNEL ? 1 : 2;
        sampleRate = first.frequency();
        decoder.decodeFrame(first, bitstream);
        bitstream.closeFrame();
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
    public int read(short[] out, int offset, int length) throws Exception {
        int written = 0;
        while (written < length) {
            if (leftover != null && leftoverPos < leftover.length) {
                int count = Math.min(leftover.length - leftoverPos, length - written);
                System.arraycopy(leftover, leftoverPos, out, offset + written, count);
                leftoverPos += count;
                written += count;
                continue;
            }
            Header header = bitstream.readFrame();
            if (header == null) break;
            try {
                SampleBuffer buffer = (SampleBuffer) decoder.decodeFrame(header, bitstream);
                short[] data = buffer.getBuffer();
                leftover = new short[buffer.getBufferLength()];
                System.arraycopy(data, 0, leftover, 0, leftover.length);
                leftoverPos = 0;
            } catch (Exception ignored) {
                // A corrupted frame is skipped instead of killing playback.
            } finally {
                bitstream.closeFrame();
            }
        }
        return written == 0 ? -1 : written;
    }

    @Override
    public void close() {
        try {
            bitstream.close();
        } catch (BitstreamException ignored) {
        }
    }
}
