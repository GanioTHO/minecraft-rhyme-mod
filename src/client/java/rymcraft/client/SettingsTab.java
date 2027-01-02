package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import rymcraft.*;
import rymcraft.core.Beats;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** Zakładka Ustawienia: Moje, Serwer, Tryby, Speedrun i Testy. Zasady serwera zmienia host, op i wybrani admini, reszta tylko je widzi. */
final class SettingsTab {
    static final int MINE = 0, SERVER = 1, MODES = 2, RUN = 3, TESTS = 4;
    private static final int H = PanelScreen.H;
    static int sub;
    private static int testBlock, testWho, testMob, testBoss, demo = 2, admin;
    private static String split = "";
    private static volatile String test = "";
    private static volatile boolean testing;
    private static String loadedModel = settings.model, loadedMic = settings.mic;
    private static final String[] MOBS = {"zombie", "skeleton", "creeper", "enderman"}, BOSSES = {"warden", "wither", "elder_guardian", "ender_dragon"};

    private final MenuScreen m;
    private final Rules edit = Msg.GSON.fromJson(Msg.GSON.toJson(rules), Rules.class);
    private boolean dirty;
    private int idle, tempoIdle, l, r, cw, y;

    SettingsTab(MenuScreen m) { this.m = m; }

    static String[] tiers() { return new String[]{tr("Łatwe", "Easy"), tr("Średnie", "Medium"), tr("Trudne", "Hard"), tr("Hardkor", "Hardcore")}; }
    private static String yes(boolean b) { return PanelScreen.yes(b); }

    void init() {
        if (!canEdit && sub == TESTS) sub = MINE;
        List<String> names = new ArrayList<>(List.of(tr("Moje", "Mine"), tr("Serwer", "Server"), tr("Tryby", "Modes"), "Speedrun"));
        if (canEdit) names.add(tr("Testy", "Tests"));
        m.tabs(m.x0 + 8, m.top + 6, 54, names.toArray(String[]::new), sub, i -> sub = i);
        cw = (m.w - 26) / 2;
        l = m.x0 + 8;
        r = l + cw + 10;
        y = m.top + 25;
        switch (sub) {
            case SERVER -> server();
            case MODES -> modes();
            case RUN -> run();
            case TESTS -> tests();
            default -> mine();
        }
    }

    // ---- skróty: wiersz i połowa kolumny, zasady serwera od razu oznaczają zmianę ----

    private int row(int i) { return y + i * H; }
    private AbstractButton toggle(int x, int i, int w, String label, BooleanSupplier get, Runnable flip) {
        AbstractButton b = m.button(x, row(i), w, () -> label + yes(get.getAsBoolean()), () -> { flip.run(); dirty = true; });
        b.active = canEdit;
        return b;
    }
    private void rule(int x, int i, int w, int min, int max, int step, int val, IntFunction<String> label, IntConsumer set) { ruleAt(x, row(i), w, TIER_FILL[1], min, max, step, val, label, set); }
    private void ruleAt(int x, int y, int w, int color, int min, int max, int step, int val, IntFunction<String> label, IntConsumer set) { m.slider(x, y, w, color, min, max, step, val, label, v -> { set.accept(v); dirty = true; }).active = canEdit; }

    // ---- Moje: zapisane u tego gracza ----

    private void mine() {
        List<String> mics = Audio.microphones(), langs = List.of("polski", "English");
        int half = (cw - 4) / 2;
        m.select(l, row(0), cw, tr("Mikrofon: ", "Microphone: "), mics.stream().map(s -> s.isEmpty() ? tr("domyślny", "default") : s).toList(), List.of(Math.max(0, mics.indexOf(settings.mic))), false, i -> { settings.mic = mics.get(i); Talk.restart(); });
        m.select(l, row(1), cw, tr("Model głosu: ", "Voice model: "), List.of(tr("szybki, 60 MB", "fast, 60 MB"), tr("normalny, 190 MB", "normal, 190 MB"), tr("dokładny, 570 MB", "accurate, 570 MB")), List.of(List.of(Settings.MODELS).indexOf(settings.model)), false, i -> settings.model = Settings.MODELS[i]);
        m.button(l, row(2), cw, () -> tr("Test mikrofonu (4 s)", "Test microphone (4 s)"), this::micTest);
        m.select(l, row(5), cw, tr("Głos w grze: ", "Voice chat: "), List.of(tr("wyłączony", "off"), tr("tylko nawijki", "battles only"), tr("nawijki i rozmowa", "battles and talk")), List.of(settings.voice), false, i -> { settings.voice = i; Talk.update(); });
        m.button(l, row(6), half, () -> settings.pushToTalk ? tr("Mów: klawisz V", "Talk: hold V") : tr("Mów: od razu", "Talk: open mic"), () -> settings.pushToTalk ^= true);
        m.slider(l + half + 4, row(6), half, TIER_FILL[0], 0, 200, 5, settings.gate, v -> tr("Czułość: ", "Threshold: ") + v, v -> settings.gate = v);
        m.slider(l, row(7), half, TIER_FILL[1], 0, 200, 5, Math.round(settings.voiceVolume * 100), v -> tr("Głosy: ", "Voices: ") + v + "%", v -> settings.voiceVolume = v / 100f);
        m.slider(l + half + 4, row(7), half, TIER_FILL[1], 0, 100, 1, Math.round(settings.beatVolume * 100), v -> tr("Bit: ", "Beat: ") + v + "%", v -> settings.beatVolume = v / 100f);

        m.select(r, row(0), cw, tr("Język moda: ", "Mod language: "), langs, List.of(settings.ui.equals("en") ? 1 : 0), false, i -> { settings.ui = i == 1 ? "en" : "pl"; hello(); });
        m.select(r, row(1), cw, tr("Nagrywanie filmu: ", "Recording mode: "), List.of(tr("wyłączone", "off"), tr("okno 16:9", "16:9 window"), tr("okno pionowe 9:16", "vertical 9:16 window")), List.of(settings.film), false, Film::set);
        m.button(r, row(2), half, () -> tr("Wygląd: ", "Look: ") + (settings.dark ? tr("ciemny", "dark") : tr("jasny", "light")), () -> { settings.dark ^= true; theme(settings.dark); });
        m.button(r + half + 4, row(2), half, () -> tr("Animacje: ", "Animations: ") + yes(settings.anim), () -> settings.anim ^= true);
        m.button(r, row(3), cw, () -> tr("Ranking na ekranie: ", "Leaderboard on screen: ") + yes(settings.board), () -> settings.board ^= true);
        m.slider(r, row(4), cw, TIER_FILL[1], 2, 20, 1, settings.resultSeconds, v -> tr("Podsumowanie znika po ", "Summary hides after ") + v + " s", v -> settings.resultSeconds = v);
        m.button(r, row(5), cw, () -> tr("Zapisuj nawijki u mnie: ", "Save battles on my disk: ") + yes(settings.saveTakes), () -> settings.saveTakes ^= true);
        m.button(r, row(6), cw, () -> tr("Otwórz folder z nagraniami", "Open the recordings folder"), SettingsTab::folder);
        if (!rules.shareAll) m.button(r, row(7), cw, () -> tr("Udostępniaj moje nawijki: ", "Share my verses: ") + yes(settings.shareTakes), () -> { settings.shareTakes ^= true; hello(); });
    }

    static void folder() {
        try { java.nio.file.Files.createDirectories(Takes.DIR); } catch (java.io.IOException e) { RhymeMod.LOG.warn("Folder nagrań: {}", e.toString()); }
        com.mojang.blaze3d.Blaze3D.openPath(Takes.DIR);
    }

    private void preview(int beat) {
        int bpm = edit.tempo > 0 ? edit.tempo : Beats.ALL.get(beat).bpm();
        POOL.execute(() -> Audio.play(Beats.render(beat, System.nanoTime() & 0xFFFF, bpm, 4), settings.beatVolume));
    }

    private void micTest() {
        if (testing) return;
        if (!ready) { test = tr("Model głosu jeszcze się ładuje.", "The voice model is still loading."); return; }
        testing = true;
        test = tr("Mów teraz...", "Speak now...");
        VOICE.execute(() -> {
            try {
                float[] a = Audio.record(settings.mic, 4, () -> 0, (at, f) -> {});
                test = tr("Rozpoznaję...", "Transcribing...");
                stt(() -> {
                    try {
                        String s = Audio.onsets(a).length < 2 ? "" : Speech.transcribe(a, rules.lang, "");
                        test = s.isEmpty() ? tr("Nic nie słyszę. Sprawdź mikrofon.", "I can't hear anything. Check the microphone.") : tr("Słyszę: ", "Heard: ") + s;
                    } catch (Throwable e) { test = String.valueOf(e.getMessage()); }
                    testing = false;
                });
            } catch (Throwable e) { test = String.valueOf(e.getMessage()); testing = false; }
        });
    }

    // ---- Serwer: zasady bitew ----

    private void server() {
        String[] p = {tr("Łatwy", "Easy"), tr("Normalny", "Normal"), tr("Hardkor", "Hardcore")};
        int pw = (cw - 4) / 3, half = (cw - 4) / 2;
        for (int i = 0; i < 3; i++) {
            int k = i;
            m.button(l + i * (pw + 2), y, pw, () -> p[k], () -> { edit.preset(k); dirty = true; m.rebuild(); }).active = canEdit;
        }
        for (int i = 0; i < 4; i++) { // próg i cooldown obok siebie
            int k = i, ry = y + 31 + i * 27;
            ruleAt(l, ry, half, TIER_FILL[i], 0, 100, 1, edit.threshold[k], v -> tr("próg ", "need ") + v, v -> edit.threshold[k] = v);
            ruleAt(l + half + 4, ry, half, TIER_FILL[i], 0, 600, 10, edit.cooldown[k], v -> "cooldown " + time(v), v -> edit.cooldown[k] = v);
        }
        rule(l, 7, cw, 0, 200, 10, edit.soloCooldown, v -> tr("Po nieudanym solo: ", "After a failed solo: ") + v + tr("% cooldownu", "% of the cooldown"), v -> edit.soloCooldown = v);

        m.select(r, row(0), 62, "Rap: ", List.of("PL", "EN"), List.of(edit.lang.equals("en") ? 1 : 0), false, i -> { edit.lang = i == 1 ? "en" : "pl"; dirty = true; }).active = canEdit;
        m.select(r + 66, row(0), cw - 66, tr("Ocena: ", "Judge: "), List.of(tr("łagodna", "mild"), tr("normalna", "normal"), tr("surowa", "harsh")), List.of(edit.strict), false, i -> { edit.strict = i; dirty = true; }).active = canEdit;
        rule(r, 1, cw, 1, 4, 1, edit.rounds, v -> tr("Czwórek na gracza: ", "Verses per player: ") + v, v -> edit.rounds = v);
        rule(r, 2, half, 5, 60, 1, edit.contestSeconds, v -> tr("Wejście: ", "Joining: ") + v + " s", v -> edit.contestSeconds = v);
        rule(r + half + 4, 2, half, 3, 60, 1, edit.thinkSeconds, v -> tr("Myślenie: ", "Thinking: ") + v + " s", v -> edit.thinkSeconds = v);
        rule(r, 3, cw, 59, 140, 1, edit.tempo == 0 ? 59 : edit.tempo, v -> v < 60 ? tr("Tempo: z bitu", "Tempo: from the beat") : "Tempo: " + v + " BPM", v -> { edit.tempo = v < 60 ? 0 : v; tempoIdle = 8; });
        List<String> beats = new ArrayList<>(List.of(tr("Miks", "Mix")));
        for (Beats.Beat b : Beats.ALL) beats.add(b.name() + ", " + b.bpm() + " BPM");
        m.select(r, row(4), cw - 62, tr("Bity: ", "Beats: "), beats, edit.beats.isEmpty() ? List.of(0) : edit.beats.stream().map(b -> b + 1).toList(), true, i -> {
            if (i == 0) edit.beats.clear();
            else if (!edit.beats.remove((Integer) (i - 1))) { edit.beats.add(i - 1); preview(i - 1); }
            dirty = true;
        }).active = canEdit;
        m.button(r + cw - 60, row(4), 60, () -> Audio.isPlaying() ? "Stop" : tr("Odsłuch", "Play"), () -> { if (Audio.isPlaying()) Audio.stop(); else preview(edit.pickBeat()); });
        toggle(r, 5, cw, tr("Nazwa bloku musi paść: ", "Must say the block: "), () -> edit.needWord, () -> edit.needWord ^= true);
        toggle(r, 6, cw, tr("Mod podaje słowo: ", "Mod gives a word: "), () -> edit.giveRhyme, () -> edit.giveRhyme ^= true);
        rule(r, 7, cw, 16, 256, 8, edit.range, v -> tr("Zasięg bitew i głosu: ", "Battle and voice range: ") + v + " m", v -> edit.range = v);
        toggle(l, 8, m.w - 16, tr("Globalne udostępnianie nawijek: ", "Global verse sharing: "), () -> edit.shareAll, () -> edit.shareAll ^= true);
    }

    // ---- Tryby: co w ogóle działa na serwerze ----

    private void modes() {
        int c3 = (m.w - 24) / 3, wide = m.w - 16;
        toggle(l, 0, wide, tr("Tryb prosty (same bloki, reszta wyłączona): ", "Simple mode (blocks only, the rest is off): "), () -> edit.simple, () -> { edit.simple ^= true; m.rebuild(); });
        Object[][] t = {
            {tr("Respect i tytuły: ", "Respect and titles: "), (BooleanSupplier) () -> edit.ranks, (Runnable) () -> edit.ranks ^= true}, {tr("Drzewko: ", "Tree: "), (BooleanSupplier) () -> edit.tree, (Runnable) () -> edit.tree ^= true}, {tr("Nether i End: ", "Nether and End: "), (BooleanSupplier) () -> edit.gates, (Runnable) () -> edit.gates ^= true},
            {tr("Bossy: ", "Bosses: "), (BooleanSupplier) () -> edit.bosses, (Runnable) () -> edit.bosses ^= true}, {tr("Moby wyzywają: ", "Mobs challenge: "), (BooleanSupplier) () -> edit.mobs, (Runnable) () -> edit.mobs ^= true}, {tr("Creeper na głowę: ", "Creeper hat: "), (BooleanSupplier) () -> edit.creeper, (Runnable) () -> edit.creeper ^= true},
            {tr("Ustawki: ", "Meetups: "), (BooleanSupplier) () -> edit.meetups, (Runnable) () -> edit.meetups ^= true}, {tr("Skrzynki na rymy: ", "Rhyme chests: "), (BooleanSupplier) () -> edit.chests, (Runnable) () -> edit.chests ^= true}, {tr("Bitwy o stawkę: ", "Stake battles: "), (BooleanSupplier) () -> edit.stakes, (Runnable) () -> edit.stakes ^= true},
            {tr("Kartki z rymami: ", "Rhyme notes: "), (BooleanSupplier) () -> edit.notes, (Runnable) () -> edit.notes ^= true}, {tr("Głos w grze: ", "Voice chat: "), (BooleanSupplier) () -> edit.voice, (Runnable) () -> edit.voice ^= true}};
        if (edit.simple) return;
        for (int i = 0; i < t.length; i++) toggle(l + i % 3 * (c3 + 4), 1 + i / 3, c3, (String) t[i][0], (BooleanSupplier) t[i][1], (Runnable) t[i][2]);
        rule(l, 5, c3, 10, 90, 1, edit.bossNeed, v -> tr("Próg bossa: ", "Boss target: ") + v, v -> edit.bossNeed = v);
        rule(l + c3 + 4, 5, c3, 10, 90, 1, edit.mobNeed, v -> tr("Próg moba: ", "Mob target: ") + v, v -> edit.mobNeed = v);
        rule(l + 2 * (c3 + 4), 5, c3, 0, 100, 1, edit.mobChance, v -> tr("Szansa moba: ", "Mob chance: ") + v + "%", v -> edit.mobChance = v);
        rule(l, 6, wide / 2 - 2, 5, 120, 5, edit.meetupMinutes, v -> tr("Ustawka co ok. ", "Meetup about every ") + v + " min", v -> edit.meetupMinutes = v);
        rule(l + wide / 2 + 2, 6, wide / 2 - 2, 1, 15, 1, edit.arriveMinutes, v -> tr("Czas na dojście: ", "Time to get there: ") + v + " min", v -> edit.arriveMinutes = v);
        if (!canEdit) return;
        List<String> names = new ArrayList<>(), ids = new ArrayList<>();
        players(names, ids);
        admin = Math.min(admin, names.size() - 1);
        boolean on = admins().contains(names.get(admin));
        m.select(l, row(7), 180, tr("Admin moda: ", "Mod admin: "), names, List.of(admin), false, i -> admin = i);
        m.button(l + 184, row(7), 90, () -> on ? tr("Odbierz", "Revoke") : tr("Nadaj", "Grant"), () -> send(Msg.of("test", "op", "admin", "id", "all", "who", ids.get(admin))));
    }
    private static List<String> admins() { return profile == null ? List.of() : profile.getAsJsonArray("admins").asList().stream().map(JsonElement::getAsString).toList(); }
    private static void players(List<String> names, List<String> ids) {
        Minecraft.getInstance().getConnection().getOnlinePlayers().stream().sorted(Comparator.comparing(i -> i.getProfile().name())).forEach(i -> { names.add(i.getProfile().name()); ids.add(i.getProfile().id().toString()); });
    }

    // ---- Speedrun ----

    private void run() {
        JsonObject o = Hud.run();
        boolean on = o != null && o.get("running").getAsBoolean(), shown = o != null && o.get("on").getAsBoolean();
        Consumer<String> op = s -> send(Msg.of("run", "op", s, "name", ""));
        m.button(l, row(0), cw, () -> on ? "Stop" : "Start", () -> op.accept(on ? "stop" : "start")).active = canEdit;
        m.button(l, row(1), cw, () -> tr("Wyzeruj", "Reset"), () -> op.accept("reset")).active = canEdit;
        m.button(l, row(2), cw, () -> tr("Schowaj zegar", "Hide the timer"), () -> op.accept("hide")).active = canEdit && shown;
        if (canEdit) {
            m.input(l, row(4), cw - 50, tr("Nazwa splitu", "Split name"), split, 24, s -> split = s);
            m.button(l + cw - 46, row(4), 46, () -> tr("Dodaj", "Add"), () -> { if (split.isBlank()) return; send(Msg.of("run", "op", "add", "name", split)); split = ""; m.rebuild(); });
        }
        if (o == null) return;
        int i = 0;
        for (JsonElement e : o.getAsJsonArray("splits")) {
            String n = e.getAsJsonObject().get("name").getAsString();
            if (canEdit) m.button(r + cw - 16, y + 14 + i++ * 13, 16, () -> "x", () -> send(Msg.of("run", "op", "remove", "name", n)));
        }
    }

    // ---- Testy ----

    private void tests() {
        List<String> blocks = new ArrayList<>(List.of(tr("wszystkie", "all"))), ids = new ArrayList<>(List.of("all")), names = new ArrayList<>(), who = new ArrayList<>();
        for (BlockTypes.Type t : BlockTypes.ALL.values()) { blocks.add(t.name(settings.ui)); ids.add(t.id()); }
        players(names, who);
        if (testWho >= who.size()) testWho = 0;
        BiConsumer<String, String> op = (o, id) -> send(Msg.of("test", "op", o, "id", id, "who", who.get(testWho)));
        int half = (cw - 4) / 2, l2 = l + half + 4, r2 = r + half + 4;
        m.select(l, row(0), cw, tr("Gracz: ", "Player: "), names, List.of(testWho), false, i -> testWho = i);
        m.select(l, row(1), cw, tr("Blok: ", "Block: "), blocks, List.of(testBlock), false, i -> testBlock = i);
        m.button(l, row(2), half, () -> tr("Odblokuj", "Unlock"), () -> op.accept("unlock", ids.get(testBlock)));
        m.button(l2, row(2), half, () -> tr("Zablokuj", "Lock"), () -> op.accept("lock", ids.get(testBlock)));
        m.button(l, row(3), half, () -> tr("Bez cooldownów", "No cooldowns"), () -> op.accept("cooldown", "all"));
        m.button(l2, row(3), half, () -> "+50 Respect", () -> op.accept("respect", "all"));
        m.button(l, row(4), half, () -> tr("Darmowy wybór", "Free pick"), () -> op.accept("pick", "all"));
        m.button(l2, row(4), half, () -> tr("Zeruj Respect", "Reset Respect"), () -> op.accept("reset", "all"));
        m.button(l, row(5), half, () -> tr("Kartka z rymami", "Rhyme note"), () -> op.accept("note", "all"));
        m.button(l2, row(5), half, () -> tr("Creeper", "Creeper"), () -> op.accept("creeper", "all"));
        m.button(l, row(6), half, () -> tr("Serce w dół", "Heart down"), () -> op.accept("heart", "all"));
        m.button(l2, row(6), half, () -> tr("Zdejmij próg", "Clear chest lock"), () -> op.accept("chest", "all"));
        m.button(l, row(7), cw, () -> tr("Informacja o nagrywaniu", "Recording notice"), () -> NoticeScreen.show());

        m.button(r, row(0), cw, () -> tr("Bitwa wszystkich o wybrany blok", "Battle for everyone, chosen block"), () -> { if (testBlock == 0) testBlock = 1; op.accept("battle", ids.get(testBlock)); m.onClose(); });
        m.button(r, row(1), half, () -> tr("Wygrywa: ", "Winner: ") + names.get(testWho), () -> { op.accept("win", "all"); m.onClose(); });
        m.button(r2, row(1), half, () -> tr("Przerwij bitwę", "Cancel battle"), () -> op.accept("cancel", "all"));
        m.select(r, row(2), cw - 64, "Mob: ", List.of("zombie", tr("szkielet", "skeleton"), "creeper", "enderman"), List.of(testMob), false, i -> testMob = i);
        m.button(r + cw - 60, row(2), 60, () -> tr("Przywołaj", "Summon"), () -> { op.accept("mob", MOBS[testMob]); m.onClose(); });
        m.select(r, row(3), cw - 64, "Boss: ", List.of("warden", "wither", tr("strażnik", "guardian"), tr("smok", "dragon")), List.of(testBoss), false, i -> testBoss = i);
        m.button(r + cw - 60, row(3), 60, () -> tr("Przywołaj", "Summon"), () -> { op.accept("boss", BOSSES[testBoss]); m.onClose(); });
        m.button(r, row(4), half, () -> tr("Ustawka", "Meetup"), () -> { op.accept("meetup", "all"); m.onClose(); });
        m.button(r2, row(4), half, () -> tr("Ustawka: już", "Meetup: now"), () -> { op.accept("meetupnow", "all"); m.onClose(); });
        m.button(r, row(5), half, () -> tr("Zegar: start", "Timer: start"), () -> op.accept("run", "all"));
        m.button(r2, row(5), half, () -> tr("Zegar: wyzeruj", "Timer: reset"), () -> op.accept("runreset", "all"));
        m.slider(r, row(6), cw, TIER_FILL[1], 1, 8, 1, demo, v -> tr("Podgląd na ilu graczy: ", "Preview player count: ") + (v == 1 ? "solo" : v), v -> demo = v);
        m.button(r, row(7), half, () -> tr("Ekran VS", "VS screen"), () -> { m.onClose(); BattleHud.demo("vs", demo); });
        m.button(r2, row(7), half, () -> tr("Wyniki", "Results"), () -> { m.onClose(); BattleHud.demo("result", demo); });
    }

    // ---- rysowanie ----

    void draw(GuiGraphicsExtractor g) {
        String who = switch (sub) {
            case SERVER, MODES, RUN -> canEdit ? tr("dla wszystkich", "for everyone") : tr("zmienia ", "set by ") + (host.isEmpty() ? "op" : host);
            case TESTS -> tr("tylko admini", "admins only");
            default -> tr("tylko u ciebie", "only for you");
        };
        int room = m.w - 16 - (canEdit ? 5 : 4) * 56 - 4;
        who = cut(m.getFont(), who, room);
        text(g, m.getFont(), who, m.x0 + m.w - 8 - m.getFont().width(who), m.top + 9, DIM);
        switch (sub) {
            case SERVER -> {
                String[] names = tiers();
                String[][] ex = {{"oak_log", "dirt", "sand"}, {"stone", "coal_ore", "iron_ore"}, {"gold_ore", "redstone_ore"}, {"diamond_ore"}};
                for (int i = 0; i < 4; i++) {
                    int ty = y + 21 + i * 27;
                    text(g, m.getFont(), names[i], l, ty, TIER[i]);
                    for (int k = 0; k < ex[i].length; k++) big(g, "minecraft:" + ex[i][k], l + cw - 10 - k * 11, ty - 2, 0.625f); // miniatury przykładowych bloków
                }
            }
            case MODES -> {
                if (edit.simple) { m.para(g, tr("Działają tylko bitwy o bloki. Reszta wróci ze swoimi ustawieniami po wyłączeniu trybu prostego.", "Only block battles are on. Everything else returns with its settings once simple mode is off."), l, row(1) + 4, m.w - 16, 3, DIM); return; }
                String a = String.join(", ", admins());
                m.para(g, tr("Zarządza: ", "Managed by: ") + (host.isEmpty() ? tr("operatorzy serwera", "server operators") : host) + (a.isEmpty() ? "" : ", " + a), l, row(8) + 2, m.w - 16, 1, DIM);
            }
            case RUN -> {
                m.para(g, tr("Zegar jest wspólny i widzi go każdy. Split o nazwie bloku, wymiaru albo bossa (Żelazo, Nether, Smok) zalicza się sam, pozostałe klawiszem J.", "The timer is shared and visible to everyone. Splits named after a block, dimension or boss (Iron, Nether, Dragon) complete on their own, the others with the J key."), l, row(5) + 4, cw, 6, DIM);
                text(g, m.getFont(), tr("Splity", "Splits"), r, y + 2, ACC);
                JsonObject o = Hud.run();
                if (o == null) return;
                int i = 0;
                for (JsonElement e : o.getAsJsonArray("splits")) {
                    JsonObject s = e.getAsJsonObject();
                    long at = s.get("at").getAsLong();
                    int sy = y + 18 + i++ * 13;
                    text(g, m.getFont(), cut(m.getFont(), s.get("name").getAsString(), 80), r, sy, TEXT);
                    text(g, m.getFont(), at < 0 ? "-" : time((int) (at / 20)) + " " + cut(m.getFont(), s.get("who").getAsString(), 40), r + 84, sy, at < 0 ? DIM : GREEN);
                }
            }
            case MINE -> {
                bar(g, l + 1, row(3) + 2, cw - 2, 4, Math.sqrt(Math.min(1, Audio.level * 1.4)), OLIVE);
                m.para(g, !Speech.status.isEmpty() ? Speech.status : !error.isEmpty() ? error : test.isEmpty() ? tr("Rozmowa działa w zasięgu bitew. V wycisza mikrofon.", "Talk works within the battle range. V mutes the mic.") : test, l, row(3) + 12, cw, 3, DIM);
                if (rules.shareAll) m.para(g, tr("Na tym serwerze wszystkie nawijki trafiają do wspólnej historii.", "On this server all verses go to the shared history."), r, row(7) + 1, cw, 2, DIM);
            }
            default -> {}
        }
    }

    void tick() {
        if (tempoIdle > 0 && --tempoIdle == 0) preview(edit.pickBeat()); // nowe tempo od razu słychać
        if (dirty && ++idle >= 4) { dirty = false; idle = 0; send(Msg.of("rules", "rules", edit)); }
    }

    void close() {
        if (dirty) send(Msg.of("rules", "rules", edit));
        settings.save();
        Audio.stop();
        if (!settings.model.equals(loadedModel)) { loadedModel = settings.model; loadVoice(); }
        if (!settings.mic.equals(loadedMic)) { loadedMic = settings.mic; Talk.restart(); }
    }
}
