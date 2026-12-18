package com.ownmusic.audio;

import com.ownmusic.Constants;
import com.ownmusic.debug.DebugLog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.sound.sampled.spi.AudioFileReader;
import javax.sound.sampled.spi.FormatConversionProvider;

/** Opens a decoder for a file. Unsupported or broken files are reported and skipped. */
public final class Decoders {
    private static final Object SPI_LOCK = new Object();
    private static volatile boolean spiReady;

    private Decoders() {
    }

    public static AudioDecoder open(Path file) throws Exception {
        ensureSpi();
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        java.io.InputStream input = Files.newInputStream(file);
        try {
            if ("ogg".equals(extension) || "oga".equals(extension)) return new VorbisDecoder(input);
        if ("opus".equals(extension)) return new OggOpusDecoder(input);
        if ("wav".equals(extension) || "flac".equals(extension) || "m4a".equals(extension) || "aac".equals(extension)) return new WavDecoder(input, extension);
        if ("mp3".equals(extension)) return new Mp3Decoder(input);
        throw new IOException("Unsupported audio format: ." + extension);
        } catch (Exception e) {
            input.close();
            throw e;
        }
    }

    private static void ensureSpi() {
        if (spiReady) return;
        synchronized (SPI_LOCK) {
            if (spiReady) return;
            registerSpi(AudioFileReader.class, "org.jflac.sound.spi.FlacAudioFileReader");
            registerSpi(AudioFileReader.class, "net.sourceforge.jaad.spi.javasound.AACAudioFileReader");
            registerSpi(FormatConversionProvider.class, "org.jflac.sound.spi.FlacFormatConversionProvider");
            spiReady = true;
        }
    }

    private static void registerSpi(Class<?> service, String className) {
        try {
            Class<?> impl = Class.forName(className);
            Object provider = impl.getDeclaredConstructor().newInstance();
            Holder.PROVIDERS.add(provider);
            Constants.LOG.debug("OwnMusic loaded audio provider {}", className);
            DebugLog.info("audio provider loaded: %s", className);
        } catch (Throwable t) {
            Constants.LOG.warn("OwnMusic could not load audio provider {}: {}", className, t.toString());
            DebugLog.warn("audio provider %s unavailable: %s", className, t.toString());
        }
    }

    private static final class Holder {
        private static final java.util.List<Object> PROVIDERS = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    }

    public static void warn(Path file, Exception e) {
        Constants.LOG.warn("OwnMusic cannot play {}: {}", file.getFileName(), e.getMessage());
        DebugLog.error("cannot decode %s", e, file.getFileName());
    }
}
