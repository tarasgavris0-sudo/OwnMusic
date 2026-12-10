package com.ownmusic.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import javax.sound.sampled.spi.AudioFileReader;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Converts audio to 16-bit PCM through the Java sound API. Handles WAV
 * natively; FLAC and M4A/AAC are handled by bundled Java sound providers.
 */
public final class WavDecoder implements AudioDecoder {
    private static final int SCRATCH_BYTES = 16384;

    private final AudioInputStream pcm;
    private final byte[] scratch = new byte[SCRATCH_BYTES];
    private final int channels;
    private final int sampleRate;

    public WavDecoder(InputStream input) throws IOException, UnsupportedAudioFileException {
        this(input, "");
    }

    public WavDecoder(InputStream input, String extension) throws IOException, UnsupportedAudioFileException {
        BufferedInputStream buffered = new BufferedInputStream(input);
        AudioInputStream source = openSource(buffered, extension);
        AudioFormat sourceFormat = source.getFormat();
        AudioFormat target = new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                sourceFormat.getSampleRate(),
                16,
                sourceFormat.getChannels(),
                sourceFormat.getChannels() * 2,
                sourceFormat.getSampleRate(),
                false
        );
        // Avoid invoking format-conversion SPI (JFLAC/JAAD) when the stream is
        // already 16-bit PCM. Fabric's service loader can otherwise pick the
        // JAAD AAC reader for a plain RIFF/WAVE file and throw an NPE.
        this.pcm = sameFormat(sourceFormat, target) ? source : AudioSystem.getAudioInputStream(target, source);
        this.channels = target.getChannels();
        this.sampleRate = (int) target.getSampleRate();
    }

    private static boolean sameFormat(AudioFormat a, AudioFormat b) {
        return a.getEncoding().equals(b.getEncoding())
                && a.getSampleRate() == b.getSampleRate()
                && a.getSampleSizeInBits() == b.getSampleSizeInBits()
                && a.getChannels() == b.getChannels()
                && a.getFrameSize() == b.getFrameSize()
                && a.getFrameRate() == b.getFrameRate()
                && a.isBigEndian() == b.isBigEndian();
    }

    private static AudioInputStream openSource(BufferedInputStream buffered, String extension) throws IOException, UnsupportedAudioFileException {
        String ext = extension == null ? "" : extension.toLowerCase(java.util.Locale.ROOT);
        if (ext.isEmpty() || ext.equals("wav")) {
            buffered.mark(1_000_000);
            try {
                AudioInputStream wav = parseWav(buffered);
                if (wav != null) return wav;
            } catch (RuntimeException ignored) {
                // Fall through to the generic Java Sound path below.
            }
            buffered.reset();
        }
        try {
            buffered.mark(1_000_000);
            return AudioSystem.getAudioInputStream(buffered);
        } catch (UnsupportedAudioFileException e) {
            buffered.reset();
            AudioInputStream direct = tryDirect(buffered, extension);
            if (direct != null) return direct;
            throw e;
        }
    }

    /** Minimal RIFF/WAVE parser: bypasses audio SPI entirely for standard WAV files. */
    private static AudioInputStream parseWav(BufferedInputStream in) throws IOException {
        byte[] riff = new byte[12];
        if (readFully(in, riff) != 12 || !ascii(riff, 0, 4).equals("RIFF") || !ascii(riff, 8, 4).equals("WAVE")) {
            return null;
        }

        int format = -1;
        int channels = -1;
        int sampleRate = -1;
        int bits = -1;
        long dataSize = -1;
        long pos = 12;

        byte[] header = new byte[8];
        while (pos < 1_000_000L) {
            if (readFully(in, header) != 8) break;
            String id = ascii(header, 0, 4);
            long size = u32(header, 4);
            pos += 8;
            if (id.equals("fmt ")) {
                int len = (int) Math.min(size, 1024);
                byte[] fmt = new byte[len];
                if (readFully(in, fmt) != len) break;
                if (len >= 16) {
                    format = u16(fmt, 0);
                    channels = u16(fmt, 2);
                    sampleRate = (int) u32(fmt, 4);
                    bits = u16(fmt, 14);
                }
                pos += len;
                if ((len & 1) != 0) {
                    in.read();
                    pos++;
                }
                continue;
            }
            if (id.equals("data")) {
                dataSize = size;
                break;
            }
            long toSkip = size + (size & 1);
            long skipped = skipFully(in, toSkip);
            pos += skipped;
            if (skipped < toSkip) break;
        }

        if (format < 0 || channels < 0 || sampleRate < 0 || bits < 0 || dataSize < 0) {
            return null;
        }

        AudioFormat.Encoding encoding;
        if (format == 1) {
            encoding = bits == 8 ? AudioFormat.Encoding.PCM_UNSIGNED : AudioFormat.Encoding.PCM_SIGNED;
        } else if (format == 3) {
            encoding = AudioFormat.Encoding.PCM_FLOAT;
        } else {
            return null;
        }

        int frameSize = channels * ((bits + 7) / 8);
        if (frameSize <= 0) {
            return null;
        }
        AudioFormat audioFormat = new AudioFormat(encoding, sampleRate, bits, channels, frameSize, sampleRate, false);
        return new AudioInputStream(in, audioFormat, dataSize / frameSize);
    }

    private static int readFully(InputStream in, byte[] out) throws IOException {
        int total = 0;
        while (total < out.length) {
            int count = in.read(out, total, out.length - total);
            if (count < 0) break;
            total += count;
        }
        return total;
    }

    private static long skipFully(InputStream in, long count) throws IOException {
        long total = 0;
        byte[] scratch = new byte[8192];
        while (total < count) {
            int want = (int) Math.min(scratch.length, count - total);
            int got = in.read(scratch, 0, want);
            if (got < 0) break;
            total += got;
        }
        return total;
    }

    private static String ascii(byte[] data, int offset, int length) {
        return new String(data, offset, length, java.nio.charset.StandardCharsets.US_ASCII);
    }

    private static int u16(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static long u32(byte[] data, int offset) {
        return (data[offset] & 0xFFL)
                | ((data[offset + 1] & 0xFFL) << 8)
                | ((data[offset + 2] & 0xFFL) << 16)
                | ((data[offset + 3] & 0xFFL) << 24);
    }

    private static AudioInputStream tryDirect(InputStream input, String extension) {
        String ext = extension == null ? "" : extension.toLowerCase(java.util.Locale.ROOT);
        if (ext.equals("flac")) {
            AudioInputStream in = tryReader("org.jflac.sound.spi.FlacAudioFileReader", input);
            if (in != null) return in;
        }
        if (ext.equals("m4a") || ext.equals("aac")) {
            AudioInputStream in = tryReader("net.sourceforge.jaad.spi.javasound.AACAudioFileReader", input);
            if (in != null) return in;
        }
        return null;
    }

    private static AudioInputStream tryReader(String className, InputStream input) {
        try {
            Class<?> cls = Class.forName(className);
            AudioFileReader reader = (AudioFileReader) cls.getDeclaredConstructor().newInstance();
            return reader.getAudioInputStream(input);
        } catch (Throwable ignored) {
            return null;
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
            int want = Math.min(length - written, scratch.length / 2) * 2;
            int count = pcm.read(scratch, 0, want);
            if (count < 0) break;
            if (count == 0) continue;
            for (int i = 0; i + 1 < count; i += 2) {
                out[offset + written++] = (short) ((scratch[i] & 0xFF) | (scratch[i + 1] << 8));
            }
            if ((count & 1) != 0) break;
        }
        return written == 0 ? -1 : written;
    }

    @Override
    public void close() {
        try {
            pcm.close();
        } catch (IOException ignored) {
        }
    }
}
