package rymcraft.client;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.sound.sampled.*;
import rymcraft.Clip;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import rymcraft.*;

/** Nagrania z bitew: odsłuch w menu i własna kopia gracza w rymcraft-nawijki (dźwięk, wynik.txt i wynik.json). Wspólną historię trzyma serwer. */
final class Takes {
    static final Path DIR = FabricLoader.getInstance().getGameDir().resolve("rymcraft-nawijki");
    private static final AudioFormat PCM = new AudioFormat(Audio.RATE, 16, 1, true, false), ULAW = new AudioFormat(AudioFormat.Encoding.ULAW, Audio.RATE, 8, 1, 1, Audio.RATE, false);
    /** Ostatnio słyszane czwórki, po "bitwa/czwórka". */
    private static final Map<String, byte[]> clips = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 24; }
    });
    private static int savedNo = -1;
    private static Path saved;
    /** Na którą czwórkę czekamy z serwera i na jakim bicie ją puścić. */
    private static String wanted = "";
    private static JsonObject wantedBeat;

    private static String key(int no, int turn) { return no + "/" + turn; }

    /** Własne nagranie, od początku odliczania. Serwer trzyma je w historii, jeśli nawijki są udostępniane. */
    static void mine(int no, int turn, float[] a) {
        float peak = 0.02f;
        for (float v : a) peak = Math.max(peak, Math.abs(v));
        byte[] u = Ulaw.encode(a, 0.9f / peak);
        clips.put(key(no, turn), u);
        if ((RhymeClient.rules.shareAll || RhymeClient.settings.shareTakes) && u.length <= Clip.MAX) Minecraft.getInstance().execute(() -> { if (ClientPlayNetworking.canSend(Clip.TYPE)) ClientPlayNetworking.send(new Clip(no, turn, u)); });
    }

    static void receive(Clip c) {
        clips.put(key(c.battle(), c.turn()), c.audio());
        if (key(c.battle(), c.turn()).equals(wanted)) play(c.audio(), wantedBeat);
    }

    /** Puszcza czwórkę z bitem pod spodem, tak jak brzmiała w bitwie. Gdy nie ma jej u gracza, prosi serwer. beat = obiekt z polami beat, seed, bpm, bars. */
    static void listen(int no, int turn, JsonObject beat) {
        wanted = key(no, turn);
        wantedBeat = beat;
        byte[] u = clips.get(wanted);
        if (u != null) play(u, beat); else RhymeClient.send(Msg.of("listen", "no", no, "turn", turn));
    }
    /** Czy właśnie gra ta czwórka. */
    static boolean playing(int no, int turn) { return Audio.isPlaying() && key(no, turn).equals(wanted); }

    private static void play(byte[] u, JsonObject b) {
        RhymeClient.POOL.execute(() -> {
            byte[] pcm = convert(u, ULAW, PCM);
            float[] m = Audio.beat(b.get("beat").getAsInt(), b.get("seed").getAsLong(), b.get("bpm").getAsInt(), b.get("bars").getAsInt()).clone();
            for (int i = 0; i < m.length; i++) {
                double p = i * (double) Audio.RATE / 44100;
                int k = (int) p;
                float x = at(pcm, k), y = at(pcm, k + 1);
                m[i] = m[i] * 0.55f * RhymeClient.settings.beatVolume + (float) (x + (y - x) * (p - k)) * 0.7f;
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
                .append(r.get("sense").getAsInt() < 0 ? "" : RhymeClient.tr(", sens ", ", sense ") + r.get("sense").getAsInt()).append(r.get("punch").getAsInt() < 0 ? "" : ", punchline " + r.get("punch").getAsInt()).append(")\n");
            for (JsonElement t : r.getAsJsonArray("takes")) {
                JsonObject k = t.getAsJsonObject();
                int turn = k.get("turn").getAsInt();
                b.append("  [").append(k.get("total").getAsInt()).append("]\n");
                for (JsonElement l : k.getAsJsonArray("lines")) b.append("  ").append(l.getAsString()).append('\n');
                byte[] u = clips.get(key(no, turn));
                if (u == null || again) continue;
                byte[] pcm = convert(u, ULAW, PCM);
                try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(pcm), PCM, pcm.length / 2)) {
                    AudioSystem.write(in, AudioFileFormat.Type.WAVE, saved.resolve(turn + 1 + " " + ascii(names.get(i)) + ".wav").toFile());
                }
            }
            i++;
        }
        Files.writeString(saved.resolve("wynik.txt"), b);
        Files.writeString(saved.resolve("wynik.json"), new GsonBuilder().setPrettyPrinting().create().toJson(o)); // czasy sylab i słów, do strojenia oceny
    }
}
