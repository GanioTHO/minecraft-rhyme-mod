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
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.resources.Identifier;
import rymcraft.*;

public class RhymeClient implements ClientModInitializer {
    static Settings settings;
    static Rules rules = new Rules();
    static boolean canEdit;
    /** Nick hosta, pusty na serwerze dedykowanym. */
    static String host = "";
    /** Co serwer mówi o jednym typie bloku. cdEnd = koniec cooldownu w czasie świata, więc pauza go nie skraca. */
    record Info(boolean open, int need, long cdEnd, boolean x2, boolean rematch, List<String> owners) {
        int cooldown() { return (int) Math.max(0, (cdEnd - worldTime() + 19) / 20); }
    }
    static long worldTime() { var l = Minecraft.getInstance().level; return l == null ? 0 : l.getGameTime(); }
    static Map<String, Info> types = Map.of();
    /** Statystyki i najlepsze wersy z ostatniego pakietu "state". */
    static JsonObject profile;
    /** Ostatnia bitwa z wynikami, do zakładki Bitwy. */
    static JsonObject last;
    static long lastAt;
    /** Jeden wątek na mikrofon i Whispera, żeby nic się nie nakładało. */
    static final ExecutorService VOICE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-voice"); t.setDaemon(true); return t; });
    /** Zapis plików i składanie dźwięku, poza wątkiem gry. */
    static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-io"); t.setDaemon(true); return t; });
    static volatile boolean ready;
    static volatile String error = "";

    @Override public void onInitializeClient() {
        settings = Settings.load();
        Ui.theme(settings.dark);
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("rymcraft", "main"));
        KeyMapping rap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.rap", InputConstants.KEY_R, cat));
        KeyMapping cfg = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.settings", InputConstants.KEY_K, cat));

        ClientPlayNetworking.registerGlobalReceiver(Msg.TYPE, (m, ctx) -> receive(m.data()));
        ClientPlayNetworking.registerGlobalReceiver(Clip.TYPE, (c, ctx) -> Takes.receive(c));
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> { BattleHud.clear(); loadVoice(); });
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> { BattleHud.clear(); types = Map.of(); profile = last = null; canEdit = false; Audio.stop(); });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (rap.consumeClick()) send(Msg.of("rap"));
            while (cfg.consumeClick()) {
                if (last != null && System.nanoTime() - lastAt < 30_000_000_000L) MenuScreen.tab = MenuScreen.BATTLES; // prosto do świeżych wyników
                mc.gui.setScreen(new MenuScreen());
            }
        });
        ScreenEvents.AFTER_INIT.register((mc, s, w, h) -> { if (s instanceof PauseScreen) ScreenEvents.afterExtract(s).register(AimHud::pause); });
        RhymeMod.clientLocked = st -> {
            BlockTypes.Type t = BlockTypes.of(st);
            return t != null && connected() && !open(t.id());
        };
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("rymcraft", "aim"), AimHud::draw);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("rymcraft", "battle"), BattleHud::draw);
    }

    static boolean open(String id) { Info i = types.get(id); return i != null && i.open; }
    static boolean connected() { return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(Msg.TYPE); }
    static void send(Msg m) { if (connected()) ClientPlayNetworking.send(m); }
    static void hello() { send(Msg.of(ready ? "ready" : "notready", "lang", settings.lang, "ui", settings.ui)); }
    static String tr(String pl, String en) { return settings.ui.equals("en") ? en : pl; }

    /** Wczytuje model (za pierwszym razem pobiera) i zgłasza serwerowi gotowość. */
    static void loadVoice() {
        ready = false;
        send(Msg.of("notready", "ui", settings.ui));
        VOICE.execute(() -> {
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
        switch (o.get("t").getAsString()) {
            case "state" -> {
                Map<String, Info> m = new HashMap<>();
                for (var e : o.getAsJsonObject("types").entrySet()) {
                    JsonObject x = e.getValue().getAsJsonObject();
                    m.put(e.getKey(), new Info(x.get("open").getAsBoolean(), x.get("need").getAsInt(), worldTime() + x.get("cd").getAsInt() * 20L, x.get("x2").getAsBoolean(), x.get("rematch").getAsBoolean(),
                        x.getAsJsonArray("owners").asList().stream().map(JsonElement::getAsString).toList()));
                }
                types = m;
                profile = o;
                rules = Msg.GSON.fromJson(o.get("rules"), Rules.class);
                canEdit = o.get("edit").getAsBoolean();
                host = o.get("host").getAsString();
                MenuScreen.refresh();
            }
            case "vs" -> {
                BattleHud.show(o);
                Minecraft mc = Minecraft.getInstance(); // walczący nie może przegapić startu przez otwarte menu
                if (mc.player != null && mc.gui.screen() instanceof MenuScreen && o.get("uuids").toString().contains(mc.player.getUUID().toString())) mc.gui.setScreen(null);
            }
            case "perform" -> {
                BattleHud.show(o);
                Minecraft mc = Minecraft.getInstance();
                boolean me = mc.player != null && o.get("who").getAsString().equals(mc.player.getUUID().toString());
                if (me) VOICE.execute(() -> perform(o));
                else POOL.execute(() -> Audio.play(Audio.beat(o.get("beat").getAsInt(), o.get("seed").getAsLong(), o.get("bpm").getAsInt(), o.get("bars").getAsInt()), settings.beatVolume));
            }
            case "result" -> {
                last = o;
                Takes.save(o);
                MenuScreen.refresh();
                if (o.get("quiet").getAsBoolean()) return;
                lastAt = System.nanoTime();
                Audio.stop();
                BattleHud.show(o);
            }
            case "clear" -> { Audio.stop(); BattleHud.clear(); }
            default -> BattleHud.show(o);
        }
    }

    private static void perform(JsonObject o) {
        int bpm = o.get("bpm").getAsInt(), bars = o.get("bars").getAsInt(), no = o.get("no").getAsInt(), turn = o.get("turn").getAsInt();
        String text = "", hint = o.get("hint").getAsString();
        double[] onsets = {};
        try {
            double bar = 240.0 / bpm;
            float[] beat = Audio.beat(o.get("beat").getAsInt(), o.get("seed").getAsLong(), bpm, bars);
            float[] a;
            try {
                a = Audio.record(settings.mic, bar * (bars + 1) + 0.7, () -> {
                    BattleHud.beatStarted();
                    Audio.play(beat, settings.beatVolume);
                });
                BattleHud.transcribing();
            } finally { // następny może zaczynać, tekst doślemy, gdy Whisper skończy
                Minecraft.getInstance().execute(() -> send(Msg.of("recorded", "no", no, "turn", turn)));
            }
            Takes.mine(no, turn, a);
            int from = (int) ((bar - 0.3) * Audio.RATE);
            if (a.length > from) {
                a = Arrays.copyOfRange(a, from, a.length);
                onsets = Arrays.stream(Audio.onsets(a)).map(t -> t - 0.3).toArray();
                if (onsets.length >= 4) text = Speech.transcribe(a, settings.lang, (settings.lang.equals("en") ? "A rap about Minecraft, " : "Rap o Minecrafcie, ") + o.get("word").getAsString() + (hint.isEmpty() ? "." : ", " + hint + "."));
            }
            error = "";
        } catch (Throwable e) {
            RhymeMod.LOG.error("Nagranie", e);
            error = String.valueOf(e.getMessage());
        }
        Msg m = Msg.of("take", "no", no, "turn", turn, "text", text, "onsets", onsets);
        Minecraft.getInstance().execute(() -> send(m));
    }
}
