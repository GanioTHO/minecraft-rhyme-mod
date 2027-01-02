package rymcraft.client;

/** Jakość nagrań: poziom tonów po zapisie, przesunięcie w czasie i głos na żywo ramka po ramce. */
public class SoundTest {
    private static float[] tone(double hz, int n) { float[] a = new float[n]; for (int i = 0; i < n; i++) a[i] = (float) (0.4 * Math.sin(2 * Math.PI * hz * i / Opus.RATE)); return a; }
    /** Siła tonu w dB względem oryginału. */
    private static double db(float[] a, double hz, int rate) {
        double s = 0, c = 0;
        int from = a.length / 4, n = a.length / 2;
        for (int i = from; i < from + n; i++) { double p = 2 * Math.PI * hz * i / rate; s += a[i] * Math.sin(p); c += a[i] * Math.cos(p); }
        return 20 * Math.log10(Math.hypot(s, c) * 2 / n / 0.4 + 1e-9);
    }
    private static int click(float[] a) { int k = 0; for (int i = 0; i < a.length; i++) if (Math.abs(a[i]) > Math.abs(a[k])) k = i; return k; }

    public static boolean run() {
        boolean ok = true;
        for (double hz : new double[]{200, 3000, 10000, 15000}) {
            double d = db(Opus.decode(Opus.encode(tone(hz, Opus.RATE), 1)), hz, Opus.RATE), low = db(Resample.to(tone(hz, Opus.RATE), 48000, 44100), hz, 44100);
            System.out.printf("%.0f Hz: nagranie %.1f dB, odsłuch 44,1 kHz %.1f dB%n", hz, d, low);
            ok &= Math.abs(d) < 3 && Math.abs(low) < 1;
        }
        double alias = db(Resample.to(tone(10000, Opus.RATE), 48000, 16000), 6000, 16000);
        System.out.printf("dla Whispera: 10 kHz przecieka do 6 kHz na %.0f dB%n", alias);
        ok &= alias < -50;
        float[] p = new float[Opus.RATE * 2];
        for (int i = 0; i < 200; i++) p[50000 + i] = (float) (0.7 * Math.sin(i * Math.PI / 20) * Math.sin(i * Math.PI / 200));
        float[] q = Opus.decode(Opus.encode(p, 1));
        Opus.Enc e = new Opus.Enc(64_000);
        Opus.Dec d = new Opus.Dec();
        float[] live = new float[p.length + Opus.FRAME];
        int bytes = 0;
        for (int at = 0; at < p.length; at += Opus.FRAME) { byte[] b = e.frame(p, at, 1); bytes += b.length; float[] f = d.frame(b); for (int i = 0; i < f.length; i++) if (at - e.late + i >= 0) live[at - e.late + i] = f[i]; }
        System.out.println("przesunięcie: zapis " + (click(q) - click(p)) + " próbek, na żywo " + (click(live) - click(p)) + ", długość " + q.length + "/" + p.length + ", na żywo " + bytes / 2 + " B/s");
        return ok && Math.abs(click(q) - click(p)) < 50 && Math.abs(click(live) - click(p)) < 50 && q.length == p.length && Opus.decode(new byte[16000]).length == 48000;
    }
}
