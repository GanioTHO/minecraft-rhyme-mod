package rymcraft.client;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sound.sampled.*;

/** Jedno otwarcie mikrofonu dla nagrań, testu i głosu w grze. Podaje ramki po 20 ms: 960 próbek, 48 kHz mono. */
final class Mic {
    static final int FRAME = Opus.FRAME;
    interface Tap { void frame(float[] f); }

    private static final List<Tap> taps = new CopyOnWriteArrayList<>();
    private static Thread thread;
    private static String name = "";
    private static volatile boolean failed;

    static synchronized void listen(String mic, Tap t) throws LineUnavailableException {
        if (thread != null && thread.isAlive() && !name.equals(mic)) { Thread old = thread; old.interrupt(); try { old.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
        taps.add(t);
        if (thread != null && thread.isAlive() && name.equals(mic)) return;
        name = mic;
        failed = false;
        Runnable run;
        String fake = System.getProperty("rymcraft.fakeMic"), talk = System.getProperty("rymcraft.fakeTalk");
        if (fake != null || talk != null) run = () -> pretend(talk);
        else {
            TargetDataLine l;
            try { l = Audio.open(mic); } catch (LineUnavailableException e) { taps.remove(t); throw e; }
            run = () -> read(l);
        }
        thread = new Thread(run, "rymcraft-mic");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }
    static void stop(Tap t) { taps.remove(t); }
    static boolean alive() { return !failed && thread != null && thread.isAlive(); }

    private static boolean wanted() { return !taps.isEmpty() && !Thread.currentThread().isInterrupted(); }
    private static void give(float[] f) {
        float peak = 0;
        for (float v : f) peak = Math.max(peak, Math.abs(v));
        Audio.level = peak;
        for (Tap t : taps) try { t.frame(f); } catch (RuntimeException e) { System.err.println("[rymcraft] mikrofon: " + e); }
    }

    private static void read(TargetDataLine l) {
        try {
            AudioFormat f = l.getFormat();
            int ch = f.getChannels(), n = 0;
            double step = f.getSampleRate() / Opus.RATE, at = 0;
            float a = 0, b = 0, c = 0, d = 0; // ostatnie próbki, gdy mikrofon nie ma 48 kHz
            byte[] buf = new byte[(int) f.getSampleRate() / 50 * ch * 2];
            float[] out = new float[FRAME];
            l.start();
            while (wanted()) {
                int got = l.read(buf, 0, buf.length);
                if (got <= 0) break;
                for (int i = 0; i + ch * 2 <= got; i += ch * 2) {
                    double s = 0;
                    for (int k = 0; k < ch; k++) s += (short) (buf[i + k * 2] & 255 | buf[i + k * 2 + 1] << 8) / 32768.0 / ch;
                    a = b;
                    b = c;
                    c = d;
                    d = (float) s;
                    for (; at < 1; at += step) {
                        out[n++] = step == 1 ? d : Resample.between(a, b, c, d, (float) at);
                        if (n == FRAME) { give(out); out = new float[FRAME]; n = 0; }
                    }
                    at--;
                }
            }
        } catch (RuntimeException e) { System.err.println("[rymcraft] mikrofon: " + e); }
        finally { failed = !taps.isEmpty(); Audio.level = 0; l.stop(); l.close(); }
    }

    // ---- testy bez mikrofonu: pliki WAV mono 16 bit ----

    private static volatile float[] script;
    private static volatile int at;
    /** Nagranie właśnie się zaczyna: fakeMic leci od początku. */
    static void restart() { at = 0; }

    private static float[] wav(String f) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new java.io.File(f))) {
            byte[] b = in.readAllBytes();
            float[] r = new float[b.length / 2];
            for (int i = 0; i < r.length; i++) r[i] = (short) (b[i * 2] & 255 | b[i * 2 + 1] << 8) / 32768f;
            return Resample.to(r, (int) in.getFormat().getSampleRate(), Opus.RATE);
        } catch (Exception e) { System.err.println("[rymcraft] fakeMic: " + e); return new float[FRAME]; }
    }

    private static void pretend(String talk) {
        script = System.getProperty("rymcraft.fakeMic") == null ? new float[0] : wav(System.getProperty("rymcraft.fakeMic"));
        float[] loop = talk == null ? new float[0] : wav(talk);
        if (script.length > 0) at = script.length;
        long next = System.nanoTime();
        int k = 0;
        try {
            while (wanted()) {
                float[] f = new float[FRAME];
                for (int i = 0; i < FRAME; i++) {
                    if (at < script.length) f[i] = script[at++];
                    else if (loop.length > 0) f[i] = loop[k++ % loop.length];
                }
                give(f);
                next += 20_000_000L;
                long wait = next - System.nanoTime();
                if (wait > 0) Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
            }
        } catch (InterruptedException ignored) {}
        Audio.level = 0;
    }
}
