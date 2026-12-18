package com.ownmusic.audio;

import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusException;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/** Streaming Ogg Opus decoder: our Ogg page reader + Concentus for the codec. */
public final class OggOpusDecoder implements AudioDecoder {
    private static final int MAX_FRAME_SAMPLES = 5760; // 120 ms at 48 kHz

    private final InputStream input;
    private final OggPacketizer packets;
    private final OpusDecoder decoder;
    private final int channels;
    private final int sampleRate = 48000;
    private final short[] scratch = new short[MAX_FRAME_SAMPLES * 2];

    private short[] pending = new short[0];
    private int pendingPos;
    private int skipSamples;
    private boolean eof;

    public OggOpusDecoder(InputStream input) throws IOException {
        this.input = new BufferedInputStream(input);
        this.packets = new OggPacketizer(this.input);

        byte[] head = packets.next();
        if (head == null || head.length < 19 || !startsWith(head, "OpusHead")) {
            throw new IOException("Not an Ogg Opus file");
        }
        channels = head[9] & 0xFF;
        if (channels != 1 && channels != 2) {
            throw new IOException("Only mono/stereo Opus is supported");
        }
        skipSamples = u16(head, 10);
        packets.next(); // OpusTags, not needed for playback

        try {
            decoder = new OpusDecoder(sampleRate, channels);
        } catch (OpusException e) {
            throw new IOException("Cannot initialize Opus decoder", e);
        }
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
            while (pendingPos < pending.length && written < length) {
                if (skipSamples > 0) {
                    skipSamples--;
                    continue;
                }
                out[offset + written++] = pending[pendingPos++];
            }
            if (written >= length || eof) break;
            if (!loadNextPacket()) break;
        }
        return written == 0 ? -1 : written;
    }

    private boolean loadNextPacket() throws IOException {
        byte[] packet;
        while ((packet = packets.next()) != null) {
            if (packet.length == 0) continue;
            int samples;
            try {
                samples = decoder.decode(packet, 0, packet.length, scratch, 0, MAX_FRAME_SAMPLES, false);
            } catch (OpusException | IllegalArgumentException e) {
                continue; // skip a broken packet
            }
            if (samples <= 0) continue;
            pending = Arrays.copyOf(scratch, samples * channels);
            pendingPos = 0;
            return true;
        }
        eof = true;
        return false;
    }

    @Override
    public void close() {
        try {
            input.close();
        } catch (IOException ignored) {
        }
    }

    private static boolean startsWith(byte[] data, String text) {
        byte[] expected = text.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        if (data.length < expected.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (data[i] != expected[i]) return false;
        }
        return true;
    }

    private static int u16(byte[] data, int at) {
        return (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8);
    }

    /** Reassembles Ogg packets across page boundaries. */
    private static final class OggPacketizer {
        private final InputStream in;
        private final ByteArrayOutputStream current = new ByteArrayOutputStream();
        private final byte[] header = new byte[27];

        private OggPacketizer(InputStream in) {
            this.in = in;
        }

        byte[] next() throws IOException {
            while (true) {
                if (!readFully(header)) return current.size() > 0 ? finish() : null;
                if (header[0] != 'O' || header[1] != 'g' || header[2] != 'g' || header[3] != 'S') {
                    throw new IOException("Invalid Ogg page");
                }
                int segments = header[26] & 0xFF;
                byte[] table = new byte[segments];
                if (!readFully(table)) return null;
                int payloadLength = 0;
                for (byte value : table) payloadLength += value & 0xFF;
                byte[] payload = new byte[payloadLength];
                if (!readFully(payload)) return null;

                int pos = 0;
                for (byte value : table) {
                    int count = value & 0xFF;
                    current.write(payload, pos, count);
                    pos += count;
                    if (count < 255) return finish();
                }
            }
        }

        private byte[] finish() {
            byte[] packet = current.toByteArray();
            current.reset();
            return packet;
        }

        private boolean readFully(byte[] target) throws IOException {
            int pos = 0;
            while (pos < target.length) {
                int count = in.read(target, pos, target.length - pos);
                if (count < 0) return false;
                pos += count;
            }
            return true;
        }
    }
}
