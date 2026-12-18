package com.ownmusic.audio;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

/** OGG Vorbis decoder built on JOrbis (which ships with Minecraft 1.12.2). */
public final class VorbisDecoder implements AudioDecoder {
    private final InputStream input;
    private final SyncState sync = new SyncState();
    private final StreamState stream = new StreamState();
    private final Page page = new Page();
    private final Packet packet = new Packet();
    private final Info info = new Info();
    private final Comment comment = new Comment();
    private final DspState dsp = new DspState();
    private final Block block = new Block(dsp);
    private final byte[] readBuf = new byte[8192];

    private final int channels;
    private final int sampleRate;
    private final float[][][] pcm = new float[1][][];
    private final int[] offsets = new int[2];

    private int pcmIndex;
    private int pcmCount;
    private boolean eos;

    public VorbisDecoder(InputStream in) throws IOException {
        this.input = new BufferedInputStream(in);
        sync.init();
        readHeaders();
        this.channels = info.channels;
        this.sampleRate = info.rate;
        dsp.synthesis_init(info);
        block.init(dsp);
    }

    private void readHeaders() throws IOException {
        int headers = 0;
        while (headers < 3) {
            int r = nextPage();
            if (r < 0) throw new IOException("Unexpected end of OGG headers");
            if (stream.pagein(page) < 0) throw new IOException("Error reading OGG page");
            while (headers < 3) {
                int p = stream.packetout(packet);
                if (p == 0) break;
                if (p < 0) throw new IOException("Corrupt OGG header packet");
                if (info.synthesis_headerin(comment, packet) < 0) {
                    throw new IOException("Not a Vorbis stream");
                }
                headers++;
            }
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
            if (pcmIndex >= pcmCount) {
                if (!decodeNext()) break;
            }
            while (pcmIndex < pcmCount && written + channels <= length) {
                for (int ch = 0; ch < channels; ch++) {
                    float v = pcm[0][ch][offsets[ch] + pcmIndex];
                    int s = (int) (v * 32767.0f);
                    if (s > 32767) s = 32767;
                    else if (s < -32768) s = -32768;
                    out[offset + written++] = (short) s;
                }
                pcmIndex++;
            }
        }
        return written == 0 ? -1 : written;
    }

    private boolean decodeNext() throws IOException {
        while (true) {
            int p = stream.packetout(packet);
            if (p == 0) {
                if (eos) return false;
                if (nextPage() < 0) return false;
                if (stream.pagein(page) < 0) continue;
                if (page.eos() != 0) eos = true;
                continue;
            }
            if (p < 0) continue; // corrupt packet, skip
            if (block.synthesis(packet) == 0) {
                dsp.synthesis_blockin(block);
            }
            int samples;
            while ((samples = dsp.synthesis_pcmout(pcm, offsets)) > 0) {
                pcmCount = samples;
                pcmIndex = 0;
                dsp.synthesis_read(samples);
                return true;
            }
        }
    }

    private int nextPage() throws IOException {
        while (true) {
            int r = sync.pageout(page);
            if (r == 1) return 1;
            if (r < 0) continue; // lost sync, keep going
            int index = sync.buffer(readBuf.length);
            int count = input.read(readBuf, 0, readBuf.length);
            if (count <= 0) return -1;
            System.arraycopy(readBuf, 0, sync.data, index, count);
            sync.wrote(count);
        }
    }

    @Override
    public void close() {
        try {
            stream.clear();
            block.clear();
            dsp.clear();
            info.clear();
            input.close();
        } catch (IOException ignored) {
        }
    }
}
