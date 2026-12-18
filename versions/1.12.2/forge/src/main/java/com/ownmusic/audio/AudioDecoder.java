package com.ownmusic.audio;

/** A decoder that turns an audio file into 16-bit PCM samples. */
public interface AudioDecoder extends AutoCloseable {
    int channels();

    int sampleRate();

    /**
     * Fills {@code out} with interleaved 16-bit samples.
     *
     * @return number of samples written, or -1 at end of file
     */
    int read(short[] out, int offset, int length) throws Exception;

    @Override
    void close();
}
