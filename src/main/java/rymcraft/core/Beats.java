package rymcraft.core;

import java.util.*;

/** Bity robione w kodzie, bez żadnych sampli. Ten sam numer i ziarno dają u każdego gracza ten sam dźwięk. */
public final class Beats {
    public static final int RATE = 44100;

    private enum Bass { PLUCK, SUB, SAW, SQUARE, UPRIGHT }
    private enum Keys { EPIANO, PAD, BELL, PIANO, ORGAN, NONE }
    private enum Lead { NONE, BELL, WHISTLE, COWBELL, SQUARE, MARIMBA, FLUTE }

    /** Bębny na 2 takty po 16 kroków (x mocno, o cicho), bas w stopniach gamy molowej, akordy po jednym na takt. */
    public record Beat(String name, int bpm, double swing, String kick, String snare, String hat, String bass, int[] chords, Bass bassKind, Keys keys, String stabs, Lead lead, double leadDensity, double dirt) {}

    public static final List<Beat> ALL = List.of(
        new Beat("Boom bap", 90, 0.16, "x.....x...x.....x.....xx..x.....", "....x.......x......ox.......x..o", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.xo", "0.....0...2.....0.....04..3.....", new int[]{0, 0, 5, 4}, Bass.PLUCK, Keys.EPIANO, "x.........x.....", Lead.NONE, 0, 0.15),
        new Beat("Trap", 70, 0, "x.....x...x.x...x..x..x...x.....", "....x.......x.......x.......x...", "xoxoxoxoxoxoxxxxxoxoxoxoxxxxxoxo", "0.....0...0.....5..5..5...4.....", new int[]{0, 0, 5, 4}, Bass.SUB, Keys.PAD, "x...............", Lead.BELL, 0.35, 0.1),
        new Beat("Drill", 71, 0, "x..x..x...x.....x.....x..x......", "....x.........x.....x......x..o.", "x..x..x.x..x..x.x..x..x.x..x.xxx", "0..0..3...2.....5.....4..3......", new int[]{0, 0, 5, 3}, Bass.SUB, Keys.PAD, "x...............", Lead.MARIMBA, 0.3, 0.12),
        new Beat("Lo-fi", 80, 0.22, "x......x..x.....x......x.x......", "....x.......x.......x.......x...", "x.o.x.o.x.o.x.o.x.o.x.o.x.o.x.oo", "0......0..4.....3......3..4.....", new int[]{0, 3, 5, 4}, Bass.UPRIGHT, Keys.EPIANO, "x.....x.........", Lead.NONE, 0, 0.25),
        new Beat("G-funk", 92, 0.08, "x..x....x.x.....x..x....x.x...x.", "....x.......x.......x.......x...", "x.xxx.xxx.xxx.xxx.xxx.xxx.xxx.xx", "0..0..0.2.3.....0..0..0.4.3.2...", new int[]{0, 0, 3, 4}, Bass.SAW, Keys.ORGAN, "..x...x...x...x.", Lead.WHISTLE, 0.3, 0.05),
        new Beat("Phonk", 76, 0, "x..x..x.x..x....x..x..x.x..x..x.", "....x.......x.......x.......x...", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.xxxx", "0..0..0.0..3....0..0..0.5..4..3.", new int[]{0, 0, 0, 5}, Bass.SUB, Keys.NONE, "................", Lead.COWBELL, 0.6, 0.45),
        new Beat("Grime", 70, 0, "x..x...x..x.....x..x......x.x...", "....x.......x.......x.......x..o", "x.x.xxx.x.x.x.x.x.x.xxx.x.x.xxxx", "0..0...3..2.....0..0......5.4...", new int[]{0, 0, 0, 1}, Bass.SQUARE, Keys.NONE, "................", Lead.SQUARE, 0.4, 0.2),
        new Beat("Old school", 100, 0, "x...x..x..x.x...x...x..x..x...x.", "....x.......x.......x.......x.x.", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", "0..0..0...3...4.0..0..0...4.3.2.", new int[]{0, 0, 5, 4}, Bass.PLUCK, Keys.ORGAN, "x..x..x.........", Lead.NONE, 0, 0.1),
        new Beat("Jazz rap", 86, 0.26, "x.....o...x.....x......xo.x.....", "....x..o....x.......x..o....x...", "x...x.x.x...x.x.x...x.x.x...x.x.", "0...2...4...5...3...4...2...1...", new int[]{0, 3, 1, 4}, Bass.UPRIGHT, Keys.PIANO, "x.....x....x....", Lead.FLUTE, 0.2, 0.1),
        new Beat("Latino", 95, 0, "x...x...x...x...x...x...x...x...", "...x..x....x..x....x..x....x..x.", "x.o.x.o.x.o.x.o.x.o.x.o.x.o.x.oo", "0...0..0..0.0...5...5..5..4.4...", new int[]{0, 0, 5, 4}, Bass.SUB, Keys.PIANO, "..x..x....x..x..", Lead.MARIMBA, 0.35, 0.05));

    private static final int[] MINOR = {0, 2, 3, 5, 7, 8, 10}, PENTA = {0, 3, 5, 7, 10};

    private static double hz(double midi) { return 440 * Math.pow(2, (midi - 69) / 12); }
    private static int degree(int d) { return MINOR[Math.floorMod(d, 7)] + 12 * Math.floorDiv(d, 7); }

    /** 1 takt odliczania + bars taktów, mono, -1..1, głośność wyrównana między bitami. */
    public static float[] render(int beat, long seed, int bpm, int bars) {
        Beat b = ALL.get(beat);
        Random r = new Random(seed * 31 + beat);
        double step = 60.0 / bpm / 4;
        int root = 41 + r.nextInt(7); // F2..B2
        float[] drums = new float[(int) ((bars + 1) * 16 * step * RATE) + 1], music = new float[drums.length];
        for (int i = 0; i < 4; i++) tone(drums, i * 4 * step, 0.07, i == 0 ? 1568 : 1046, 0.5, 30);

        // motyw melodii: 2 takty losowane raz i powtarzane, żeby wpadał w ucho
        int[] motif = new int[32];
        int at = 2;
        for (int i = 0; i < 32; i++) {
            boolean strong = i % 4 == 0;
            motif[i] = b.lead != Lead.NONE && r.nextDouble() < b.leadDensity * (i % 2 == 1 ? 0.35 : strong ? 1.5 : 0.9) ? at = Math.clamp(at + r.nextInt(5) - 2, 0, 7) : -1;
        }
        if (b.lead != Lead.NONE) motif[0] = 2;

        for (int bar = 0; bar < bars; bar++) {
            int half = bar % 2 * 16, chord = b.chords[bar % b.chords.length];
            for (int i = 0; i < 16; i++) {
                double t = ((bar + 1) * 16 + i + (i % 2 == 1 ? b.swing : 0)) * step;
                int k = half + i;
                if (b.kick.charAt(k) != '.') kick(drums, t, b.kick.charAt(k) == 'x' ? 1 : 0.55, b.bassKind == Bass.SUB);
                if (b.snare.charAt(k) != '.') snare(drums, t, b.snare.charAt(k) == 'x' ? 0.6 : 0.2, b.bassKind == Bass.SUB || b.bassKind == Bass.SQUARE, r);
                char h = b.hat.charAt(k);
                if (h != '.') {
                    hat(drums, t, h == 'x' ? 0.17 : 0.08, k == 31 ? 0.18 : 0.045, r);
                    if (b.hat.startsWith("xxxx", k & ~3) && b.bpm < 80) hat(drums, t + step / 2, 0.1, 0.03, r); // trapowa przebitka
                }
                char c = b.bass.charAt(k);
                if (c != '.') {
                    int n = 1;
                    while (i + n < 16 && b.bass.charAt(k + n) == '.') n++;
                    bass(music, t, Math.min(n, 8) * step, root + degree(c - '0'), b.bassKind);
                }
                if (b.stabs.charAt(i) == 'x') {
                    int n = 1;
                    while (i + n < 16 && b.stabs.charAt(i + n) != 'x') n++;
                    for (int v = 0; v < 4; v++) keys(music, t, n * step, root + 12 + degree(chord + v * 2) + (v == 0 ? 12 : 0), b.keys);
                }
                if (motif[k] >= 0) lead(music, t, step * 3, root + 24 + PENTA[motif[k] % 5] + 12 * (motif[k] / 5), b.lead);
            }
        }
        if (b.name.equals("Lo-fi")) for (int i = 0; i < music.length; i++) music[i] += (float) (r.nextGaussian() * 0.006 + (r.nextInt(9000) == 0 ? 0.15 : 0)); // trzaski winyla
        duck(music, b, step, bars);
        // miks: równa głośność (RMS), lekkie nasycenie zamiast przesteru
        float[] m = new float[drums.length];
        double sum = 0;
        for (int i = 0; i < m.length; i++) { m[i] = drums[i] + music[i]; sum += m[i] * m[i]; }
        double gain = 0.2 / Math.sqrt(sum / m.length + 1e-9), drive = 1 + b.dirt * 3;
        for (int i = 0; i < m.length; i++) m[i] = (float) (Math.tanh(m[i] * gain * drive) / Math.pow(drive, 0.6));
        return m;
    }

    /** Muzyka przygasa pod stopą, dzięki czemu bas i stopa się nie gryzą. */
    private static void duck(float[] m, Beat b, double step, int bars) {
        for (int bar = 0; bar < bars; bar++) for (int i = 0; i < 16; i++) {
            if (b.kick.charAt(bar % 2 * 16 + i) != 'x') continue;
            int o = (int) (((bar + 1) * 16 + i + (i % 2 == 1 ? b.swing : 0)) * step * RATE), n = RATE / 7;
            for (int k = 0; k < n && o + k < m.length; k++) m[o + k] *= (float) (0.45 + 0.55 * k / n);
        }
    }

    // ---- bębny ----

    private static void kick(float[] m, double at, double v, boolean deep) {
        double ph = 0;
        for (int i = 0, o = (int) (at * RATE), n = (int) (RATE * (deep ? 0.35 : 0.24)); i < n && o + i < m.length; i++) {
            double x = i / (double) RATE;
            ph += 2 * Math.PI * ((deep ? 42 : 50) + 130 * Math.exp(-x * 38)) / RATE;
            m[o + i] += (float) (v * Math.sin(ph) * Math.exp(-x * (deep ? 9 : 14)) * (1 - i / (double) n));
        }
    }

    private static void snare(float[] m, double at, double v, boolean clap, Random r) {
        double lp = 0, hp = 0, prev = 0;
        for (int i = 0, o = (int) (at * RATE), n = RATE / 5; i < n && o + i < m.length; i++) {
            double x = i / (double) RATE, w = r.nextDouble() * 2 - 1;
            lp += 0.5 * (w - lp);
            hp = 0.9 * (hp + lp - prev);
            prev = lp;
            double env = clap ? Math.exp(-x * 24) * (x < 0.024 ? 0.4 + 0.6 * (1 - x % 0.008 / 0.008) : 1) : Math.exp(-x * 19);
            m[o + i] += (float) (v * env * hp * 1.9 + (clap ? 0 : v * 0.55 * Math.sin(2 * Math.PI * 190 * x) * Math.exp(-x * 30)));
        }
    }

    private static void hat(float[] m, double at, double v, double len, Random r) {
        double p = 0, q = 0;
        for (int i = 0, o = (int) (at * RATE), n = (int) (len * RATE); i < n && o + i < m.length; i++) {
            double w = r.nextDouble() * 2 - 1, d = w - p;
            m[o + i] += (float) (v * (d - q) * 0.7 * Math.exp(-4.5 * i / n));
            q = d;
            p = w;
        }
    }

    private static void tone(float[] m, double at, double len, double f, double v, double decay) {
        for (int i = 0, o = (int) (at * RATE), n = (int) (len * RATE); i < n && o + i < m.length; i++) m[o + i] += (float) (v * Math.sin(2 * Math.PI * f * i / RATE) * Math.exp(-decay * i / RATE) * Math.min(1, (n - i) / 200.0));
    }

    // ---- instrumenty ----

    private static double env(int i, int n, double attack) { return Math.min(1, i / (attack * RATE)) * Math.min(1, (n - i) / (0.012 * RATE)); }
    private static double saw(double ph) { return 2 * (ph - Math.floor(ph + 0.5)); }

    private static void bass(float[] m, double at, double len, int midi, Bass kind) {
        double f = hz(midi - (midi > (kind == Bass.SUB || kind == Bass.SAW ? 44 : 48) ? 12 : 0)), ph = 0, lp = 0;
        for (int i = 0, o = (int) (at * RATE), n = (int) (len * RATE); i < n && o + i < m.length; i++) {
            double x = i / (double) RATE;
            ph += f / RATE;
            double s = Math.sin(2 * Math.PI * ph), v = switch (kind) {
                case SUB -> Math.tanh(1.8 * s + 0.25 * Math.sin(4 * Math.PI * ph)) * Math.exp(-x * 1.6) * 0.75;
                case PLUCK -> (s + 0.45 * Math.sin(4 * Math.PI * ph) * Math.exp(-x * 9) + 0.2 * Math.sin(6 * Math.PI * ph) * Math.exp(-x * 14)) * Math.exp(-x * 3.2) * 0.6;
                case UPRIGHT -> (s + 0.35 * Math.sin(4 * Math.PI * ph) + 0.15 * Math.sin(6 * Math.PI * ph) * Math.exp(-x * 20)) * Math.exp(-x * 4) * 0.6;
                case SAW -> { lp += (0.06 + 0.16 * Math.exp(-x * 9)) * (saw(ph) - lp); yield (lp * 0.9 + s * 0.35) * 0.65; }
                case SQUARE -> { lp += 0.12 * (Math.signum(s) - lp); yield (lp * 0.55 + s * 0.3) * 0.7; }
            };
            m[o + i] += (float) (v * env(i, n, 0.004));
        }
    }

    private static void keys(float[] m, double at, double len, int midi, Keys kind) {
        if (kind == Keys.NONE) return;
        double f = hz(midi), lp = 0;
        for (int i = 0, o = (int) (at * RATE), n = (int) (len * RATE); i < n && o + i < m.length; i++) {
            double x = i / (double) RATE, p = f * x, w = 2 * Math.PI * p, v = switch (kind) {
                case EPIANO -> Math.sin(w + 1.1 * Math.exp(-x * 7) * Math.sin(w * 2)) * Math.exp(-x * 1.9) * (1 + 0.12 * Math.sin(2 * Math.PI * 4.6 * x)) * 0.13;
                case PIANO -> (Math.sin(w) + 0.5 * Math.sin(2 * w) * Math.exp(-x * 4) + 0.25 * Math.sin(3 * w) * Math.exp(-x * 7)) * Math.exp(-x * 2.6) * 0.11;
                case ORGAN -> (Math.sin(w) + 0.4 * Math.sin(2 * w) + 0.25 * Math.sin(4 * w)) * Math.exp(-x * 6) * 0.11;
                case BELL -> Math.sin(w + 2 * Math.exp(-x * 5) * Math.sin(w * 3.5)) * Math.exp(-x * 3) * 0.1;
                default -> { lp += 0.045 * (saw(p) + saw(p * 1.006) + saw(p * 0.995) - lp); yield lp * 0.06; }
            };
            m[o + i] += (float) (v * env(i, n, kind == Keys.PAD ? 0.15 : 0.004));
        }
    }

    private static void lead(float[] m, double at, double len, int midi, Lead kind) {
        double f = hz(midi), ph = 0;
        for (int i = 0, o = (int) (at * RATE), n = (int) (Math.max(len, 0.35) * RATE); i < n && o + i < m.length; i++) {
            double x = i / (double) RATE;
            ph += f * (kind == Lead.WHISTLE || kind == Lead.FLUTE ? 1 + 0.006 * Math.sin(2 * Math.PI * 5.5 * x) * Math.min(1, x * 6) : 1) / RATE;
            double w = 2 * Math.PI * ph, v = switch (kind) {
                case BELL -> Math.sin(w + 1.6 * Math.exp(-x * 6) * Math.sin(w * 3.01)) * Math.exp(-x * 4) * 0.16;
                case WHISTLE -> Math.sin(2 * w) * 0.085;
                case FLUTE -> (Math.sin(w) + 0.15 * Math.sin(2 * w)) * 0.11;
                case COWBELL -> (Math.signum(Math.sin(w)) + Math.signum(Math.sin(w * 1.504))) * Math.exp(-x * 9) * 0.1;
                case SQUARE -> Math.signum(Math.sin(w)) * Math.exp(-x * 5) * 0.075;
                case MARIMBA -> (Math.sin(w) + 0.3 * Math.sin(4 * w) * Math.exp(-x * 25)) * Math.exp(-x * 9) * 0.2;
                default -> 0;
            };
            m[o + i] += (float) (v * env(i, n, kind == Lead.FLUTE || kind == Lead.WHISTLE ? 0.03 : 0.002));
        }
    }
}
