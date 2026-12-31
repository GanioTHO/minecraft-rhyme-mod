package rymcraft.client;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rymcraft.*;
import static rymcraft.client.RhymeClient.*;

/** Lewa kolumna: zasady serwera (na żywo, tylko host/op). Prawa: mikrofon i głos gracza. */
public class SettingsScreen extends Screen {
    private final Rules edit = Msg.GSON.fromJson(Msg.GSON.toJson(rules), Rules.class);
    private boolean dirty;
    private int idle;
    private static volatile String test = "";
    private static volatile boolean testing;

    public SettingsScreen() { super(Component.literal("Minecraft Rhyme Mod")); }

    @Override protected void init() {
        int w = Math.min(150, width / 2 - 10), l = width / 2 - w - 4, r = width / 2 + 4, y = 36, h = 19;
        String[] tier = {tr("łatwe", "easy"), tr("średnie", "medium"), tr("trudne", "hard"), tr("hardkor", "hardcore")};
        for (int i = 0; i < 4; i++) {
            int k = i;
            slider(l, y + i * h, w, 0, 100, 1, edit.threshold[k], v -> tr("Próg ", "Target ") + tier[k] + ": " + v, v -> edit.threshold[k] = v);
            slider(l, y + (i + 4) * h, w, 0, 600, 10, edit.cooldown[k], v -> "Cooldown " + tier[k] + ": " + v / 60 + ":" + String.format("%02d", v % 60), v -> edit.cooldown[k] = v);
        }
        slider(l, y + 8 * h, w, 60, 140, 1, edit.bpm, v -> tr("Tempo bitu: ", "Beat tempo: ") + v + " BPM", v -> edit.bpm = v);
        slider(l, y + 9 * h, w, 5, 60, 1, edit.contestSeconds, v -> tr("Czas na kontestowanie: ", "Time to contest: ") + v + " s", v -> edit.contestSeconds = v);

        button(r, y, w, () -> "Mic: " + (settings.mic.isEmpty() ? tr("domyślny", "default") : settings.mic), () -> {
            List<String> m = Audio.microphones();
            settings.mic = m.get((m.indexOf(settings.mic) + 1) % m.size());
        });
        button(r, y + h, w, () -> tr("Język rapu: polski", "Rap language: English"), () -> {
            settings.lang = settings.lang.equals("pl") ? "en" : "pl";
            if (ready) send(Msg.of("ready", "lang", settings.lang));
            settings.save();
            rebuildWidgets();
        });
        button(r, y + 2 * h, w, () -> tr("Model: ", "Model: ") + switch (settings.model) {
            case "base-q5_1" -> tr("szybki (60 MB)", "fast (60 MB)");
            case "small-q5_1" -> tr("normalny (190 MB)", "normal (190 MB)");
            default -> tr("dokładny (570 MB)", "accurate (570 MB)");
        }, () -> settings.model = Settings.MODELS[(List.of(Settings.MODELS).indexOf(settings.model) + 1) % Settings.MODELS.length]);
        slider(r, y + 3 * h, w, 0, 100, 1, Math.round(settings.beatVolume * 100), v -> tr("Głośność bitu: ", "Beat volume: ") + v + "%", v -> settings.beatVolume = v / 100f);
        button(r, y + 4 * h, w, () -> tr("Test mikrofonu (4 s)", "Test microphone (4 s)"), this::micTest);
        addRenderableWidget(Button.builder(Component.literal(tr("Gotowe", "Done")), b -> onClose()).bounds(r, y + 9 * h, w, 18).build());
    }

    private void micTest() {
        if (testing) return;
        if (!ready) { test = tr("Model głosu jeszcze się ładuje.", "The voice model is still loading."); return; }
        testing = true;
        test = tr("Mów teraz...", "Speak now...");
        VOICE.execute(() -> {
            try {
                float[] a = Audio.record(settings.mic, 4, () -> {});
                test = tr("Rozpoznaję...", "Transcribing...");
                String s = Audio.onsets(a).length < 2 ? "" : Speech.transcribe(a, settings.lang, "");
                test = s.isEmpty() ? tr("Nic nie słyszę. Sprawdź mikrofon.", "I can't hear anything. Check the microphone.") : tr("Słyszę: ", "Heard: ") + s;
            } catch (Throwable e) { test = String.valueOf(e.getMessage()); }
            testing = false;
        });
    }

    private void slider(int x, int y, int w, int min, int max, int step, int val, IntFunction<String> label, IntConsumer set) {
        boolean server = x < width / 2;
        AbstractSliderButton s = new AbstractSliderButton(x, y, w, 18, Component.literal(label.apply(val)), (double) (val - min) / (max - min)) {
            private int v() { return min + (int) Math.round(value * (max - min) / step) * step; }
            @Override protected void updateMessage() { setMessage(Component.literal(label.apply(v()))); }
            @Override protected void applyValue() { set.accept(v()); if (server) dirty = true; }
        };
        s.active = !server || canEdit;
        addRenderableWidget(s);
    }

    private void button(int x, int y, int w, Supplier<String> label, Runnable click) {
        addRenderableWidget(Button.builder(Component.literal(label.get()), b -> { click.run(); b.setMessage(Component.literal(label.get())); }).bounds(x, y, w, 18).build());
    }

    @Override public void tick() {
        if (dirty && ++idle >= 4) { dirty = false; idle = 0; send(Msg.of("rules", "rules", edit)); }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        g.centeredText(font, title, width / 2, 8, 0xFFFFC83D);
        g.text(font, canEdit ? tr("Zasady (działają od razu)", "Rules (apply instantly)") : tr("Zasady (zmienia host)", "Rules (host only)"), width / 2 - Math.min(150, width / 2 - 10) - 4, 24, 0xFFAAAAAA);
        g.text(font, tr("Twój głos", "Your voice"), width / 2 + 4, 24, 0xFFAAAAAA);
        int x = width / 2 + 4, w = Math.min(150, width / 2 - 10);
        g.fill(x, 135, x + w, 139, 0xFF44444A);
        g.fill(x, 135, x + (int) (w * Math.min(1, Audio.level * 1.5)), 139, 0xFF55FF55);
        g.textWithWordWrap(font, Component.literal(!Speech.status.isEmpty() ? Speech.status : test), x, 144, w, 0xFFFFFFFF);
    }

    @Override public void removed() {
        if (dirty) send(Msg.of("rules", "rules", edit));
        settings.save();
        if (!settings.model.equals(loadedModel)) { loadedModel = settings.model; loadVoice(); }
    }
    private static String loadedModel = settings.model;

    @Override public boolean isPauseScreen() { return false; }
}
