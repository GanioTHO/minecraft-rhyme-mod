package rymcraft.client;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import rymcraft.*;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** Lewa kolumna: zasady serwera (na żywo, tylko host/op). Prawa: mikrofon i głos gracza. */
public class SettingsScreen extends Screen {
    private final Rules edit = Msg.GSON.fromJson(Msg.GSON.toJson(rules), Rules.class);
    private boolean dirty;
    private int idle;
    private static volatile String test = "";
    private static volatile boolean testing;

    public SettingsScreen() { super(Component.literal("Minecraft Rhyme Mod")); }

    private int left, right, colW, top;

    @Override protected void init() {
        colW = Math.min(180, width / 2 - 14);
        left = width / 2 - colW - 6;
        right = width / 2 + 6;
        top = Math.max(26, height / 2 - 98);
        int in = colW - 16, l = left + 8, r = right + 8, y = top + 30, h = 17;
        String[] tier = {tr("łatwe", "easy"), tr("średnie", "medium"), tr("trudne", "hard"), tr("hardkor", "hardcore")};
        int half = (in - 4) / 2;
        for (int i = 0; i < 4; i++) { // wiersz na poziom trudności: próg i cooldown obok siebie
            int k = i, ry = y + 10 + i * 27;
            slider(l, ry, half, TIER[i], 0, 100, 1, edit.threshold[k], v -> tr("próg ", "need ") + v, v -> edit.threshold[k] = v, true);
            slider(l + half + 4, ry, half, TIER[i], 0, 600, 10, edit.cooldown[k], v -> "cooldown " + v / 60 + ":" + String.format("%02d", v % 60), v -> edit.cooldown[k] = v, true);
        }
        slider(l, y + 118, in, GOLD, 60, 140, 1, edit.bpm, v -> tr("Tempo bitu: ", "Beat tempo: ") + v + " BPM", v -> edit.bpm = v, true);
        slider(l, y + 118 + h, in, GOLD, 5, 60, 1, edit.contestSeconds, v -> tr("Czas na wejście: ", "Time to join: ") + v + " s", v -> edit.contestSeconds = v, true);

        button(r, y, in, () -> settings.mic.isEmpty() ? tr("Mikrofon: domyślny", "Microphone: default") : settings.mic, () -> {
            List<String> m = Audio.microphones();
            settings.mic = m.get((m.indexOf(settings.mic) + 1) % m.size());
        });
        button(r, y + h + 2, in, () -> tr("Język rapu: polski", "Rap language: English"), () -> {
            settings.lang = settings.lang.equals("pl") ? "en" : "pl";
            if (ready) send(Msg.of("ready", "lang", settings.lang));
            settings.save();
            rebuildWidgets();
        });
        button(r, y + 2 * (h + 2), in, () -> tr("Model głosu: ", "Voice model: ") + switch (settings.model) {
            case "base-q5_1" -> tr("szybki, 60 MB", "fast, 60 MB");
            case "small-q5_1" -> tr("normalny, 190 MB", "normal, 190 MB");
            default -> tr("dokładny, 570 MB", "accurate, 570 MB");
        }, () -> settings.model = Settings.MODELS[(List.of(Settings.MODELS).indexOf(settings.model) + 1) % Settings.MODELS.length]);
        slider(r, y + 3 * (h + 2), in, GOLD, 0, 100, 1, Math.round(settings.beatVolume * 100), v -> tr("Głośność bitu: ", "Beat volume: ") + v + "%", v -> settings.beatVolume = v / 100f, false);
        button(r, y + 4 * (h + 2), in, () -> tr("Test mikrofonu (4 s)", "Test microphone (4 s)"), this::micTest);
        button(r, y + 118 + h, in, () -> tr("Gotowe", "Done"), this::onClose);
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

    private void slider(int x, int y, int w, int color, int min, int max, int step, int val, IntFunction<String> label, IntConsumer set, boolean server) {
        AbstractSliderButton s = new AbstractSliderButton(x, y, w, 15, Component.literal(label.apply(val)), (double) (val - min) / (max - min)) {
            private int v() { return min + (int) Math.round(value * (max - min) / step) * step; }
            @Override protected void updateMessage() { setMessage(Component.literal(label.apply(v()))); }
            @Override protected void applyValue() { set.accept(v()); if (server) dirty = true; }
            @Override public void extractWidgetRenderState(GuiGraphicsExtractor g) {
                int x = getX(), y = getY(), w = getWidth(), h = getHeight(), at = (int) Math.round(value * (w - 3));
                boolean hot = active && (isHovered() || isFocused());
                g.fill(x, y, x + w, y + h, hot ? LINE : BG2);
                g.fill(x, y, x + at, y + h, alpha(color, active ? hot ? 0.5 : 0.35 : 0.15));
                g.fill(x + at, y, x + at + 3, y + h, active ? color : DIM);
                g.centeredText(font, getMessage(), x + w / 2, y + (h - 7) / 2, active ? TEXT : DIM);
                handleCursor(g);
            }
        };
        s.active = !server || canEdit;
        addRenderableWidget(s);
    }

    private void button(int x, int y, int w, Supplier<String> label, Runnable click) {
        addRenderableWidget(new AbstractButton(x, y, w, 16, Component.literal(label.get())) {
            @Override public void onPress(InputWithModifiers in) { click.run(); setMessage(Component.literal(label.get())); }
            @Override protected void extractContents(GuiGraphicsExtractor g) {
                boolean hot = (isHovered() || isFocused());
                g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), hot ? LINE : BG2);
                g.fill(getX(), getY(), getX() + 2, getY() + getHeight(), hot ? GOLD : LINE);
                g.centeredText(font, cut(font, getMessage().getString(), getWidth() - 10), getX() + getWidth() / 2, getY() + 4, hot ? GOLD : TEXT);
            }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        });
    }

    @Override public void tick() {
        if (dirty && ++idle >= 4) { dirty = false; idle = 0; send(Msg.of("rules", "rules", edit)); }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        panel(g, left, top, colW, 190, GOLD);
        panel(g, right, top, colW, 190, SIDE[0]);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        big(g, font, "RHYME MOD", width / 2f, top - 19, 1.6f, GOLD, true);
        g.text(font, tr("Zasady", "Rules"), left + 8, top + 8, GOLD);
        String who = canEdit ? tr("działa od razu", "applies instantly") : tr("zmienia host", "host only");
        g.text(font, who, left + colW - 8 - font.width(who), top + 8, DIM);
        g.text(font, tr("Twój głos", "Your voice"), right + 8, top + 8, SIDE[0]);
        String[] tier = {tr("Łatwe", "Easy"), tr("Średnie", "Medium"), tr("Trudne", "Hard"), tr("Hardkor", "Hardcore")};
        String[][] ex = {{"oak_log", "dirt", "sand"}, {"stone", "coal_ore", "iron_ore"}, {"gold_ore", "redstone_ore"}, {"diamond_ore"}};
        for (int i = 0; i < 4; i++) {
            int y = top + 30 + i * 27;
            g.text(font, tier[i], left + 8, y, TIER[i]);
            for (int k = 0; k < ex[i].length; k++) { // miniatury przykładowych bloków
                g.pose().pushMatrix();
                g.pose().translate(left + colW - 18 - k * 11, y - 2);
                g.pose().scale(0.625f);
                item(g, "minecraft:" + ex[i][k], 0, 0);
                g.pose().popMatrix();
            }
        }
        int x = right + 8, w = colW - 16, y = top + 30 + 5 * 19 + 2;
        bar(g, x, y, w, 4, Math.sqrt(Math.min(1, Audio.level * 1.4)), GREEN);
        g.textWithWordWrap(font, Component.literal(!Speech.status.isEmpty() ? Speech.status : test), x, y + 8, w, TEXT);
    }

    @Override public void removed() {
        if (dirty) send(Msg.of("rules", "rules", edit));
        settings.save();
        if (!settings.model.equals(loadedModel)) { loadedModel = settings.model; loadVoice(); }
    }
    private static String loadedModel = settings.model;

    @Override public boolean isPauseScreen() { return false; }
}
