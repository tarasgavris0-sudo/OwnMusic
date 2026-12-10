package com.ownmusic.audio;

import com.ownmusic.Constants;
import com.ownmusic.music.Track;
import org.lwjgl.openal.AL10;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Streams one track at a time through OpenAL. Decoding happens on a daemon
 * thread; every OpenAL call stays on the client thread where Minecraft's
 * audio context is current.
 */
public final class MusicPlayer {
    private static final int BUFFER_COUNT = 4;
    private static final float BUFFER_SECONDS = 0.5f;

    private final ExecutorService decoderThread = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ownmusic-decoder");
        thread.setDaemon(true);
        return thread;
    });

    private final ConcurrentLinkedQueue<short[]> decoded = new ConcurrentLinkedQueue<>();
    private final Deque<Integer> freeBuffers = new ArrayDeque<>();

    private AudioDecoder decoder;
    private Future<?> decodeTask;
    private Track track;
    private int source = -1;
    private int[] buffers;
    private int alFormat;
    private int sampleRate;
    private int bufferSamples;
    private volatile boolean active;
    private volatile boolean eof;
    private boolean started;
    private int fadeSamples;

    /** Starts a track. Returns false when the file cannot be decoded. */
    public boolean play(Track track, float gain, float fadeSeconds) {
        stop();
        this.track = track;
        try {
            decoder = Decoders.open(track.path());
        } catch (Exception e) {
            Decoders.warn(track.path(), e);
            return false;
        }

        int channels = decoder.channels();
        if (channels < 1 || channels > 2) {
            Constants.LOG.warn("OwnMusic only supports mono/stereo files, skipping {}", track.path().getFileName());
            closeDecoder();
            return false;
        }

        sampleRate = decoder.sampleRate();
        alFormat = channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
        bufferSamples = Math.max(1024, (int) (sampleRate * BUFFER_SECONDS)) * channels;
        fadeSamples = (int) (sampleRate * fadeSeconds) * channels;

        source = AL10.alGenSources();
        buffers = new int[BUFFER_COUNT];
        AL10.alGenBuffers(buffers);
        AL10.alSourcef(source, AL10.AL_GAIN, clamp(gain));
        AL10.alSourcef(source, AL10.AL_PITCH, 1.0f);
        AL10.alSourcef(source, AL10.AL_REFERENCE_DISTANCE, 0.0f);
        AL10.alSourcei(source, AL10.AL_LOOPING, AL10.AL_FALSE);
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        AL10.alSource3f(source, AL10.AL_POSITION, 0.0f, 0.0f, 0.0f);
        AL10.alSource3f(source, AL10.AL_VELOCITY, 0.0f, 0.0f, 0.0f);
        checkAl("setup");

        freeBuffers.clear();
        for (int buffer : buffers) freeBuffers.add(buffer);

        decoded.clear();
        eof = false;
        started = false;
        active = true;
        decodeTask = decoderThread.submit(this::decodeLoop);
        return true;
    }

    private void decodeLoop() {
        AudioDecoder current = decoder;
        short[] scratch = new short[bufferSamples];
        boolean first = true;
        try {
            while (!Thread.currentThread().isInterrupted() && active) {
                int count = current.read(scratch, 0, scratch.length);
                if (count < 0) break;
                if (count == 0) continue;
                short[] chunk = Arrays.copyOf(scratch, count);
                if (first && fadeSamples > 0) {
                    applyFadeIn(chunk);
                    first = false;
                }
                decoded.add(chunk);
                while (decoded.size() > BUFFER_COUNT + 2 && !Thread.currentThread().isInterrupted()) {
                    Thread.sleep(10);
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            Constants.LOG.warn("OwnMusic decoder error for {}: {}", track == null ? "?" : track.id(), e.getMessage());
        } finally {
            eof = true;
            current.close();
        }
    }

    /**
     * Advances playback.
     *
     * @return true when the track finished during this tick
     */
    public boolean tick(float gain) {
        if (!active || source < 0) return false;
        AL10.alSourcef(source, AL10.AL_GAIN, clamp(gain));

        if (!started) {
            fill();
            int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
            if (queued >= 2 || (eof && queued > 0)) {
                AL10.alSourcePlay(source);
                started = true;
            }
            return false;
        }

        int processed = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
        while (processed-- > 0) {
            int[] unqueued = new int[1];
            AL10.alSourceUnqueueBuffers(source, unqueued);
            freeBuffers.add(unqueued[0]);
        }
        fill();

        int state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
        if (state != AL10.AL_PLAYING && AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) > 0) {
            AL10.alSourcePlay(source);
        }

        if (eof && decoded.isEmpty() && AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) == 0) {
            cleanup();
            active = false;
            return true;
        }
        return false;
    }

    private void fill() {
        while (!freeBuffers.isEmpty()) {
            short[] chunk = decoded.poll();
            if (chunk == null) break;
            int buffer = freeBuffers.poll();
            var data = java.nio.ByteBuffer.allocateDirect(chunk.length * 2)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (short sample : chunk) data.putShort(sample);
            data.flip();
            AL10.alBufferData(buffer, alFormat, data, sampleRate);
            AL10.alSourceQueueBuffers(source, new int[]{buffer});
        }
    }

    private void applyFadeIn(short[] chunk) {
        int count = Math.min(fadeSamples, chunk.length);
        for (int i = 0; i < count; i++) {
            chunk[i] = (short) Math.round(chunk[i] * ((i + 1.0f) / count));
        }
    }

    public boolean isActive() {
        return active;
    }

    public Track currentTrack() {
        return track;
    }

    public void stop() {
        active = false;
        if (decodeTask != null) {
            decodeTask.cancel(true);
            decodeTask = null;
        }
        decoded.clear();
        closeDecoder();
        cleanup();
        track = null;
    }

    private void closeDecoder() {
        AudioDecoder current = decoder;
        decoder = null;
        if (current != null) current.close();
    }

    private void cleanup() {
        if (source >= 0) {
            AL10.alSourceStop(source);
            AL10.alSourcei(source, AL10.AL_BUFFER, 0);
            if (buffers != null) AL10.alDeleteBuffers(buffers);
            AL10.alDeleteSources(new int[]{source});
        }
        source = -1;
        buffers = null;
        freeBuffers.clear();
        started = false;
    }

    private static float clamp(float value) {
        return Math.max(0.0f, Math.min(2.0f, value));
    }

    private static void checkAl(String where) {
        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR) {
            Constants.LOG.warn("OwnMusic OpenAL error during {}: {}", where, error);
        }
    }
}
