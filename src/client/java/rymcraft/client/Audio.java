package rymcraft.client;

import javax.sound.sampled.*;
import java.util.*;

/** Mikrofon i bit przez javax.sound (działa na Macu, Windowsie i Linuksie bez dodatkowych bibliotek). */
public final class Audio {
    /** Dźwięk dla rozpoznawania mowy. Mikrofon i nagrania mają Opus.RATE. */
    public static final int RATE = 16000;
    /** Bieżący poziom mikrofonu 0..1 do paska na ekranie. */
    public static volatile float level;

    public static List<String> microphones() {
        List<String> r = new ArrayList<>();
        r.add("");
        for (javax.sound.sampled.Mixer.Info i : AudioSystem.getMixerInfo()) {
            try {
                for (Line.Info l : AudioSystem.getMixer(i).getTargetLineInfo())
                    if (TargetDataLine.class.isAssignableFrom(l.getLineClass())) { r.add(i.getName()); break; }
            } catch (Exception ignored) {}
        }
        return r;
    }

    static TargetDataLine open(String mic) throws LineUnavailableException {
        Exception last = null;
        for (int rate : new int[]{48000, 44100, 16000}) for (int ch : new int[]{1, 2}) {
            AudioFormat f = new AudioFormat(rate, 16, ch, true, false);
            try {
                TargetDataLine l = null;
                for (javax.sound.sampled.Mixer.Info i : AudioSystem.getMixerInfo())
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

    public interface Live { void frame(int at, float[] f); }

    /** Nagranie dla Whispera i wykrywania sylab. */
    public static float[] speech(float[] a) { return Resample.to(a, Opus.RATE, RATE); }

    /** Nagrywa przez podany czas (48 kHz). started jest wołane, gdy mikrofon już działa, i zwraca, po ilu sekundach słychać bit: o tyle przesuwa się początek nagrania. */
    public static float[] record(String mic, double seconds, java.util.function.DoubleSupplier started, Live live) throws LineUnavailableException {
        int total = (int) (seconds * Opus.RATE);
        float[] all = new float[total + Opus.RATE]; // zapas na opóźnienie wyjścia
        int[] n = {0, 0};
        boolean[] go = {false};
        var first = new java.util.concurrent.CountDownLatch(1);
        var end = new java.util.concurrent.CountDownLatch(1);
        Mic.Tap tap = f -> {
            first.countDown();
            synchronized (n) {
                if (!go[0]) return;
                int m = Math.min(f.length, all.length - n[0]);
                System.arraycopy(f, 0, all, n[0], m);
                n[0] += m;
                live.frame(n[0] - m - n[1], f);
                if (n[0] >= total + n[1]) end.countDown();
            }
        };
        Mic.listen(mic, tap);
        try {
            if (!first.await(4, java.util.concurrent.TimeUnit.SECONDS)) throw new LineUnavailableException("Mikrofon nic nie wysyła");
            synchronized (n) {
                Mic.restart();
                n[1] = Math.min(Opus.RATE / 2, (int) (started.getAsDouble() * Opus.RATE));
                go[0] = true;
            }
            long until = System.nanoTime() + (long) ((seconds + 3) * 1e9);
            while (!end.await(200, java.util.concurrent.TimeUnit.MILLISECONDS)) if (!Mic.alive() || System.nanoTime() > until) break;
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        finally { Mic.stop(tap); }
        synchronized (n) { go[0] = false; return Arrays.copyOfRange(all, n[1], Math.max(n[1], Math.min(n[0], total + n[1]))); }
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
    private static volatile Mixer.Source playing;

    /** Bit gotowy do puszczenia. Liczy się raz na bitwę, bo wszystkie czwórki są na tym samym. */
    static synchronized float[] beat(int no, long seed, int bpm, int bars) {
        String k = no + "/" + seed + "/" + bpm + "/" + bars;
        if (!k.equals(cached)) { beat = rymcraft.core.Beats.render(no, seed, bpm, bars); cached = k; }
        return beat;
    }

    /** Puszcza dźwięk 44,1 kHz w tle. Nowy ucina poprzedni. */
    static void play(float[] a, float volume) {
        stop();
        int[] at = {0};
        Mixer.Source s = (l, r, n) -> {
            for (int i = 0; i < n && at[0] < a.length; i++, at[0]++) { l[i] += a[at[0]] * volume; r[i] += a[at[0]] * volume; }
            return at[0] < a.length;
        };
        playing = s;
        Mixer.play(s);
    }

    static boolean isPlaying() { return Mixer.has(playing); }

    static void stop() {
        Mixer.stop(playing);
        playing = null;
        Talk.hush();
    }
}
