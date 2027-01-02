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
        m.tabs(m.x0 + 8, m.top + 6, 54, names.toArray(String[]::new), new String[]{tr("Ustawienia tylko u ciebie.", "Settings only for you."), tr("Zasady bitew dla całego serwera.", "Battle rules for the whole server."), tr("Co w ogóle działa na serwerze.", "What is on on this server."),
            tr("Wspólny zegar ze splitami.", "A shared timer with splits."), tr("Narzędzia do sprawdzania moda, tylko dla adminów.", "Tools for trying the mod out, admins only.")}, sub, i -> sub = i);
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
        m.tip("Z tego mikrofonu mod nagrywa nawijki i rozmowę.", "The mod records your verses and voice chat from this microphone.");
        m.select(l, row(0), cw, tr("Mikrofon: ", "Microphone: "), mics.stream().map(s -> s.isEmpty() ? tr("domyślny", "default") : s).toList(), List.of(Math.max(0, mics.indexOf(settings.mic))), false, i -> { settings.mic = mics.get(i); Talk.restart(); });
        m.tip("Jak dobrze mod rozumie, co mówisz. Dokładny rzadziej myli słowa, ale dłużej liczy i mocniej obciąża procesor.", "How well the mod understands you. Accurate makes fewer mistakes but takes longer and uses more CPU.");
        m.select(l, row(1), cw, tr("Model głosu: ", "Voice model: "), List.of(tr("szybki, 60 MB", "fast, 60 MB"), tr("normalny, 190 MB", "normal, 190 MB"), tr("dokładny, 570 MB", "accurate, 570 MB")), List.of(List.of(Settings.MODELS).indexOf(settings.model)), false, i -> settings.model = Settings.MODELS[i]);
        m.tip("Nagrywa 4 sekundy i pokazuje pod spodem, co mod usłyszał.", "Records 4 seconds and shows below what the mod heard.");
        m.button(l, row(2), cw, () -> tr("Test mikrofonu (4 s)", "Test microphone (4 s)"), this::micTest);
        m.tip("Nawijki: słyszysz innych na żywo w bitwach. Rozmowa: także zwykłe gadanie z graczami w pobliżu.", "Battles: you hear others live while they rap. Talk: also normal chat with players nearby.");
        m.select(l, row(5), cw, tr("Głos w grze: ", "Voice chat: "), List.of(tr("wyłączony", "off"), tr("tylko nawijki", "battles only"), tr("nawijki i rozmowa", "battles and talk")), List.of(settings.voice), false, i -> { settings.voice = i; Talk.update(); });
        m.tip("Mów od razu: mikrofon łapie każdą rozmowę. Klawisz V: słychać cię tylko, gdy go trzymasz. Nawijki nagrywają się zawsze same.", "Open mic: your talk is always picked up. Hold V: others hear you only while you hold it. Verses always record on their own.");
        m.button(l, row(6), half, () -> settings.pushToTalk ? tr("Mów: klawisz V", "Talk: hold V") : tr("Mów: od razu", "Talk: open mic"), () -> settings.pushToTalk ^= true);
        m.tip("Od jakiej głośności mikrofon wysyła rozmowę. Więcej = ignoruje ciche dźwięki, np. klawiaturę.", "How loud you must be for talk to be sent. Higher ignores quiet sounds like your keyboard.");
        m.slider(l + half + 4, row(6), half, TIER_FILL[0], 0, 200, 5, settings.gate, v -> tr("Czułość: ", "Threshold: ") + v, v -> settings.gate = v);
        m.tip("Jak głośno słyszysz innych graczy.", "How loud other players are for you.");
        m.slider(l, row(7), half, TIER_FILL[1], 0, 200, 5, Math.round(settings.voiceVolume * 100), v -> tr("Głosy: ", "Voices: ") + v + "%", v -> settings.voiceVolume = v / 100f);
        m.tip("Jak głośno gra u ciebie bit. Innym tego nie zmienia.", "How loud the beat is for you. Others are not affected.");
        m.slider(l + half + 4, row(7), half, TIER_FILL[1], 0, 100, 1, Math.round(settings.beatVolume * 100), v -> tr("Bit: ", "Beat: ") + v + "%", v -> settings.beatVolume = v / 100f);

        m.tip("Nie: nie widzisz ani nie słyszysz bitew, w których nie bierzesz udziału, i nie ma o nich wiadomości na czacie. Do bitwy nadal wejdziesz klawiszem R.", "No: you don't see or hear battles you are not in, and there are no chat messages about them. You can still join with R.");
        m.button(l, row(8), cw, () -> tr("Pokazuj cudze bitwy: ", "Show other battles: ") + yes(settings.others), () -> { settings.others ^= true; hello(); });

        m.tip("Język napisów tylko u ciebie. Język rapu ustawia się dla całego serwera w zakładce Serwer.", "Language of the texts, only for you. The rap language is set for the whole server in the Server tab.");
        m.select(r, row(0), cw, tr("Język moda: ", "Mod language: "), langs, List.of(settings.ui.equals("en") ? 1 : 0), false, i -> { settings.ui = i == 1 ? "en" : "pl"; hello(); });
        m.tip("Ustawia okno gry w proporcjach filmu, dopasowuje panele moda do kadru i chowa zbędne dodatki. Wyłącza się po restarcie gry.", "Resizes the game window for video, fits the mod panels to the frame and hides extras. Turns off when you restart the game.");
        m.select(r, row(1), cw, tr("Nagrywanie filmu: ", "Recording mode: "), List.of(tr("wyłączone", "off"), tr("okno 16:9", "16:9 window"), tr("okno pionowe 9:16", "vertical 9:16 window")), List.of(settings.film), false, Film::set);
        m.tip("Jasne albo ciemne okna moda.", "Light or dark mod windows.");
        m.button(r, row(2), half, () -> tr("Wygląd: ", "Look: ") + (settings.dark ? tr("ciemny", "dark") : tr("jasny", "light")), () -> { settings.dark ^= true; theme(settings.dark); });
        m.tip("Płynne wjeżdżanie okien, paneli i wyników.", "Smooth sliding of windows, panels and results.");
        m.button(r + half + 4, row(2), half, () -> tr("Animacje: ", "Animations: ") + yes(settings.anim), () -> settings.anim ^= true);
        m.tip("Mała tabela Respectu przy prawej krawędzi ekranu.", "A small Respect table at the right edge of the screen.");
        m.button(r, row(3), cw, () -> tr("Ranking na ekranie: ", "Leaderboard on screen: ") + yes(settings.board), () -> settings.board ^= true);
        m.tip("Ile sekund wynik bitwy zostaje na ekranie. Potem znajdziesz go w zakładce Bitwy.", "How long the battle result stays on screen. You can find it later in the Battles tab.");
        m.slider(r, row(4), cw, TIER_FILL[1], 2, 20, 1, settings.resultSeconds, v -> tr("Podsumowanie znika po ", "Summary hides after ") + v + " s", v -> settings.resultSeconds = v);
        m.tip("Po każdej bitwie zapisuje na twoim dysku dźwięk (WAV 48 kHz) i teksty.", "After every battle saves the audio (48 kHz WAV) and lyrics on your disk.");
        m.button(r, row(5), cw, () -> tr("Zapisuj nawijki u mnie: ", "Save battles on my disk: ") + yes(settings.saveTakes), () -> settings.saveTakes ^= true);
        m.tip("Otwiera folder rymcraft-nawijki z zapisanymi bitwami.", "Opens the rymcraft-nawijki folder with your saved battles.");
        m.button(r, row(6), cw, () -> tr("Otwórz folder z nagraniami", "Open the recordings folder"), SettingsTab::folder);
        if (!rules.shareAll) m.tip("Czy inni mogą czytać i odsłuchiwać twoje nawijki w historii serwera.", "Whether others can read and play your verses in the server history.");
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
                float[] a = Audio.speech(Audio.record(settings.mic, 4, () -> 0, (at, f) -> {}));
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
            m.tip("Gotowy zestaw: ustawia naraz progi, cooldowny i czas na wejście do bitwy. Reszty nie rusza.", "A ready set: changes targets, cooldowns and joining time at once. Nothing else.");
            m.button(l + i * (pw + 2), y, pw, () -> p[k], () -> { edit.preset(k); dirty = true; m.rebuild(); }).active = canEdit;
        }
        for (int i = 0; i < 4; i++) { // próg i cooldown obok siebie
            int k = i, ry = y + 31 + i * 27;
            m.tip("Ile punktów na 100 trzeba zdobyć solo, żeby odblokować blok z tej grupy. Każda nieudana próba obniża próg o 10%.", "Points out of 100 needed to unlock a block of this group solo. Each failed try lowers it by 10%.");
            ruleAt(l, ry, half, TIER_FILL[i], 0, 100, 1, edit.threshold[k], v -> tr("próg ", "need ") + v, v -> edit.threshold[k] = v);
            m.tip("Ile czeka przegrany, zanim znów powalczy o ten sam blok. Zmiana działa też na trwające cooldowny.", "How long the loser waits before battling for the same block again. Also changes running cooldowns.");
            ruleAt(l + half + 4, ry, half, TIER_FILL[i], 0, 600, 10, edit.cooldown[k], v -> "cooldown " + time(v), v -> edit.cooldown[k] = v);
        }
        m.tip("Cooldown po nieudanej próbie solo, liczony od tego po przegranej bitwie. 50% = o połowę krótszy.", "Cooldown after a failed solo try, relative to the one after a lost battle. 50% = half as long.");
        rule(l, 7, cw, 0, 200, 10, edit.soloCooldown, v -> tr("Po nieudanym solo: ", "After a failed solo: ") + v + tr("% cooldownu", "% of the cooldown"), v -> edit.soloCooldown = v);

        m.tip("W jakim języku wszyscy nawijają. Od tego zależy rozpoznawanie, ocena i słowa do nawinięcia.", "The language everyone raps in. It drives recognition, scoring and the words to say.");
        m.select(r, row(0), 62, "Rap: ", List.of("PL", "EN"), List.of(edit.lang.equals("en") ? 1 : 0), false, i -> { edit.lang = i == 1 ? "en" : "pl"; dirty = true; }).active = canEdit;
        m.tip("Jak surowo mod daje punkty. Łagodna podnosi wyniki, surowa obniża.", "How strict the scoring is. Mild raises the points, harsh lowers them.");
        m.select(r + 66, row(0), cw - 66, tr("Ocena: ", "Judge: "), List.of(tr("łagodna", "mild"), tr("normalna", "normal"), tr("surowa", "harsh")), List.of(edit.strict), false, i -> { edit.strict = i; dirty = true; }).active = canEdit;
        m.tip("Ile razy po 4 wersy nawija każdy w pojedynku, na zmianę. Solo to zawsze jedna czwórka.", "How many 4-line verses each player raps in a battle, taking turns. Solo is always one verse.");
        rule(r, 1, cw, 1, 4, 1, edit.rounds, v -> tr("Czwórek na gracza: ", "Verses per player: ") + v, v -> edit.rounds = v);
        m.tip("Ile czasu mają inni, żeby wejść do bitwy klawiszem R. Gdy wejdą wszyscy, start jest od razu.", "How long others can join a battle with R. It starts at once when everyone is in.");
        rule(r, 2, half, 5, 60, 1, edit.contestSeconds, v -> tr("Wejście: ", "Joining: ") + v + " s", v -> edit.contestSeconds = v);
        m.tip("Czas na wymyślenie wersów przed startem bitu.", "Time to think of your lines before the beat starts.");
        rule(r + half + 4, 2, half, 3, 60, 1, edit.thinkSeconds, v -> tr("Myślenie: ", "Thinking: ") + v + " s", v -> edit.thinkSeconds = v);
        m.tip("Jedno tempo dla wszystkich bitew. Całkiem w lewo: każdy bit gra w swoim. Po zmianie usłyszysz próbkę.", "One tempo for all battles. Far left: each beat keeps its own. You hear a sample after a change.");
        rule(r, 3, cw, 59, 140, 1, edit.tempo == 0 ? 59 : edit.tempo, v -> v < 60 ? tr("Tempo: z bitu", "Tempo: from the beat") : "Tempo: " + v + " BPM", v -> { edit.tempo = v < 60 ? 0 : v; tempoIdle = 8; });
        List<String> beats = new ArrayList<>(List.of(tr("Miks", "Mix")));
        for (Beats.Beat b : Beats.ALL) beats.add(b.name() + ", " + b.bpm() + " BPM");
        m.tip("Z których bitów mod losuje. Zaznacz kilka albo zostaw Miks, czyli wszystkie.", "Which beats the mod picks from. Tick a few or leave Mix for all of them.");
        m.select(r, row(4), cw - 62, tr("Bity: ", "Beats: "), beats, edit.beats.isEmpty() ? List.of(0) : edit.beats.stream().map(b -> b + 1).toList(), true, i -> {
            if (i == 0) edit.beats.clear();
            else if (!edit.beats.remove((Integer) (i - 1))) { edit.beats.add(i - 1); preview(i - 1); }
            dirty = true;
        }).active = canEdit;
        m.tip("Puszcza losowy bit z wybranych.", "Plays a random beat from the selected ones.");
        m.button(r + cw - 60, row(4), 60, () -> Audio.isPlaying() ? "Stop" : tr("Odsłuch", "Play"), () -> { if (Audio.isPlaying()) Audio.stop(); else preview(edit.pickBeat()); });
        m.tip("Bez nazwy bloku w tekście nie da się wygrać, choćby rymy były najlepsze.", "Without saying the block name you can not win, however good the rhymes are.");
        toggle(r, 5, cw, tr("Nazwa bloku musi paść: ", "Must say the block: "), () -> edit.needWord, () -> edit.needWord ^= true);
        m.tip("Mod losuje słowo, które trzeba wpleść w czwórkę.", "The mod draws a word you have to work into your verse.");
        toggle(r, 6, cw, tr("Mod podaje słowo: ", "Mod gives a word: "), () -> edit.giveRhyme, () -> edit.giveRhyme ^= true);
        m.tip("Z ilu bloków widać i słychać cudze bitwy oraz rozmowy.", "From how many blocks away you see and hear other battles and talk.");
        rule(r, 7, cw, 16, 256, 8, edit.range, v -> tr("Zasięg bitew i głosu: ", "Battle and voice range: ") + v + " m", v -> edit.range = v);
        m.tip("Tak: nagrania i teksty wszystkich trafiają do wspólnej historii. Nie: każdy decyduje za siebie.", "Yes: everyone's recordings and lyrics go to the shared history. No: each player decides.");
        toggle(l, 8, m.w - 16, tr("Globalne udostępnianie nawijek: ", "Global verse sharing: "), () -> edit.shareAll, () -> edit.shareAll ^= true);
    }

    // ---- Tryby: co w ogóle działa na serwerze ----

    private void modes() {
        int c3 = (m.w - 24) / 3, wide = m.w - 16;
        m.tip("Zostają same bloki i bitwy. Bez Respectu, mobów, bossów, ustawek i reszty.", "Only blocks and battles stay. No Respect, mobs, bosses, meetups and so on.");
        toggle(l, 0, wide, tr("Tryb prosty (same bloki, reszta wyłączona): ", "Simple mode (blocks only, the rest is off): "), () -> edit.simple, () -> { edit.simple ^= true; m.rebuild(); });
        Object[][] t = {
            {tr("Respect i tytuły: ", "Respect and titles: "), (BooleanSupplier) () -> edit.ranks, (Runnable) () -> edit.ranks ^= true, tr("Punkty za wygrane, tytuły przy nicku i ranking.", "Points for wins, titles next to names and the leaderboard.")}, {tr("Drzewko: ", "Tree: "), (BooleanSupplier) () -> edit.tree, (Runnable) () -> edit.tree ^= true, tr("Część przedmiotów da się zrobić dopiero po odblokowaniu za Respect. Wymaga włączonego Respectu.", "Some items can be crafted only after you unlock them with Respect. Needs Respect on.")}, {tr("Nether i End: ", "Nether and End: "), (BooleanSupplier) () -> edit.gates, (Runnable) () -> edit.gates ^= true, tr("Żeby wejść do Netheru i Endu, trzeba je najpierw wywalczyć rymami.", "You have to win the Nether and the End with rhymes before you can enter.")},
            {tr("Bossy: ", "Bosses: "), (BooleanSupplier) () -> edit.bosses, (Runnable) () -> edit.bosses ^= true, tr("Bossów ranią tylko rymy. Wyzwanie przenosi ekipę na arenę, gdzie nawijacie po kolei i unikacie ataków.", "Only rhymes hurt bosses. A challenge moves the crew to an arena where you take turns rapping and dodge attacks.")}, {tr("Moby wyzywają: ", "Mobs challenge: "), (BooleanSupplier) () -> edit.mobs, (Runnable) () -> edit.mobs ^= true, tr("Mob czasem zamiast atakować wyzywa na rymy. Nagroda to głowa i 5 razy więcej dropu.", "Mobs sometimes challenge you to rap. The reward is the head and 5 times the drop.")}, {tr("Creeper na głowę: ", "Creeper hat: "), (BooleanSupplier) () -> edit.creeper, (Runnable) () -> edit.creeper ^= true, tr("Pokonanego creepera można nosić na głowie i rzucić nim.", "A beaten creeper can be worn on your head and thrown.")},
            {tr("Ustawki: ", "Meetups: "), (BooleanSupplier) () -> edit.meetups, (Runnable) () -> edit.meetups ^= true, tr("Co jakiś czas scena między graczami z nagrodami dla tych, którzy przyjdą.", "Every now and then a stage between players, with prizes for those who come.")}, {tr("Skrzynki na rymy: ", "Rhyme chests: "), (BooleanSupplier) () -> edit.chests, (Runnable) () -> edit.chests ^= true, tr("Skrzynkę można zamknąć własną zwrotką. Kto chce ją otworzyć, musi ją przebić.", "A chest can be locked with your verse. To open it others must beat it.")}, {tr("Bitwy o stawkę: ", "Stake battles: "), (BooleanSupplier) () -> edit.stakes, (Runnable) () -> edit.stakes ^= true, tr("Pojedynki o serce albo przedmiot, w zakładce Bitwy, Wyzwanie.", "Battles for a heart or an item, in the Battles tab, Challenge.")},
            {tr("Pisanki: ", "Cheat sheets: "), (BooleanSupplier) () -> edit.notes, (Runnable) () -> edit.notes ^= true, tr("Przedmiot z ustawek i mobów. W bitwie każda odkrywa kolejny gotowy wers i rymy do niego, cztery dają całą zwrotkę.", "An item from meetups and mobs. In a battle each one reveals the next ready line and rhymes for it, four make a full verse.")}, {tr("Głos w grze: ", "Voice chat: "), (BooleanSupplier) () -> edit.voice, (Runnable) () -> edit.voice ^= true, tr("Wyłączony: nikt na serwerze nie słyszy innych, zostają same bity.", "Off: nobody on the server hears others, only the beats play.")}};
        if (edit.simple) return;
        for (int i = 0; i < t.length; i++) { m.tip((String) t[i][3], (String) t[i][3]); toggle(l + i % 3 * (c3 + 4), 1 + i / 3, c3, (String) t[i][0], (BooleanSupplier) t[i][1], (Runnable) t[i][2]); }
        m.tip("Od tylu punktów czwórka zabiera bossowi życie. Słabsza go leczy.", "A verse with this many points hurts the boss. A weaker one heals it.");
        rule(l, 5, c3, 10, 90, 1, edit.bossNeed, v -> tr("Próg bossa: ", "Boss target: ") + v, v -> edit.bossNeed = v);
        m.tip("Ile punktów trzeba, żeby przegadać moba.", "Points needed to out-rap a mob.");
        rule(l + c3 + 4, 5, c3, 10, 90, 1, edit.mobNeed, v -> tr("Próg moba: ", "Mob target: ") + v, v -> edit.mobNeed = v);
        m.tip("Szansa, że mob, który cię zauważy, zamiast atakować wyzwie cię na rymy.", "Chance that a mob that spots you challenges you to rap instead of attacking.");
        rule(l + 2 * (c3 + 4), 5, c3, 0, 100, 1, edit.mobChance, v -> tr("Szansa moba: ", "Mob chance: ") + v + "%", v -> edit.mobChance = v);
        m.tip("Co ile mniej więcej pojawia się scena między graczami. Potrzeba co najmniej dwóch osób.", "Roughly how often a stage appears between players. Needs at least two people.");
        rule(l, 6, c3, 5, 120, 5, edit.meetupMinutes, v -> tr("Ustawka co ", "Meetup every ") + v + " min", v -> edit.meetupMinutes = v);
        m.tip("Ile macie na dojście. Gdy są wszyscy, start jest od razu. Kto przyjdzie sam, wygrywa walkowerem.", "Time to get there. It starts at once when everyone is there. Come alone and you win by walkover.");
        rule(l + c3 + 4, 6, c3, 1, 15, 1, edit.arriveMinutes, v -> tr("Dojście: ", "Arrive in: ") + v + " min", v -> edit.arriveMinutes = v);
        m.tip("Ile razy więcej Respectu za coś zrobionego jako pierwszy na serwerze: typ bloku, rodzaj moba albo boss. x1 = bez bonusu.", "How many times more Respect for being first on the server: a block type, a kind of mob or a boss. x1 = no bonus.");
        rule(l + 2 * (c3 + 4), 6, c3, 1, 5, 1, edit.firstBonus, v -> tr("Pierwszy: Respect x", "First: Respect x") + v, v -> edit.firstBonus = v);
        m.tip("Ile zabiera jeden atak bossa na arenie. Zero: boss tylko nawija.", "How much one boss attack takes in the arena. Zero: the boss only raps.");
        rule(l, 7, c3, 0, 20, 1, edit.bossDamage, v -> v == 0 ? tr("Atak bossa: brak", "Boss attack: off") : tr("Atak bossa: ", "Boss attack: ") + v / 2f + tr(" serca", " hearts"), v -> edit.bossDamage = v);
        m.tip("Ile Respectu kosztuje założenie hasła na skrzynkę. Wraca do właściciela, gdy ktoś ją otworzy.", "How much Respect it costs to lock a chest. The owner gets it back when someone opens it.");
        rule(l + c3 + 4, 7, c3, 0, 100, 5, edit.chestCost, v -> tr("Hasło skrzynki: ", "Chest password: ") + v + " R", v -> edit.chestCost = v);
        if (!canEdit) return;
        List<String> names = new ArrayList<>(), ids = new ArrayList<>();
        players(names, ids);
        admin = Math.min(admin, names.size() - 1);
        boolean on = admins().contains(names.get(admin));
        m.tip("Gracz, któremu chcesz dać albo odebrać zarządzanie modem.", "The player you want to give or take mod control.");
        m.select(l, row(8), 180, tr("Admin moda: ", "Mod admin: "), names, List.of(admin), false, i -> admin = i);
        m.tip("Admin moda zmienia zasady serwera i używa zakładki Testy. Nie daje to uprawnień operatora.", "A mod admin can change server rules and use the Tests tab. It does not make them an operator.");
        m.button(l + 184, row(8), 90, () -> on ? tr("Odbierz", "Revoke") : tr("Nadaj", "Grant"), () -> send(Msg.of("test", "op", "admin", "id", "all", "who", ids.get(admin))));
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
        m.tip("Włącza albo zatrzymuje wspólny zegar.", "Starts or stops the shared timer.");
        m.button(l, row(0), cw, () -> on ? "Stop" : "Start", () -> op.accept(on ? "stop" : "start")).active = canEdit;
        m.tip("Zeruje czas i splity.", "Clears the time and splits.");
        m.button(l, row(1), cw, () -> tr("Wyzeruj", "Reset"), () -> op.accept("reset")).active = canEdit;
        m.tip("Chowa zegar z ekranu u wszystkich.", "Hides the timer for everyone.");
        m.button(l, row(2), cw, () -> tr("Schowaj zegar", "Hide the timer"), () -> op.accept("hide")).active = canEdit && shown;
        if (canEdit) {
            m.tip("Nazwij split jak blok, wymiar albo bossa, a zaliczy się sam. Inne zaliczasz klawiszem J.", "Name it after a block, dimension or boss and it completes on its own. Others use the J key.");
            m.input(l, row(4), cw - 50, tr("Nazwa splitu", "Split name"), split, 24, s -> split = s);
            m.tip("Dodaje split do listy.", "Adds the split to the list.");
            m.button(l + cw - 46, row(4), 46, () -> tr("Dodaj", "Add"), () -> { if (split.isBlank()) return; send(Msg.of("run", "op", "add", "name", split)); split = ""; m.rebuild(); });
        }
        if (o == null) return;
        int i = 0;
        for (JsonElement e : o.getAsJsonArray("splits")) {
            String n = e.getAsJsonObject().get("name").getAsString();
            if (canEdit) m.tip("Usuwa ten split.", "Removes this split.");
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
        m.tip("Kogo dotyczą przyciski poniżej.", "Who the buttons below apply to.");
        m.select(l, row(0), cw, tr("Gracz: ", "Player: "), names, List.of(testWho), false, i -> testWho = i);
        m.tip("Którego bloku dotyczą przyciski poniżej i bitwa obok.", "Which block the buttons below and the battle use.");
        m.select(l, row(1), cw, tr("Blok: ", "Block: "), blocks, List.of(testBlock), false, i -> testBlock = i);
        m.tip("Od razu daje wybrany blok temu graczowi.", "Gives this player the chosen block right away.");
        m.button(l, row(2), half, () -> tr("Odblokuj", "Unlock"), () -> op.accept("unlock", ids.get(testBlock)));
        m.tip("Zabiera blok i kasuje próby, jakby gracz nigdy o niego nie walczył.", "Takes the block away and clears all tries for it.");
        m.button(l2, row(2), half, () -> tr("Zablokuj", "Lock"), () -> op.accept("lock", ids.get(testBlock)));
        m.tip("Kasuje graczowi wszystkie cooldowny i nieudane próby.", "Clears all cooldowns and failed tries of the player.");
        m.button(l, row(3), half, () -> tr("Bez cooldownów", "No cooldowns"), () -> op.accept("cooldown", "all"));
        m.tip("Dodaje graczowi 50 Respectu.", "Adds 50 Respect to the player.");
        m.button(l2, row(3), half, () -> "+50 Respect", () -> op.accept("respect", "all"));
        m.tip("Jedno darmowe pole w drzewku, jak za ustawkę.", "One free field in the tree, like from a meetup.");
        m.button(l, row(4), half, () -> tr("Darmowy wybór", "Free pick"), () -> op.accept("pick", "all"));
        m.tip("Kasuje Respect, drzewko i serca gracza.", "Clears the Respect, tree and hearts of the player.");
        m.button(l2, row(4), half, () -> tr("Zeruj Respect", "Reset Respect"), () -> op.accept("reset", "all"));
        m.tip("Daje Pisankę: w bitwie odkrywa gotowy wers i rymy, na ustawce można ją postawić.", "Gives a cheat sheet: it reveals a ready line and rhymes in a battle or can be staked at a meetup.");
        m.button(l, row(5), half, () -> tr("Pisanka", "Cheat sheet"), () -> op.accept("note", "all"));
        m.tip("Daje rozbrojonego creepera do noszenia na głowie i rzucania.", "Gives a defused creeper to wear and throw.");
        m.button(l2, row(5), half, () -> tr("Creeper", "Creeper"), () -> op.accept("creeper", "all"));
        m.tip("Zabiera serce. Po trzech straconych wraca do trzech zdobytych.", "Takes a heart. After three lost it jumps to three gained.");
        m.button(l, row(6), half, () -> tr("Serce w dół", "Heart down"), () -> op.accept("heart", "all"));
        m.tip("Zdejmuje hasło ze skrzynki, na którą patrzy gracz.", "Removes the password from the chest the player looks at.");
        m.button(l2, row(6), half, () -> tr("Zdejmij próg", "Clear chest lock"), () -> op.accept("chest", "all"));
        m.tip("Pokazuje okno, które każdy widzi przy pierwszym wejściu.", "Shows the window everyone sees when they first join.");
        m.button(l, row(7), cw, () -> tr("Informacja o nagrywaniu", "Recording notice"), () -> NoticeScreen.show());

        m.tip("Od razu zaczyna bitwę wszystkich wolnych graczy o blok wybrany z lewej.", "Starts a battle of all free players for the block chosen on the left.");
        m.button(r, row(0), cw, () -> tr("Bitwa wszystkich o wybrany blok", "Battle for everyone, chosen block"), () -> { if (testBlock == 0) testBlock = 1; op.accept("battle", ids.get(testBlock)); m.onClose(); });
        m.tip("Kończy trwającą bitwę wygraną wybranego gracza.", "Ends the running battle with a win for the chosen player.");
        m.button(r, row(1), half, () -> tr("Wygrywa: ", "Winner: ") + names.get(testWho), () -> { op.accept("win", "all"); m.onClose(); });
        m.tip("Przerywa bitwę bez kar.", "Stops the battle with no penalty.");
        m.button(r2, row(1), half, () -> tr("Przerwij bitwę", "Cancel battle"), () -> op.accept("cancel", "all"));
        m.tip("Jaki mob ma przyjść z wyzwaniem.", "Which mob comes with a challenge.");
        m.select(r, row(2), cw - 64, "Mob: ", List.of("zombie", tr("szkielet", "skeleton"), "creeper", "enderman"), List.of(testMob), false, i -> testMob = i);
        m.tip("Stawia moba przed graczem i od razu zaczyna bitwę.", "Puts the mob in front of the player and starts a battle.");
        m.button(r + cw - 60, row(2), 60, () -> tr("Przywołaj", "Summon"), () -> { op.accept("mob", MOBS[testMob]); m.onClose(); });
        m.tip("Jaki boss ma się pojawić.", "Which boss appears.");
        m.select(r, row(3), cw - 64, "Boss: ", List.of("warden", "wither", tr("strażnik", "guardian"), tr("smok", "dragon")), List.of(testBoss), false, i -> testBoss = i);
        m.tip("Stawia bossa i zaczyna walkę. Uwaga, boss jest prawdziwy.", "Puts the boss there and starts the fight. Careful, the boss is real.");
        m.button(r + cw - 60, row(3), 60, () -> tr("Przywołaj", "Summon"), () -> { op.accept("boss", BOSSES[testBoss]); m.onClose(); });
        m.tip("Stawia scenę w pobliżu, nawet gdy jesteś sam.", "Puts up a stage nearby, even when you are alone.");
        m.button(r, row(4), half, () -> tr("Ustawka", "Meetup"), () -> { op.accept("meetup", "all"); m.onClose(); });
        m.tip("Nie czeka na resztę: ustawka zaczyna się z tymi, którzy są na miejscu.", "No more waiting: the meetup starts with those who are there.");
        m.button(r2, row(4), half, () -> tr("Ustawka: już", "Meetup: now"), () -> { op.accept("meetupnow", "all"); m.onClose(); });
        m.tip("Włącza zegar speedruna.", "Starts the speedrun timer.");
        m.button(r, row(5), half, () -> tr("Zegar: start", "Timer: start"), () -> op.accept("run", "all"));
        m.tip("Zeruje zegar speedruna.", "Resets the speedrun timer.");
        m.button(r2, row(5), half, () -> tr("Zegar: wyzeruj", "Timer: reset"), () -> op.accept("runreset", "all"));
        m.tip("Ilu udawanych graczy pokazać w podglądach poniżej.", "How many fake players the previews below show.");
        m.slider(r, row(6), cw, TIER_FILL[1], 1, 8, 1, demo, v -> tr("Podgląd na ilu graczy: ", "Preview player count: ") + (v == 1 ? "solo" : v), v -> demo = v);
        m.tip("Podgląd ekranu VS, tylko u ciebie.", "Preview of the VS screen, only for you.");
        m.button(r, row(7), half, () -> tr("Ekran VS", "VS screen"), () -> { m.onClose(); BattleHud.demo("vs", demo); });
        m.tip("Podgląd ekranu wyników, tylko u ciebie.", "Preview of the results screen, only for you.");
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
