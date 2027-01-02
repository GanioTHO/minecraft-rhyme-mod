package rymcraft.client;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.sound.sampled.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import rymcraft.Clip;
import rymcraft.*;

/** Nagrania z bitew: do odsłuchu w menu i do plików w rymcraft-nawijki (dźwięk każdej czwórki i wynik.txt). */
final class Takes {
    static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("rymcraft-nawijki");
    private static final AudioFormat PCM = new AudioFormat(Audio.RATE, 16, 1, true, false), ULAW = new AudioFormat(AudioFormat.Encoding.ULAW, Audio.RATE, 8, 1, 1, Audio.RATE, false);
    /** Czwórki ostatniej bitwy, po numerze kolejki. */
    private static final Map<Integer, byte[]> clips = new ConcurrentHashMap<>();
    private static volatile int battle = -1;
    private static int savedNo = -1;
    private static Path saved;

    private static synchronized void put(int no, int turn, byte[] ulaw) {
        if (no != battle) { clips.clear(); battle = no; }
        clips.put(turn, ulaw);
    }

    /** Własne nagranie, od początku odliczania. */
    static void mine(int no, int turn, float[] a) {
        float peak = 0.02f;
        for (float v : a) peak = Math.max(peak, Math.abs(v));
        byte[] pcm = new byte[a.length * 2];
        for (int i = 0; i < a.length; i++) {
            short s = (short) (a[i] / peak * 30000);
            pcm[i * 2] = (byte) s;
            pcm[i * 2 + 1] = (byte) (s >> 8);
        }
        byte[] u = convert(pcm, PCM, ULAW);
        put(no, turn, u);
        if (RhymeClient.settings.shareTakes && u.length <= Clip.MAX) Minecraft.getInstance().execute(() -> { if (ClientPlayNetworking.canSend(Clip.TYPE)) ClientPlayNetworking.send(new Clip(no, turn, u)); });
    }

    static void receive(Clip c) { put(c.battle(), c.turn(), c.audio()); }

    static boolean has(int no, int turn) { return no == battle && clips.containsKey(turn); }

    /** Głos z bitem pod spodem, tak jak brzmiało to w bitwie. */
    static void play(JsonObject result, int turn) {
        byte[] u = clips.get(turn);
        if (u == null) return;
        RhymeClient.POOL.execute(() -> {
            byte[] pcm = convert(u, ULAW, PCM);
            float[] m = Audio.beat(result.get("beat").getAsInt(), result.get("seed").getAsLong(), result.get("bpm").getAsInt(), result.get("bars").getAsInt()).clone();
            for (int i = 0; i < m.length; i++) {
                double p = i * (double) Audio.RATE / 44100;
                int k = (int) p;
                float a = at(pcm, k), b = at(pcm, k + 1);
                m[i] = m[i] * 0.55f * RhymeClient.settings.beatVolume + (float) (a + (b - a) * (p - k)) * 0.7f;
            }
            Audio.play(m, 1);
        });
    }

    private static float at(byte[] pcm, int i) { return i * 2 + 1 < pcm.length ? (short) (pcm[i * 2] & 255 | pcm[i * 2 + 1] << 8) / 32768f : 0; }

    private static byte[] convert(byte[] d, AudioFormat from, AudioFormat to) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(to, new AudioInputStream(new ByteArrayInputStream(d), from, d.length / from.getFrameSize()))) { return in.readAllBytes(); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }

    /** Zapis po bitwie. Gdy wynik zmieni się ręcznie, poprawia tylko plik z tekstem. */
    static void save(JsonObject o) {
        if (!RhymeClient.settings.saveTakes) return;
        RhymeClient.POOL.execute(() -> {
            try { write(o); } catch (IOException | RuntimeException e) { RhymeMod.LOG.error("Zapis nawijki", e); }
        });
    }

    /** Nazwa pliku, która przejdzie na każdym systemie. */
    private static String ascii(String s) { return java.text.Normalizer.normalize(s.replace('ł', 'l').replace('Ł', 'L'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9 _-]", "_"); }

    private static synchronized void write(JsonObject o) throws IOException {
        int no = o.get("no").getAsInt(), win = o.get("result").getAsInt();
        boolean again = no == savedNo;
        if (!again && o.get("quiet").getAsBoolean()) return;
        LocalDateTime now = LocalDateTime.now();
        List<String> names = new ArrayList<>();
        for (JsonElement r : o.getAsJsonArray("rows")) names.add(r.getAsJsonObject().get("name").getAsString());
        if (!again) {
            String n = now.format(DateTimeFormatter.ofPattern("HH-mm-ss")) + " " + o.get("block").getAsString() + " " + String.join(" vs ", names.subList(0, Math.min(4, names.size())));
            saved = DIR.resolve(now.toLocalDate().toString()).resolve(ascii(n));
            savedNo = no;
            Files.createDirectories(saved);
        }
        StringBuilder b = new StringBuilder();
        b.append(o.get("block").getAsString()).append(", ").append(now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))).append(", ").append(rymcraft.core.Beats.ALL.get(o.get("beat").getAsInt()).name()).append(' ').append(o.get("bpm").getAsInt()).append(" BPM\n");
        b.append(RhymeClient.tr("Wygrywa: ", "Winner: ")).append(win < 0 ? "-" : names.get(win)).append('\n');
        int i = 0;
        for (JsonElement e : o.getAsJsonArray("rows")) {
            JsonObject r = e.getAsJsonObject();
            b.append('\n').append(names.get(i)).append(": ").append(r.get("total").getAsInt()).append("  (").append(RhymeClient.tr("rymy ", "rhymes ")).append(r.get("rhymes").getAsInt()).append(", flow ").append(r.get("flow").getAsInt())
                .append(RhymeClient.tr(", sens ", ", sense ")).append(r.get("sense").getAsInt()).append(r.get("punch").getAsInt() < 0 ? "" : ", punchline " + r.get("punch").getAsInt()).append(")\n");
            for (JsonElement t : r.getAsJsonArray("takes")) {
                JsonObject k = t.getAsJsonObject();
                int turn = k.get("turn").getAsInt();
                b.append("  [").append(k.get("total").getAsInt()).append("]\n");
                for (JsonElement l : k.getAsJsonArray("lines")) b.append("  ").append(l.getAsString()).append('\n');
                byte[] u = has(no, turn) ? clips.get(turn) : null;
                if (u == null || again) continue;
                byte[] pcm = convert(u, ULAW, PCM);
                try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(pcm), PCM, pcm.length / 2)) {
                    AudioSystem.write(in, AudioFileFormat.Type.WAVE, saved.resolve(turn + 1 + " " + ascii(names.get(i)) + ".wav").toFile());
                }
            }
            i++;
        }
        Files.writeString(saved.resolve("wynik.txt"), b);
    }
}
