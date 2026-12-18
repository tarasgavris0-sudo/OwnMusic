package com.ownmusic.audio;

import com.ownmusic.Constants;
import com.ownmusic.debug.DebugLog;
import com.ownmusic.music.Track;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCcontext;
import org.lwjgl.openal.ALCdevice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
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
 * audio context is current. This is the LWJGL2 (1.12.2) variant.
 */
public final class MusicPlayer {
    private static final int BUFFER_COUNT = 4;
    private static final float BUFFER_SECONDS = 0.5f;
    private static final long HEARTBEAT_MS = 30_000L;

    private final ExecutorService decoderThread = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread thread = new Thread(r, "ownmusic-decoder");
            thread.setDaemon(true);
            return thread;
        }
    });

    private final ConcurrentLinkedQueue<short[]> decoded = new ConcurrentLinkedQueue<short[]>();
    private final Deque<Integer> freeBuffers = new ArrayDeque<Integer>();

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

    private boolean deviceLogged;
    private long lastHeartbeat;
    private long startedAt;
    private long decodedBytes;
    private float lastGain = -1.0f;

    /** Starts a track. Returns false when the file cannot be decoded. */
    public boolean play(Track track, float gain, float fadeSeconds) {
        stop();
        this.track = track;
        logDevice();
        try {
            decoder = Decoders.open(track.path());
        } catch (Exception e) {
            Decoders.warn(track.path(), e);
            return false;
        }

        int channels = decoder.channels();
        if (channels < 1 || channels > 2) {
            Constants.LOG.warn("OwnMusic only supports mono/stereo files, skipping {}", track.path().getFileName());
            DebugLog.warn("skipping %s: %d channels (only mono/stereo supported)", track.id(), channels);
            closeDecoder();
            return false;
        }

        sampleRate = decoder.sampleRate();
        alFormat = channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
        bufferSamples = Math.max(1024, (int) (sampleRate * BUFFER_SECONDS)) * channels;
        fadeSamples = (int) (sampleRate * fadeSeconds) * channels;

        source = AL10.alGenSources();
        buffers = new int[BUFFER_COUNT];
        IntBuffer bufIds = directIntBuffer(BUFFER_COUNT);
        AL10.alGenBuffers(bufIds);
        bufIds.get(buffers);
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
        lastGain = gain;
        lastHeartbeat = System.currentTimeMillis();
        decodedBytes = 0L;
        decodeTask = decoderThread.submit(new Runnable() {
            @Override
            public void run() {
                decodeLoop();
            }
        });

        DebugLog.info("play %s | %.1f MB | %s, %d ch, %d Hz | decoder %s | gain %.3f, fade %.2fs",
                track.id(), track.size() / 1048576.0, channels == 1 ? "mono" : "stereo",
                channels, sampleRate, decoder.getClass().getSimpleName(), clamp(gain), fadeSeconds);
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
                decodedBytes += (long) chunk.length;
                while (decoded.size() > BUFFER_COUNT + 2 && !Thread.currentThread().isInterrupted()) {
                    Thread.sleep(10);
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            Constants.LOG.warn("OwnMusic decoder error for {}: {}", track == null ? "?" : track.id(), e.getMessage());
            DebugLog.error("decoder error for %s", e, track == null ? "?" : track.id());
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
        if (lastGain < 0.0f || Math.abs(gain - lastGain) > 0.02f) {
            lastGain = gain;
            DebugLog.info("gain changed to %.3f", clamp(gain));
        }
        AL10.alSourcef(source, AL10.AL_GAIN, clamp(gain));

        if (!started) {
            fill();
            int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
            if (queued >= 2 || (eof && queued > 0)) {
                AL10.alSourcePlay(source);
                started = true;
                startedAt = System.currentTimeMillis();
                lastHeartbeat = startedAt;
                DebugLog.info("source started: state=%s, queued=%d, gain=%.3f",
                        stateName(AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE)), queued, clamp(gain));
            }
            return false;
        }

        int processed = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
        while (processed-- > 0) {
            int unqueued = AL10.alSourceUnqueueBuffers(source);
            freeBuffers.add(unqueued);
        }
        fill();

        int state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
        if (state != AL10.AL_PLAYING && AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) > 0) {
            AL10.alSourcePlay(source);
            DebugLog.warn("source stalled (state=%s), restarted", stateName(state));
        }

        long now = System.currentTimeMillis();
        if (now - lastHeartbeat >= HEARTBEAT_MS) {
            lastHeartbeat = now;
            if (DebugLog.enabled()) {
                int offset = AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET);
                DebugLog.info("heartbeat %s | state=%s, pos=%.1fs, queued=%d, gain=%.3f%s",
                        track == null ? "?" : track.id(),
                        stateName(AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE)),
                        sampleRate <= 0 ? 0.0 : offset / (double) sampleRate,
                        AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED),
                        clamp(gain), eof ? ", source eof" : "");
            }
        }

        if (eof && decoded.isEmpty() && AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) == 0) {
            DebugLog.info("track finished: %s (played %.1fs, %.1f MB decoded)",
                    track == null ? "?" : track.id(),
                    (System.currentTimeMillis() - startedAt) / 1000.0, decodedBytes / 1048576.0);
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
            ByteBuffer data = ByteBuffer.allocateDirect(chunk.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (short sample : chunk) data.putShort(sample);
            data.flip();
            AL10.alBufferData(buffer, alFormat, data, sampleRate);
            AL10.alSourceQueueBuffers(source, buffer);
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
        if (active && track != null) {
            DebugLog.info("stop %s", track.id());
        }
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
            if (buffers != null) {
                IntBuffer b = directIntBuffer(buffers.length);
                b.put(buffers).flip();
                AL10.alDeleteBuffers(b);
            }
            AL10.alDeleteSources(source);
        }
        source = -1;
        buffers = null;
        freeBuffers.clear();
        started = false;
    }

    private void logDevice() {
        if (deviceLogged || !DebugLog.enabled()) {
            return;
        }
        deviceLogged = true;
        try {
            ALCcontext context = ALC10.alcGetCurrentContext();
            if (context == null) {
                DebugLog.warn("OpenAL: no current context");
                return;
            }
            ALCdevice device = ALC10.alcGetContextsDevice(context);
            String name = ALC10.alcGetString(device, ALC10.ALC_DEVICE_SPECIFIER);
            DebugLog.info("OpenAL output device: %s", name == null ? "unknown" : name);
        } catch (Throwable t) {
            DebugLog.info("OpenAL output device: unavailable (%s)", t.toString());
        }
    }

    private static IntBuffer directIntBuffer(int size) {
        return ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
    }

    private static String stateName(int state) {
        if (state == AL10.AL_INITIAL) return "INITIAL";
        if (state == AL10.AL_PLAYING) return "PLAYING";
        if (state == AL10.AL_PAUSED) return "PAUSED";
        if (state == AL10.AL_STOPPED) return "STOPPED";
        return "UNKNOWN(" + state + ")";
    }

    private static float clamp(float value) {
        return Math.max(0.0f, Math.min(2.0f, value));
    }

    private static void checkAl(String where) {
        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR) {
            Constants.LOG.warn("OwnMusic OpenAL error during {}: {}", where, error);
            DebugLog.warn("OpenAL error during %s: %s (%d)", where, alErrorName(error), error);
        }
    }

    private static String alErrorName(int error) {
        if (error == AL10.AL_NO_ERROR) return "AL_NO_ERROR";
        if (error == AL10.AL_INVALID_NAME) return "AL_INVALID_NAME";
        if (error == AL10.AL_INVALID_ENUM) return "AL_INVALID_ENUM";
        if (error == AL10.AL_INVALID_VALUE) return "AL_INVALID_VALUE";
        if (error == AL10.AL_INVALID_OPERATION) return "AL_INVALID_OPERATION";
        if (error == AL10.AL_OUT_OF_MEMORY) return "AL_OUT_OF_MEMORY";
        return "AL_ERROR_" + error;
    }
}
