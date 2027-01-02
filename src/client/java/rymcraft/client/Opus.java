package rymcraft.client;

import io.github.jaredmdobson.concentus.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Opus 48 kHz mono: pełne pasmo głosu w tylu danych, ile wcześniej zajmowało 16 kHz. Pojedyncze ramki 20 ms na żywo, a całe nagranie jako zwykły plik .opus (Ogg). */
final class Opus {
    static final int RATE = 48000, FRAME = RATE / 50;
    private static final int SERIAL = 0x52594D;

    /** Koder jednego ciągłego strumienia. */
    static final class Enc {
        private final OpusEncoder e;
        private final byte[] buf = new byte[1275];
        /** O tyle próbek spóźnia się dźwięk po rozkodowaniu. */
        final int late;
        Enc(int bitrate) {
            try { e = new OpusEncoder(RATE, 1, OpusApplication.OPUS_APPLICATION_AUDIO); } catch (OpusException x) { throw new IllegalStateException(x); }
            e.setBitrate(bitrate);
            e.setUseVBR(true);
            e.setComplexity(6);
            late = e.getLookahead();
        }
        byte[] frame(float[] f, int from, float gain) {
            short[] s = new short[FRAME];
            for (int i = 0; i < FRAME && from + i < f.length; i++) s[i] = (short) (soft(f[from + i] * gain) * 32000);
            try { return Arrays.copyOf(buf, e.encode(s, 0, FRAME, buf, 0, buf.length)); } catch (OpusException x) { throw new IllegalStateException(x); }
        }
    }

    static final class Dec {
        private final OpusDecoder d;
        Dec() { try { d = new OpusDecoder(RATE, 1); } catch (OpusException x) { throw new IllegalStateException(x); } }
        float[] frame(byte[] b) {
            short[] s = new short[FRAME * 6];
            int n;
            try { n = d.decode(b, 0, b.length, s, 0, s.length, false); } catch (OpusException x) { return new float[FRAME]; } // zepsuta ramka to chwila ciszy
            float[] f = new float[n];
            for (int i = 0; i < n; i++) f[i] = s[i] / 32768f;
            return f;
        }
    }

    /** Miękki limiter: głośny mikrofon nie trzeszczy. */
    static float soft(float v) { float a = Math.abs(v); return a < 0.8f ? v : Math.signum(v) * (0.8f + 0.2f * (float) Math.tanh((a - 0.8f) * 5)); }

    // ---- całe nagranie jako plik Ogg ----

    static byte[] encode(float[] a, float gain) {
        Enc e = new Enc(128_000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN);
        head.put("OpusHead".getBytes()).put((byte) 1).put((byte) 1).putShort((short) e.late).putInt(RATE).putShort((short) 0).put((byte) 0);
        ByteBuffer tags = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        tags.put("OpusTags".getBytes()).putInt(8).put("rymcraft".getBytes()).putInt(0);
        page(out, List.of(head.array()), 2, 0, 0);
        page(out, List.of(tags.array()), 0, 0, 1);
        int frames = (a.length + e.late + FRAME - 1) / FRAME, no = 2, segments = 0;
        List<byte[]> l = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            byte[] b = e.frame(a, i * FRAME, gain);
            l.add(b);
            segments += b.length / 255 + 1;
            boolean last = i == frames - 1;
            if (!last && segments < 240) continue;
            page(out, l, last ? 4 : 0, last ? a.length + e.late : (i + 1L) * FRAME, no++);
            l.clear();
            segments = 0;
        }
        return out.toByteArray();
    }

    private static void page(ByteArrayOutputStream out, List<byte[]> packets, int flags, long granule, int no) {
        ByteArrayOutputStream lace = new ByteArrayOutputStream(), body = new ByteArrayOutputStream();
        for (byte[] p : packets) {
            for (int n = p.length; ; n -= 255) { lace.write(Math.min(n, 255)); if (n < 255) break; }
            body.writeBytes(p);
        }
        byte[] r = ByteBuffer.allocate(27 + lace.size() + body.size()).order(ByteOrder.LITTLE_ENDIAN).put("OggS".getBytes()).put((byte) 0).put((byte) flags).putLong(granule).putInt(SERIAL).putInt(no).putInt(0)
            .put((byte) lace.size()).put(lace.toByteArray()).put(body.toByteArray()).array();
        int crc = 0;
        for (byte b : r) { crc ^= b << 24; for (int k = 0; k < 8; k++) crc = crc << 1 ^ (crc < 0 ? 0x04C11DB7 : 0); }
        ByteBuffer.wrap(r).order(ByteOrder.LITTLE_ENDIAN).putInt(22, crc);
        out.writeBytes(r);
    }

    /** Nagranie z pliku .opus albo, gdy jest z wersji do 0.5.0, z surowego µ-law 16 kHz. Zawsze 48 kHz. */
    static float[] decode(byte[] d) {
        if (d.length < 27 || d[0] != 'O' || d[1] != 'g' || d[2] != 'g' || d[3] != 'S') return Resample.to(ulaw(d), 16000, RATE);
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        Dec dec = new Dec();
        float[] out = new float[RATE * 10];
        int at = 0, n = 0, skip = 0;
        long end = 0;
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        while (at + 27 <= d.length && b.getInt(at) == 0x5367674F) { // "OggS"
            end = b.getLong(at + 6);
            int segs = d[at + 26] & 255, p = at + 27 + segs;
            for (int i = 0; i < segs; i++) {
                int len = d[at + 27 + i] & 255;
                if (p + len > d.length) return new float[0];
                packet.write(d, p, len);
                p += len;
                if (len == 255) continue;
                byte[] k = packet.toByteArray();
                packet.reset();
                if (k.length >= 12 && new String(k, 0, 8).equals("OpusHead")) { skip = (k[10] & 255) | (k[11] & 255) << 8; continue; }
                if (k.length >= 8 && new String(k, 0, 8).equals("OpusTags")) continue;
                float[] f = dec.frame(k);
                if (n + f.length > out.length) out = Arrays.copyOf(out, out.length * 2);
                System.arraycopy(f, 0, out, n, f.length);
                n += f.length;
            }
            at = p;
        }
        n = (int) Math.min(n, end);
        return n <= skip ? new float[0] : Arrays.copyOfRange(out, skip, n);
    }

    private static float[] ulaw(byte[] b) {
        float[] r = new float[b.length];
        for (int i = 0; i < b.length; i++) {
            int u = ~b[i] & 255, t = ((u & 15) << 3) + 132 << (u >> 4 & 7);
            r[i] = ((u & 128) != 0 ? 132 - t : t - 132) / 32768f;
        }
        return r;
    }
}

/** Zmiana częstotliwości próbkowania. */
final class Resample {
    /** Całe nagranie naraz, filtrem sinc: bez metalicznych ech i bez ucinania góry. */
    static float[] to(float[] a, int from, int to) {
        if (from == to || a.length == 0) return a;
        int g = java.math.BigInteger.valueOf(from).gcd(java.math.BigInteger.valueOf(to)).intValue(), up = to / g, down = from / g;
        double cut = Math.min(1, to / (double) from) * 0.95;
        int half = (int) Math.ceil(20 / cut);
        float[][] k = new float[up][2 * half];
        for (int p = 0; p < up; p++) for (int j = 0; j < 2 * half; j++) {
            double x = j - half + 1 - p / (double) up, y = Math.PI * x * cut;
            k[p][j] = (float) (Math.abs(x) >= half ? 0 : cut * (Math.abs(y) < 1e-9 ? 1 : Math.sin(y) / y) * (0.5 + 0.5 * Math.cos(Math.PI * x / half)));
        }
        float[] r = new float[(int) ((long) a.length * up / down)];
        for (int i = 0; i < r.length; i++) {
            long at = (long) i * down;
            int c = (int) (at / up) - half + 1;
            float[] w = k[(int) (at % up)];
            float s = 0;
            for (int j = Math.max(0, -c), e = Math.min(w.length, a.length - c); j < e; j++) s += a[c + j] * w[j];
            r[i] = s;
        }
        return r;
    }

    /** Punkt między b i c na gładkiej krzywej przez cztery próbki, do dźwięku na żywo. */
    static float between(float a, float b, float c, float d, float t) {
        return b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
    }
}
