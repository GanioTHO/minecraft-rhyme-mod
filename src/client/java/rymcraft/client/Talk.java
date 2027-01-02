package rymcraft.client;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rymcraft.Voice;
import static rymcraft.client.RhymeClient.*;

/** Głos w grze. W bitwie głos nawijającego wchodzi u słuchacza dokładnie w swoje miejsce bitu: bit po prostu rusza u niego chwilę później. Poza bitwą to zwykła rozmowa z bliska. */
final class Talk {
    static final int OFF = 0, BATTLES = 1, ALWAYS = 2;
    /** Zapas na nierówne łącze, w sekundach. */
    private static final double BUFFER = 0.12;
    private static final UUID NOBODY = new UUID(0, 0);
    static volatile boolean muted, held;
    static volatile long spoke; // kiedy ostatnio wysłaliśmy rozmowę
    private static volatile boolean rapping;
    private static boolean open;

    private static boolean can() { return rules.voice && settings.voice != OFF && Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(Voice.TYPE); }

    // ---- wysyłanie ----

    private static int seq, quiet = 99, verse = -1;
    private static final Opus.Enc talk = new Opus.Enc(40_000);
    private static Opus.Enc rap;
    private static final Mic.Tap chat = f -> {
        if (rapping || !can() || settings.voice != ALWAYS) return;
        float peak = 0;
        for (float v : f) peak = Math.max(peak, Math.abs(v));
        if (settings.pushToTalk ? !held : muted) { quiet = 99; return; }
        quiet = settings.pushToTalk || peak > settings.gate / 1000f ? 0 : quiet + 1;
        if (quiet > 20) return; // 0,4 s ciszy kończy wypowiedź
        spoke = System.nanoTime();
        ClientPlayNetworking.send(new Voice(NOBODY, 0, seq++, talk.frame(f, 0, 1)));
    };

    /** Włącza albo puszcza mikrofon zależnie od ustawień; wołane co pół sekundy i po zmianie ustawień. */
    static synchronized void update() {
        boolean want = can() && settings.voice == ALWAYS;
        if (want && open && !Mic.alive()) open = false;
        if (want == open) return;
        open = want;
        if (!want) { Mic.stop(chat); return; }
        VOICE.execute(() -> { try { Mic.listen(settings.mic, chat); } catch (Exception e) { error = String.valueOf(e.getMessage()); settings.voice = BATTLES; } });
    }
    static synchronized void restart() { Mic.stop(chat); open = false; update(); }

    static void rap(boolean on) { rapping = on; }
    /** Ramka nawijki; at = próbka od startu bitu, tak jak słyszał go nawijający. */
    static void verse(int battle, int at, float[] f) {
        if (at < 0 || !can()) return;
        if (rap == null || at < verse) rap = new Opus.Enc(64_000); // nowa czwórka, nowy strumień
        verse = at;
        ClientPlayNetworking.send(new Voice(NOBODY, battle, at - rap.late, rap.frame(f, 0, 1.3f)));
    }

    // ---- odbieranie ----

    static void receive(Voice v) {
        if (settings.voice == OFF) return;
        Live l = live;
        if (v.battle() != 0) { if (l != null && l.no == v.battle()) l.put(v.at(), v.audio()); return; }
        if (settings.voice != ALWAYS) return;
        speakers.computeIfAbsent(v.who(), Speaker::new).put(v.audio());
    }

    /** Kto teraz mówi, do ikonek na ekranie. */
    static List<String> talking() {
        List<String> r = new ArrayList<>();
        var c = Minecraft.getInstance().getConnection();
        if (c != null) for (Speaker s : speakers.values()) if (System.nanoTime() - s.last < 300_000_000L && c.getPlayerInfo(s.who) != null) r.add(c.getPlayerInfo(s.who).getProfile().name());
        return r;
    }

    /** Głośność lewo i prawo zależnie od miejsca mówiącego. */
    private static float[] place(UUID who) {
        Minecraft mc = Minecraft.getInstance();
        Player me = mc.player, p = mc.level == null ? null : mc.level.getPlayerByUUID(who);
        if (me == null || p == null || p == me) return new float[]{0.25f, 0.25f};
        Vec3 d = p.position().subtract(me.position());
        double far = d.length(), v = Math.pow(Math.clamp(1 - far / rules.range, 0, 1), 1.5), a = Math.toRadians(me.getYRot());
        double side = far < 1 ? 0 : (-d.x * Math.cos(a) - d.z * Math.sin(a)) / far; // + = po prawej
        return new float[]{(float) (v * (1 - 0.6 * Math.max(0, side))), (float) (v * (1 - 0.6 * Math.max(0, -side)))};
    }

    private static final Map<UUID, Speaker> speakers = new ConcurrentHashMap<>();

    /** Jeden rozmówca: mała kolejka ramek, która wygładza nierówne łącze. */
    private static final class Speaker implements Mixer.Source {
        final UUID who;
        private final ArrayDeque<float[]> q = new ArrayDeque<>();
        private final Opus.Dec dec = new Opus.Dec();
        private float[] cur;
        private int k;
        private double at;
        private float a, b, c, d;
        private boolean playing;
        volatile long last;
        Speaker(UUID who) { this.who = who; }
        synchronized void put(byte[] f) {
            last = System.nanoTime();
            q.add(dec.frame(f));
            while (q.size() > 12) q.poll(); // zaległości nadganiamy, zamiast mówić z opóźnieniem
            if (!Mixer.has(this)) Mixer.play(this);
        }
        @Override public synchronized boolean add(float[] l, float[] r, int n) {
            if (!playing) { if (q.size() < 3) return System.nanoTime() - last < 2_000_000_000L; playing = true; }
            float[] g = place(who);
            float v = settings.voiceVolume;
            for (int i = 0; i < n; i++) {
                for (; at >= 1; at--) {
                    if (cur == null || k >= cur.length) { cur = q.poll(); k = 0; }
                    if (cur == null) { playing = false; a = b = c = d = 0; return true; }
                    a = b;
                    b = c;
                    c = d;
                    d = cur[k++];
                }
                float s = Resample.between(a, b, c, d, (float) at) * v;
                l[i] += s * g[0];
                r[i] += s * g[1];
                at += (double) Opus.RATE / Mixer.RATE;
            }
            return true;
        }
    }

    private static volatile Live live;

    /** Cudza czwórka na żywo: bit i głos z jednego licznika. Czeka na pierwszy głos, a jak go nie ma, gra sam bit. */
    static final class Live implements Mixer.Source {
        final int no;
        private final float[] beat, voice;
        private final UUID who;
        private final boolean mine;
        private final long born = System.nanoTime();
        private volatile boolean going;
        private long pos; // próbki 44,1 kHz od startu bitu, na początku ujemne
        private int late;
        private final Opus.Dec dec = new Opus.Dec();
        Live(JsonObject o, float[] beat) {
            no = o.get("no").getAsInt();
            this.beat = beat;
            voice = new float[(int) ((long) beat.length * Opus.RATE / Mixer.RATE) + Opus.RATE];
            who = UUID.fromString(o.get("who").getAsString());
            mine = o.get("in").getAsBoolean();
        }
        synchronized void put(int at, byte[] b) {
            float[] f = dec.frame(b);
            int cut = Math.max(0, -at); // koder spóźnia dźwięk, więc pierwsza ramka zaczyna się przed bitem
            if (at + f.length > voice.length || cut >= f.length) return;
            System.arraycopy(f, cut, voice, at + cut, f.length - cut);
            if (!going) go((long) ((at / (double) Opus.RATE - BUFFER) * Mixer.RATE));
            else if (at * (double) Mixer.RATE / Opus.RATE < pos && ++late == 8) { late = 0; pos -= Mixer.RATE / 25; } // stale za późno: dokładamy 40 ms zapasu
        }
        private void go(long from) { pos = from; going = true; BattleHud.beatAt(-from / (double) Mixer.RATE + Mixer.lag()); }
        @Override public synchronized boolean add(float[] l, float[] r, int n) {
            if (live != this) return false;
            if (!going) { if (System.nanoTime() - born < 1_500_000_000L) return true; go(0); }
            float[] g = mine ? new float[]{1, 1} : place(who);
            float bv = settings.beatVolume, v = settings.voice == OFF ? 0 : settings.voiceVolume;
            for (int i = 0; i < n; i++, pos++) {
                if (pos < 0) continue;
                if (pos >= beat.length) return false;
                double t = pos * (double) Opus.RATE / Mixer.RATE;
                int k = (int) t;
                float s = k > 0 && k + 2 < voice.length ? Resample.between(voice[k - 1], voice[k], voice[k + 1], voice[k + 2], (float) (t - k)) * v : 0;
                l[i] += (beat[(int) pos] * bv + s) * g[0];
                r[i] += (beat[(int) pos] * bv + s) * g[1];
            }
            return true;
        }
    }

    static void listen(JsonObject o, float[] beat) { Audio.stop(); Live l = new Live(o, beat); live = l; Mixer.play(l); }
    static void hush() { live = null; }
    static void clear() { hush(); speakers.clear(); }
}
