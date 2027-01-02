package rymcraft.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import rymcraft.*;
import rymcraft.core.Words;

public class RhymeClient implements ClientModInitializer {
    private static final net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId LOCKED = new net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId(3000);
    static Settings settings;
    static Rules rules = new Rules();
    static boolean canEdit;
    /** Nick hosta, pusty na serwerze dedykowanym. */
    static String host = "";
    /** Co serwer mówi o jednym typie bloku. cdEnd = koniec cooldownu w czasie świata, więc pauza go nie skraca. */
    record Info(boolean open, int need, long cdEnd, boolean x2, boolean rematch, List<String> owners, String first) {
        int cooldown() { return (int) Math.max(0, (cdEnd - worldTime() + 19) / 20); }
    }
    /** Gracz w rankingu. top 1..3 = podium, 0 = reszta. */
    record Rank(String uuid, String name, int respect, int level, int top) {}
    static long worldTime() { var l = Minecraft.getInstance().level; return l == null ? 0 : l.getGameTime(); }
    static Map<String, Info> types = Map.of();
    static List<Rank> ranks = List.of();
    /** Statystyki, drzewko i najlepsze wersy z ostatniego pakietu "state". */
    static JsonObject profile;
    /** Ostatnia bitwa z wynikami i bitwa otwarta z historii (null = pokazuj ostatnią). */
    static JsonObject last, viewed;
    /** Strona historii oraz para czwórek do porównania z wynikiem moda. */
    static JsonObject history, pair, compared;
    static long lastAt;
    private static boolean welcomed;
    /** Jeden wątek na nagrywanie, żeby nic się nie nakładało. */
    static final ExecutorService VOICE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-voice"); t.setDaemon(true); return t; });
    /** Rozpoznawanie idzie osobno, żeby następna czwórka nie czekała z nagraniem, aż Whisper skończy poprzednią. */
    private static final ExecutorService STT = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-stt"); t.setDaemon(true); return t; });
    static void stt(Runnable r) { STT.execute(r); }
    /** Zapis plików i składanie dźwięku, poza wątkiem gry. */
    static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-io"); t.setDaemon(true); return t; });
    static volatile boolean ready;
    static volatile String error = "";
    static KeyMapping rap, menu, talk, split;

    @Override public void onInitializeClient() {
        settings = Settings.load();
        Ui.theme(settings.dark);
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("rymcraft", "main"));
        rap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.rap", InputConstants.KEY_R, cat));
        menu = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.settings", InputConstants.KEY_K, cat));
        talk = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.talk", InputConstants.KEY_V, cat));
        split = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.split", InputConstants.KEY_J, cat));
        PictureInPictureRendererRegistry.register(c -> new Ui.BigItemRenderer());

        ClientPlayNetworking.registerGlobalReceiver(Msg.TYPE, (m, ctx) -> receive(m.data()));
        ClientPlayNetworking.registerGlobalReceiver(Clip.TYPE, (c, ctx) -> Takes.receive(c));
        ClientPlayNetworking.registerGlobalReceiver(Voice.TYPE, (v, ctx) -> Talk.receive(v));
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> { BattleHud.clear(); Hud.clear(); welcomed = false; loadVoice(); });
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
            BattleHud.clear();
            Hud.clear();
            types = Map.of();
            ranks = List.of();
            profile = last = viewed = history = pair = compared = null;
            canEdit = false;
            Audio.stop();
            Talk.clear();
            Talk.update();
            Film.off();
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (rap.consumeClick()) send(Msg.of("rap"));
            while (split.consumeClick()) send(Msg.of("run", "op", "split", "name", ""));
            while (menu.consumeClick()) {
                if (last != null && System.nanoTime() - lastAt < 30_000_000_000L) { MenuScreen.tab = MenuScreen.BATTLES; viewed = null; } // prosto do świeżych wyników
                mc.gui.setScreen(new MenuScreen());
            }
            Talk.held = talk.isDown();
            while (talk.consumeClick()) if (!settings.pushToTalk && settings.voice == Talk.ALWAYS) Talk.muted ^= true;
            if (mc.player == null) return;
            if (mc.player.tickCount % 10 == 0) Talk.update();
            if (profile != null && !welcomed && mc.gui.screen() == null) { welcomed = true; NoticeScreen.maybe(mc); }
        });
        ScreenEvents.AFTER_INIT.register((mc, s, w, h) -> { if (s instanceof PauseScreen) ScreenEvents.afterExtract(s).register(AimHud::pause); ChestScreen.attach(s); });
        RhymeMod.clientLocked = st -> {
            BlockTypes.Type t = BlockTypes.of(st);
            return t != null && connected() && !open(t.id());
        };
        RhymeMod.clientNick = (p, c) -> nick(p.getUUID(), c);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("rymcraft", "aim"), AimHud::draw);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("rymcraft", "info"), Hud::draw);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("rymcraft", "battle"), BattleHud::draw);
    }

    /** Dokąd sięga panel moda u góry ekranu, żeby pasek bossa zmieścił się pod nim. */
    public static int panelBottom() { return Ui.shift; }
    static boolean open(String id) { Info i = types.get(id); return i != null && i.open; }
    static boolean connected() { return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(Msg.TYPE); }
    static void send(Msg m) { if (connected()) ClientPlayNetworking.send(m); }
    static void hello() { send(Msg.of(ready ? "ready" : "notready", "ui", settings.ui, "share", settings.shareTakes, "others", settings.others)); }
    static String tr(String pl, String en) { return settings.ui.equals("en") ? en : pl; }
    static boolean me(String uuid) { var p = Minecraft.getInstance().player; return p != null && p.getUUID().toString().equals(uuid); }

    /** Tytuł przed nickiem i TOP1-3 za nim, nad głową i na liście pod Tab. Złoto pierwszego miejsca pulsuje. */
    public static Component nick(UUID u, Component base) {
        for (Rank r : ranks) if (r.uuid.equals(u.toString())) {
            double k = 0.5 + 0.5 * Math.sin(System.nanoTime() / 3.5e8);
            int gold = 0xFF << 16 | (int) (0xA8 + 0x48 * k) << 8 | (int) (0x20 + 0x90 * k);
            return Ranks.nick(base, r.level, r.top, settings.ui, gold);
        }
        return base;
    }

    /** Wczytuje model (za pierwszym razem pobiera) i zgłasza serwerowi gotowość. */
    static void loadVoice() {
        ready = false;
        hello();
        STT.execute(() -> {
            try {
                Speech.prepare(FabricLoader.getInstance().getGameDir().resolve("rymcraft-models"), settings.model);
                error = "";
                ready = true;
                Minecraft.getInstance().execute(() -> hello());
            } catch (Throwable e) {
                RhymeMod.LOG.error("Model głosu", e);
                error = tr("Model głosu: ", "Voice model: ") + e.getMessage();
            }
        });
    }

    private static void receive(JsonObject o) {
        Minecraft mc = Minecraft.getInstance();
        switch (o.get("t").getAsString()) {
            case "state" -> {
                Map<String, Info> m = new HashMap<>();
                for (var e : o.getAsJsonObject("types").entrySet()) {
                    JsonObject x = e.getValue().getAsJsonObject();
                    m.put(e.getKey(), new Info(x.get("open").getAsBoolean(), x.get("need").getAsInt(), worldTime() + x.get("cd").getAsInt() * 20L, x.get("x2").getAsBoolean(), x.get("rematch").getAsBoolean(),
                        x.getAsJsonArray("owners").asList().stream().map(JsonElement::getAsString).toList(), x.get("first").getAsString()));
                }
                types = m;
                profile = o;
                ranks = o.getAsJsonArray("ranks").asList().stream().map(r -> Msg.GSON.fromJson(r, Rank.class)).toList();
                rules = Msg.GSON.fromJson(o.get("rules"), Rules.class);
                canEdit = o.get("edit").getAsBoolean();
                host = o.get("host").getAsString();
                MenuScreen.refresh();
            }
            case "vs" -> {
                BattleHud.show(o);
                if (mc.player != null && mc.gui.screen() instanceof MenuScreen && o.get("uuids").toString().contains(mc.player.getUUID().toString())) mc.gui.setScreen(null); // walczący nie może przegapić startu przez otwarte menu
            }
            case "perform" -> {
                BattleHud.show(o);
                boolean me = me(o.get("who").getAsString());
                Talk.rap(me);
                if (me) VOICE.execute(() -> perform(o));
                else POOL.execute(() -> Talk.listen(o, Audio.beat(o.get("beat").getAsInt(), o.get("seed").getAsLong(), o.get("bpm").getAsInt(), o.get("bars").getAsInt())));
            }
            case "mobrap" -> {
                BattleHud.show(o);
                POOL.execute(() -> Audio.play(Audio.beat(o.get("beat").getAsInt(), o.get("seed").getAsLong(), o.get("bpm").getAsInt(), o.getAsJsonArray("lines").size()), settings.beatVolume));
            }
            case "result" -> {
                last = o;
                Takes.save(o);
                MenuScreen.refresh();
                if (o.get("quiet").getAsBoolean()) return;
                viewed = null;
                lastAt = System.nanoTime();
                Audio.stop();
                BattleHud.show(o);
            }
            case "old" -> { viewed = o; MenuScreen.openBattle(); }
            case "history" -> { history = o; MenuScreen.refresh(); }
            case "pair" -> { pair = o; compared = null; MenuScreen.refresh(); }
            case "compared" -> { compared = o; MenuScreen.refresh(); }
            case "meet", "run", "note" -> Hud.receive(o);
            case "chest" -> ChestScreen.receive(o);
            case "bossend" -> { Audio.stop(); viewed = null; lastAt = System.nanoTime(); BattleHud.show(o); }
            case "toast" -> net.minecraft.client.gui.components.toasts.SystemToast.addOrUpdate(Minecraft.getInstance().gui.toastManager(), LOCKED, Component.literal(o.get("title").getAsString()), Component.literal(o.get("text").getAsString()));
            case "clear" -> { Audio.stop(); BattleHud.clear(); }
            default -> BattleHud.show(o);
        }
    }

    /** Nagranie: bit, mikrofon i głos na żywo dla słuchaczy. Tekst dosyłamy później. */
    private static void perform(JsonObject o) {
        int bpm = o.get("bpm").getAsInt(), bars = o.get("bars").getAsInt(), no = o.get("no").getAsInt(), turn = o.get("turn").getAsInt();
        float[] a = {};
        try {
            float[] beat = Audio.beat(o.get("beat").getAsInt(), o.get("seed").getAsLong(), bpm, bars);
            try {
                a = Audio.record(settings.mic, 240.0 / bpm * (bars + 1) + 0.7, () -> {
                    Audio.play(beat, settings.beatVolume);
                    double lag = Mixer.lag() + 0.01;
                    BattleHud.beatAt(lag);
                    return lag; // tyle później słychać bit, więc tyle obcinamy z początku nagrania
                }, (at, f) -> Talk.verse(no, at, f));
                BattleHud.transcribing();
            } finally { // następny może zaczynać, tekst doślemy, gdy Whisper skończy
                Talk.rap(false);
                Minecraft.getInstance().execute(() -> send(Msg.of("recorded", "no", no, "turn", turn)));
            }
            float[] mine = a;
            POOL.execute(() -> Takes.mine(no, turn, mine));
            error = "";
        } catch (Throwable e) {
            RhymeMod.LOG.error("Nagranie", e);
            error = String.valueOf(e.getMessage());
        }
        float[] take = a;
        STT.execute(() -> recognize(o, Audio.speech(take)));
    }

    private static void recognize(JsonObject o, float[] a) {
        String text = "", hint = o.get("hint").getAsString(), lang = o.get("lang").getAsString(), word = o.get("word").getAsString(), b = word.isEmpty() ? o.get("block").getAsString() : word;
        double[] onsets = {};
        List<Object[]> words = List.of();
        try {
            int from = (int) ((240.0 / o.get("bpm").getAsInt() - 0.3) * Audio.RATE);
            if (a.length > from) {
                a = Arrays.copyOfRange(a, from, a.length);
                onsets = Arrays.stream(Audio.onsets(a)).map(t -> t - 0.3).toArray();
                if (onsets.length >= 4) {
                    String prompt = (lang.equals("en") ? "Freestyle rap in Minecraft about the block: " : "Freestyle rap w Minecrafcie o blok: ") + b + (hint.isEmpty() ? "." : ", " + hint + "."); // podpowiedź, jakich słów się spodziewać
                    text = Words.tidy(Speech.transcribe(a, lang, prompt), lang, b, hint);
                    words = Speech.parts.stream().map(x -> new Object[]{Math.round(((double) x[0] - 0.3) * 100) / 100.0, Math.round(((double) x[1] - 0.3) * 100) / 100.0, x[2]}).toList();
                }
            }
        } catch (Throwable e) {
            RhymeMod.LOG.error("Rozpoznawanie", e);
            error = String.valueOf(e.getMessage());
        }
        Msg m = Msg.of("take", "no", o.get("no").getAsInt(), "turn", o.get("turn").getAsInt(), "text", text, "onsets", onsets, "words", words);
        Minecraft.getInstance().execute(() -> send(m));
    }
}
