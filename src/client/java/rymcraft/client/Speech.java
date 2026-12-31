package rymcraft.client;

import io.github.givimad.whisperjni.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.Arrays;

/** Lokalny Whisper (whisper.cpp). Model pobiera się raz, potem wszystko działa offline. */
public final class Speech {
    public static volatile String status = "";
    private static WhisperJNI whisper;
    private static WhisperContext ctx;
    private static String loaded = "";

    public static synchronized void prepare(Path dir, String model) throws IOException {
        if (ctx != null && loaded.equals(model)) return;
        Path f = dir.resolve("ggml-" + model + ".bin");
        if (!Files.exists(f)) download(f, model);
        status = "Ładuję model głosu...";
        try {
            if (whisper == null) {
                WhisperJNI.loadLibrary();
                WhisperJNI.setLibraryLogger(null);
                whisper = new WhisperJNI();
            }
            if (ctx != null) { whisper.free(ctx); ctx = null; }
            ctx = whisper.init(f);
            if (ctx == null) { Files.deleteIfExists(f); throw new IOException("Uszkodzony plik modelu, pobierz go jeszcze raz"); }
            loaded = model;
        } finally { status = ""; }
    }

    private static void download(Path f, String model) throws IOException {
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".part");
        URLConnection c = URI.create("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-" + model + ".bin").toURL().openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        long size = c.getContentLengthLong(), n = 0;
        try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(tmp)) {
            byte[] b = new byte[1 << 16];
            for (int r; (r = in.read(b)) > 0; ) {
                out.write(b, 0, r);
                n += r;
                status = "Pobieram model głosu: " + (size > 0 ? n * 100 / size + "%" : n / 1_000_000 + " MB");
            }
            if (size > 0 && n != size) throw new IOException("Pobieranie modelu przerwane");
        } finally { status = ""; }
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    public static synchronized String transcribe(float[] a, String lang, String prompt) {
        double[] on = Audio.onsets(a);
        if (on.length < 2) return "";
        double end = on[on.length - 1] + 0.6; // po ostatniej sylabie Whisper potrafi zmyślać, więc ucinamy ciszę
        a = Arrays.copyOf(a, Math.min(a.length, (int) (end * Audio.RATE)));
        float peak = 0.01f;
        for (float v : a) peak = Math.max(peak, Math.abs(v));
        float[] x = new float[a.length + Audio.RATE / 2]; // cisza na końcu, żeby nie ucinało ostatniego słowa
        for (int i = 0; i < a.length; i++) x[i] = a[i] / peak * 0.9f;
        WhisperFullParams p = new WhisperFullParams();
        p.language = lang;
        p.initialPrompt = prompt;
        p.noContext = true;
        p.printProgress = p.printTimestamps = p.printRealtime = p.printSpecial = false;
        p.nThreads = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));
        if (whisper.full(ctx, p, x, x.length) != 0) throw new IllegalStateException("Whisper zwrócił błąd");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < whisper.fullNSegments(ctx); i++) if (whisper.fullGetSegmentTimestamp0(ctx, i) / 100.0 < end) b.append(whisper.fullGetSegmentText(ctx, i)).append(' ');
        return b.toString().replaceAll("\\[[^\\]]*]|\\([^)]*\\)|\\*[^*]*\\*", " ").replaceAll("(?i)napisy (stworzone|wykonane)?.*amara\\.org.*", "").replaceAll("\\s+", " ").trim();
    }
}
