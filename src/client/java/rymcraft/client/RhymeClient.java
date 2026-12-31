package rymcraft.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.resources.Identifier;
import rymcraft.*;

public class RhymeClient implements ClientModInitializer {
    static Settings settings;
    static Rules rules = new Rules();
    static boolean canEdit;
    static Set<String> unlocked = Set.of();
    /** Jeden wątek na mikrofon i Whispera, żeby nic się nie nakładało. */
    static final ExecutorService VOICE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-voice"); t.setDaemon(true); return t; });
    static volatile boolean ready;
    static volatile String error = "";

    @Override public void onInitializeClient() {
        settings = Settings.load();
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("rymcraft", "main"));
        KeyMapping rap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.rap", InputConstants.KEY_R, cat));
        KeyMapping cfg = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rymcraft.settings", InputConstants.KEY_K, cat));

        ClientPlayNetworking.registerGlobalReceiver(Msg.TYPE, (m, ctx) -> receive(m.data()));
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> { BattleHud.clear(); loadVoice(); });
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> { BattleHud.clear(); unlocked = Set.of(); canEdit = false; });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (rap.consumeClick()) send(Msg.of("rap"));
            while (cfg.consumeClick()) mc.gui.setScreen(new SettingsScreen());
        });
        RhymeMod.clientLocked = st -> {
            BlockTypes.Type t = BlockTypes.of(st);
            return t != null && connected() && !unlocked.contains(t.id());
        };
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("rymcraft", "battle"), BattleHud::draw);
    }

    static boolean connected() { return Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(Msg.TYPE); }
    static void send(Msg m) { if (connected()) ClientPlayNetworking.send(m); }
    static String tr(String pl, String en) { return settings.lang.equals("en") ? en : pl; }

    /** Wczytuje model (za pierwszym razem pobiera) i zgłasza serwerowi gotowość. */
    static void loadVoice() {
        ready = false;
        send(Msg.of("notready"));
        VOICE.execute(() -> {
            try {
                Speech.prepare(FabricLoader.getInstance().getGameDir().resolve("rymcraft-models"), settings.model);
                error = "";
                ready = true;
                Minecraft.getInstance().execute(() -> send(Msg.of("ready", "lang", settings.lang)));
            } catch (Throwable e) {
                RhymeMod.LOG.error("Model głosu", e);
                error = tr("Model głosu: ", "Voice model: ") + e.getMessage();
            }
        });
    }

    private static void receive(JsonObject o) {
        switch (o.get("t").getAsString()) {
            case "state" -> {
                Set<String> u = new HashSet<>();
                o.getAsJsonArray("unlocked").forEach(e -> u.add(e.getAsString()));
                unlocked = u;
                rules = Msg.GSON.fromJson(o.get("rules"), Rules.class);
                canEdit = o.get("edit").getAsBoolean();
            }
            case "perform" -> {
                BattleHud.show(o);
                Minecraft mc = Minecraft.getInstance();
                boolean me = mc.player != null && o.get("who").getAsString().equals(mc.player.getUUID().toString());
                int bpm = o.get("bpm").getAsInt(), bars = o.get("bars").getAsInt();
                if (me) VOICE.execute(() -> perform(bpm, bars, o.get("block").getAsString()));
                else Audio.playBeat(bpm, bars, settings.beatVolume);
            }
            default -> BattleHud.show(o);
        }
    }

    private static void perform(int bpm, int bars, String block) {
        String text = "";
        double[] onsets = {};
        try {
            double bar = 240.0 / bpm;
            float[] a = Audio.record(settings.mic, bar * (bars + 1) + 0.7, () -> {
                BattleHud.beatStarted();
                Audio.playBeat(bpm, bars, settings.beatVolume);
            });
            BattleHud.transcribing();
            int from = (int) ((bar - 0.3) * Audio.RATE);
            if (a.length > from) {
                a = Arrays.copyOfRange(a, from, a.length);
                onsets = Arrays.stream(Audio.onsets(a)).map(t -> t - 0.3).toArray();
                if (onsets.length >= 4) text = Speech.transcribe(a, settings.lang, tr("Rap o Minecrafcie, ", "A rap about Minecraft, ") + block + ".");
            }
            error = "";
        } catch (Throwable e) {
            RhymeMod.LOG.error("Nagranie", e);
            error = e.getMessage();
        }
        Msg m = Msg.of("take", "text", text, "onsets", onsets);
        Minecraft.getInstance().execute(() -> send(m));
    }
}
