package rymcraft.client;

import javax.sound.sampled.*;
import java.util.*;

/** Mikrofon i bit przez javax.sound (działa na Macu, Windowsie i Linuksie bez dodatkowych bibliotek). */
public final class Audio {
    public static final int RATE = 16000;
    /** Bieżący poziom mikrofonu 0..1 do paska na ekranie. */
    public static volatile float level;

    public static List<String> microphones() {
        List<String> r = new ArrayList<>();
        r.add("");
        for (Mixer.Info i : AudioSystem.getMixerInfo()) {
            try {
                for (Line.Info l : AudioSystem.getMixer(i).getTargetLineInfo())
                    if (TargetDataLine.class.isAssignableFrom(l.getLineClass())) { r.add(i.getName()); break; }
            } catch (Exception ignored) {}
        }
        return r;
    }

    private static TargetDataLine open(String mic) throws LineUnavailableException {
        Exception last = null;
        for (int rate : new int[]{16000, 48000, 44100}) for (int ch : new int[]{1, 2}) {
            AudioFormat f = new AudioFormat(rate, 16, ch, true, false);
            try {
                TargetDataLine l = null;
                for (Mixer.Info i : AudioSystem.getMixerInfo())
                    if (!mic.isEmpty() && i.getName().equals(mic)) l = AudioSystem.getTargetDataLine(f, i);
                if (l == null) l = AudioSystem.getTargetDataLine(f);
                l.open(f, rate * ch * 2 / 5);
                return l;
            } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) { last = e; }
        }
        LineUnavailableException e = new LineUnavailableException("Nie da się otworzyć mikrofonu: " + last);
        e.initCause(last);
        throw e;
    }

    /** Nagrywa przez podany czas. started jest wołane, gdy mikrofon już działa. */
    public static float[] record(String mic, double seconds, Runnable started) throws LineUnavailableException {
        String fake = System.getProperty("rymcraft.fakeMic"); // testy bez mikrofonu: WAV 16 kHz mono zamiast nagrania
        if (fake != null) return fakeRecord(fake, seconds, started);
        TargetDataLine l = open(mic);
        try {
            AudioFormat f = l.getFormat();
            int ch = f.getChannels(), rate = (int) f.getSampleRate(), total = (int) (seconds * rate), n = 0;
            float[] raw = new float[total];
            byte[] buf = new byte[rate / 50 * ch * 2];
            l.start();
            started.run();
            while (n < total) {
                int got = l.read(buf, 0, buf.length);
                if (got <= 0) break;
                float peak = 0;
                for (int i = 0; i + ch * 2 <= got && n < total; i += ch * 2) {
                    float s = 0;
                    for (int c = 0; c < ch; c++) s += (short) (buf[i + c * 2] & 255 | buf[i + c * 2 + 1] << 8) / 32768f / ch;
                    raw[n++] = s;
                    peak = Math.max(peak, Math.abs(s));
                }
                level = peak;
            }
            return resample(Arrays.copyOf(raw, n), rate);
        } finally {
            level = 0;
            l.stop();
            l.close();
        }
    }

    private static float[] fakeRecord(String wav, double seconds, Runnable started) throws LineUnavailableException {
        started.run();
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new java.io.File(wav))) {
            byte[] b = in.readAllBytes();
            float[] r = new float[(int) (seconds * RATE)];
            for (int i = 0; i < r.length && i * 2 + 1 < b.length; i++) r[i] = (short) (b[i * 2] & 255 | b[i * 2 + 1] << 8) / 32768f;
            for (int i = 0; i < r.length; i += RATE / 50) { // poziom na żywo jak z prawdziwego mikrofonu
                float peak = 0;
                for (int j = i; j < Math.min(r.length, i + RATE / 50); j++) peak = Math.max(peak, Math.abs(r[j]));
                level = peak;
                Thread.sleep(20);
            }
            level = 0;
            return r;
        } catch (Exception e) { throw new LineUnavailableException("fakeMic: " + e); }
    }

    static float[] resample(float[] a, int rate) {
        if (rate == RATE) return a;
        double k = (double) rate / RATE;
        float[] r = new float[(int) (a.length / k)];
        for (int i = 0; i < r.length; i++) { // uśrednianie okna = prosty filtr antyaliasingowy
            int s = (int) (i * k), e = Math.max(s + 1, Math.min(a.length, (int) ((i + 1) * k)));
            float v = 0;
            for (int j = s; j < e; j++) v += a[j];
            r[i] = v / (e - s);
        }
        return r;
    }

    /** Początki sylab w sekundach: lokalne wzrosty energii w paśmie głosu. */
    public static double[] onsets(float[] a) {
        int hop = RATE / 100, n = a.length / hop;
        double[] e = new double[n];
        float hp = 0, prev = 0, lp = 0;
        for (int i = 0; i < n; i++) {
            double s = 0;
            for (int j = i * hop; j < (i + 1) * hop; j++) {
                hp = 0.92f * (hp + a[j] - prev); // ~200 Hz górnoprzepustowy, tnie stopę z głośników
                prev = a[j];
                lp += 0.55f * (hp - lp);         // tnie hi-haty
                s += lp * lp;
            }
            e[i] = Math.sqrt(s / hop);
        }
        double[] sm = new double[n];
        for (int i = 0; i < n; i++) {
            double s = 0, w = 0;
            for (int j = -4; j <= 4; j++) if (i + j >= 0 && i + j < n) { double g = Math.exp(-j * j / 8.0); s += g * e[i + j]; w += g; }
            sm[i] = s / w;
        }
        double[] sorted = sm.clone();
        Arrays.sort(sorted);
        if (n < 20 || sorted[(int) (n * 0.95)] < 0.003) return new double[0];
        double gate = Math.max(0.003, Math.max(sorted[(int) (n * 0.95)] * 0.12, sorted[n / 10] * 2));
        List<Double> out = new ArrayList<>();
        double low = sm[0];
        int lowAt = 0, last = -100;
        boolean rising = true;
        double high = 0;
        for (int i = 1; i < n; i++) {
            if (rising) {
                if (sm[i] < low) { low = sm[i]; lowAt = i; }
                if (sm[i] > gate && sm[i] > low * 1.25 && i - last >= 8) {
                    int p = i;
                    while (p + 1 < n && sm[p + 1] > sm[p]) p++;
                    double half = (low + sm[p]) / 2;
                    int at = lowAt;
                    while (at < p && sm[at] < half) at++;
                    out.add(at / 100.0);
                    last = at;
                    rising = false;
                    high = sm[i];
                }
            } else {
                high = Math.max(high, sm[i]);
                if (sm[i] < high * 0.8) { rising = true; low = sm[i]; lowAt = i; }
            }
        }
        return out.stream().mapToDouble(Double::doubleValue).toArray();
    }

    // ---- odtwarzanie ----

    private static String cached = "";
    private static float[] beat;
    private static volatile SourceDataLine playing;

    /** Bit gotowy do puszczenia. Liczy się raz na bitwę, bo wszystkie czwórki są na tym samym. */
    static synchronized float[] beat(int no, long seed, int bpm, int bars) {
        String k = no + "/" + seed + "/" + bpm + "/" + bars;
        if (!k.equals(cached)) { beat = rymcraft.core.Beats.render(no, seed, bpm, bars); cached = k; }
        return beat;
    }

    /** Puszcza dźwięk 44,1 kHz w tle; błąd wyjścia audio nie przerywa nagrania. Nowy dźwięk ucina poprzedni. */
    static void play(float[] a, float volume) {
        stop();
        byte[] d = new byte[a.length * 2];
        for (int i = 0; i < a.length; i++) {
            short s = (short) (Math.clamp(a[i] * volume, -1f, 1f) * 32000);
            d[i * 2] = (byte) s;
            d[i * 2 + 1] = (byte) (s >> 8);
        }
        Thread.ofPlatform().daemon().name("rymcraft-beat").start(() -> {
            AudioFormat f = new AudioFormat(44100, 16, 1, true, false);
            try (SourceDataLine l = AudioSystem.getSourceDataLine(f)) {
                l.open(f, 8820);
                l.start();
                playing = l;
                l.write(d, 0, d.length);
                if (playing == l) l.drain();
                if (playing == l) playing = null;
            } catch (Exception e) { System.err.println("[rymcraft] dźwięk: " + e); }
        });
    }

    static boolean isPlaying() { return playing != null; }

    static void stop() {
        SourceDataLine l = playing;
        playing = null;
        if (l != null) { l.stop(); l.flush(); l.close(); }
    }
}
