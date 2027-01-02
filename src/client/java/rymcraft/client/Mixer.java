package rymcraft.client;

import java.io.*;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sound.sampled.*;

/** Jedno wyjście dźwięku dla bitów, odsłuchu i głosów. Wszystko miksuje się w próbkach, więc głos i bit nie mogą się rozjechać. */
final class Mixer {
    static final int RATE = 44100;
    private static final int CHUNK = RATE / 100, BUFFER = RATE * 8 / 100 * 4; // 10 ms na raz, 80 ms w kolejce
    /** Dokłada swoje próbki; false = skończone. */
    interface Source { boolean add(float[] l, float[] r, int n); }

    private static final List<Source> sources = new CopyOnWriteArrayList<>();
    private static Thread thread;
    private static volatile SourceDataLine line;

    static synchronized void play(Source s) {
        sources.add(s);
        if (thread == null || !thread.isAlive()) {
            thread = new Thread(Mixer::run, "rymcraft-mixer");
            thread.setDaemon(true);
            thread.setPriority(Thread.MAX_PRIORITY);
            thread.start();
        }
    }
    static void stop(Source s) { if (s != null) sources.remove(s); }
    static boolean has(Source s) { return s != null && sources.contains(s); }

    /** Ile sekund dźwięku czeka w kolejce, czyli o tyle później będzie słychać to, co dokładamy teraz. */
    static double lag() {
        SourceDataLine l = line;
        return l == null ? 0 : Math.max(0, l.getBufferSize() - l.available()) / 4.0 / RATE;
    }

    private static void run() {
        AudioFormat f = new AudioFormat(RATE, 16, 2, true, false);
        SourceDataLine out = null;
        try {
            out = AudioSystem.getSourceDataLine(f);
            out.open(f, BUFFER);
            out.start();
            line = out;
        } catch (Exception e) { System.err.println("[rymcraft] dźwięk: " + e); out = null; } // bez wyjścia liczymy dalej, żeby bitwa szła normalnie
        float[] l = new float[CHUNK], r = new float[CHUNK];
        byte[] b = new byte[CHUNK * 4];
        long next = System.nanoTime(), idle = next;
        String dump = System.getProperty("rymcraft.dump"); // testy: zapis tego, co poszło na głośniki
        try (OutputStream file = dump == null ? OutputStream.nullOutputStream() : new FileOutputStream(dump, true)) {
            while (true) {
                long now = System.nanoTime();
                if (!sources.isEmpty()) idle = now;
                synchronized (Mixer.class) { if (now - idle > 3_000_000_000L && sources.isEmpty()) { thread = null; line = null; break; } }
                java.util.Arrays.fill(l, 0);
                java.util.Arrays.fill(r, 0);
                for (Source s : sources) {
                    boolean more = false;
                    try { more = s.add(l, r, CHUNK); } catch (RuntimeException e) { System.err.println("[rymcraft] dźwięk: " + e); }
                    if (!more) sources.remove(s);
                }
                for (int i = 0; i < CHUNK; i++) for (int c = 0; c < 2; c++) {
                    float v = c == 0 ? l[i] : r[i];
                    short s = (short) ((Math.abs(v) < 0.8f ? v : Math.signum(v) * (0.8f + 0.2f * (float) Math.tanh((Math.abs(v) - 0.8f) * 5))) * 32000); // miękki limiter
                    b[i * 4 + c * 2] = (byte) s;
                    b[i * 4 + c * 2 + 1] = (byte) (s >> 8);
                }
                file.write(b);
                if (out != null) out.write(b, 0, b.length);
                else {
                    next += 10_000_000L;
                    long wait = next - System.nanoTime();
                    if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                }
            }
        } catch (Exception e) { System.err.println("[rymcraft] dźwięk: " + e); }
        finally { if (out != null) { out.stop(); out.close(); } }
    }
}
