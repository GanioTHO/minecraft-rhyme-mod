package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import rymcraft.*;
import rymcraft.core.Beats;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** Menu pod K. Zakładki: Bloki, Bitwy, Profil, Ustawienia (Moje, Serwer, a dla hosta i opa Testy). */
public class MenuScreen extends Screen {
    static final int BLOCKS = 0, BATTLES = 1, PROFILE = 2, SETTINGS = 3;
    static int tab = BLOCKS;
    private static final int MINE = 0, SERVER = 1, TESTS = 2;
    private static int sub, testBlock, testWho, demo = 2;
    private static String pinned = "oak";
    private static int row, take;
    private static JsonObject seen;
    private static volatile String test = "";
    private static volatile boolean testing;
    private static String loadedModel = settings.model;

    private final Rules edit = Msg.GSON.fromJson(Msg.GSON.toJson(rules), Rules.class);
    private boolean dirty;
    private int idle, tempoIdle, x0, top, w, in;
    private String hover;

    public MenuScreen() { super(Component.literal("Minecraft Rhyme Mod")); }

    /** Nowe dane z serwera. Ustawień nie przebudowujemy, żeby nie wyrwać suwaka spod myszy. */
    static void refresh() {
        if (net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof MenuScreen m && tab != SETTINGS) m.rebuildWidgets();
    }

    private String[] tiers() { return new String[]{tr("Łatwe", "Easy"), tr("Średnie", "Medium"), tr("Trudne", "Hard"), tr("Hardkor", "Hardcore")}; }

    @Override protected void init() {
        w = Math.min(372, width - 12);
        x0 = (width - w) / 2;
        top = Math.max(36, height / 2 - 86);
        in = w - 16;
        String[] names = {tr("Bloki", "Blocks"), tr("Bitwy", "Battles"), tr("Profil", "Profile"), tr("Ustawienia", "Settings")};
        int tw = 66, tx = x0 + w - 4 * (tw + 2) - 3;
        for (int i = 0; i < 4; i++) {
            int k = i;
            int x = tx + i * (tw + 2), y = top - 17;
            custom(x, y, tw, 14, names[i], () -> go(k), (g, hot) -> {
                field(g, x, y, tw, 14, k == tab, hot, true);
                center(g, font, names[k], x + tw / 2, y + 3, on(k == tab, true));
            });
        }
        addOptions = null;
        options.clear();
        switch (tab) {
            case BLOCKS -> blocks();
            case BATTLES -> battles();
            case SETTINGS -> settingsTab();
            default -> {}
        }
        if (addOptions != null) addOptions.run(); // na końcu, żeby rysowała się na wierzchu
    }

    private void go(int t) { tab = t; openList = null; rebuildWidgets(); }

    // ---- Bloki ----

    private static final int CW = 56, CH = 45, COLS = 6;

    private void blocks() {
        int n = 0, pad = (w - COLS * (CW + 4) + 4) / 2;
        for (BlockTypes.Type t : BlockTypes.ALL.values()) {
            int x = x0 + pad + n % COLS * (CW + 4), y = top + 9 + n++ / COLS * (CH + 5);
            custom(x, y, CW, CH, t.name(settings.ui), () -> {
                Info i = types.get(t.id());
                if (i != null && !i.open() && i.cooldown() == 0 && !i.rematch()) { send(Msg.of("rap", "id", t.id())); onClose(); return; }
                pinned = t.id();
                rebuildWidgets();
            }, (g, hot) -> cell(g, t, x, y, hot));
        }
        Info i = types.get(pinned);
        if (i == null || i.open()) return;
        int bw = 110, bx = x0 + w - pad - bw, by = top + 165;
        String id = pinned;
        if (i.rematch()) button(bx, by - 20, bw, () -> tr("Rewanż", "Rematch"), () -> { send(Msg.of("rematch", "id", id)); onClose(); });
        if (i.cooldown() == 0) button(bx, by, bw, () -> tr("Nawijaj solo", "Rap solo"), () -> { send(Msg.of("rap", "id", id)); onClose(); });
    }

    private void cell(GuiGraphicsExtractor g, BlockTypes.Type t, int x, int y, boolean hot) {
        Info i = types.get(t.id());
        if (i == null) return;
        if (hot) hover = t.id();
        int cd = i.cooldown();
        boolean mine = i.open();
        box(g, x, y, CW, CH, 1, hot || t.id().equals(pinned) ? 2 : 0, mine ? OLIVE : hot ? HOT : BG2);
        if (!mine) g.fill(x + 1, y + 1, x + CW - 1, y + 4, TIER_FILL[t.tier()]); // pasek poziomu trudności
        item(g, t.icon(), x + CW / 2 - 8, y + 6);
        center(g, font, cut(font, t.name(settings.ui), CW - 4), x + CW / 2, y + 24, mine ? INK : TEXT);
        String s = mine ? i.x2() ? tr("masz, x2", "yours, x2") : tr("masz", "yours") : cd > 0 ? time(cd) : tr("próg ", "need ") + i.need();
        center(g, font, s, x + CW / 2, y + 34, mine ? INK : cd > 0 ? RED : TIER[t.tier()]);
    }

    private void drawBlocks(GuiGraphicsExtractor g) {
        BlockTypes.Type t = BlockTypes.ALL.get(hover != null ? hover : pinned);
        Info i = types.get(t.id());
        if (i == null) return;
        int pad = (w - COLS * (CW + 4) + 4) / 2, x = x0 + pad, r = x0 + w - pad - 122, y = top + 113, cd = i.cooldown();
        g.fill(x, y - 5, x0 + w - pad, y - 4, INK);
        text(g, font, t.name(settings.ui), x, y, TEXT);
        text(g, font, tiers()[t.tier()], x + font.width(t.name(settings.ui)) + 8, y, TIER[t.tier()]);
        y += 12;
        if (i.open()) y = line(g, tr("Masz ten blok.", "You have this block."), x, y, r - x, GREEN);
        else if (cd > 0) y = line(g, tr("Cooldown po przegranej: ", "Cooldown after a loss: ") + time(cd), x, y, r - x, RED);
        else y = line(g, tr("Zablokowany, próg solo ", "Locked, solo target ") + i.need() + (rules.needWord ? tr(". W tekście musi paść: ", ". You must say: ") + t.name(settings.lang) : ""), x, y, r - x, TEXT);
        if (i.x2()) y = line(g, tr("Podwójny drop za obronę w rewanżu.", "Double drop for defending a rematch."), x, y, r - x, ACC);
        line(g, i.owners().isEmpty() ? tr("Nikt inny go nie ma.", "Nobody else has it.") : tr("Mają go: ", "Owned by: ") + String.join(", ", i.owners()), x, y, r - x, DIM);
        if (i.rematch()) line(g, tr("Masz prawo do rewanżu.", "You can ask for a rematch."), x, top + 176, r - x, ACC);
        hover = null;
    }

    /** Tekst łamany do 3 linijek, zwraca y pod nim. */
    private int line(GuiGraphicsExtractor g, String s, int x, int y, int w, int color) {
        for (String k : wrap(font, s, w).stream().limit(3).toList()) { text(g, font, cut(font, k, w), x, y, color); y += 10; }
        return y + 1;
    }

    // ---- Bitwy ----

    private record Verse(int line, String text, int group, int y, boolean last) {}
    private List<Verse> verses = List.of();

    private void battles() {
        JsonObject o = last;
        if (o == null) { button(x0 + w / 2 - 90, top + 110, 180, () -> tr("Otwórz folder z nagraniami", "Open the recordings folder"), this::folder); return; }
        JsonArray rows = o.getAsJsonArray("rows");
        if (seen == null || seen.get("no").getAsInt() != o.get("no").getAsInt()) { // nowa bitwa: pokaż zwycięzcę i jego najlepszą czwórkę
            row = Math.max(0, o.get("result").getAsInt());
            take = rows.get(row).getAsJsonObject().get("best").getAsInt();
        }
        seen = o;
        int win = o.get("result").getAsInt(), n = rows.size(), rh = Math.min(24, 112 / n), lw = 118, rx = x0 + lw + 18, rw = w - lw - 26, no = o.get("no").getAsInt();
        for (int i = 0; i < n; i++) {
            int k = i, y = top + 28 + i * rh;
            JsonObject r = rows.get(i).getAsJsonObject();
            custom(x0 + 8, y, lw, rh - 2, r.get("name").getAsString(), () -> { row = k; take = r.get("best").getAsInt(); rebuildWidgets(); }, (g, hot) -> {
                int s = Math.min(15, rh - 7), ty = y + (rh - 3 - 7) / 2;
                field(g, x0 + 8, y, lw, rh - 3, k == row, hot, true);
                if (k == win) g.fill(x0 + 9, y + 1, x0 + 12, y + rh - 4, OLIVE);
                face(g, r.get("uuid").getAsString(), x0 + 15, y + (rh - 3 - s) / 2, s, INK);
                String t = r.get("total").getAsString();
                text(g, font, cut(font, r.get("name").getAsString(), lw - s - 20 - font.width(t)), x0 + 20 + s, ty, k == row ? INK : side(k));
                text(g, font, t, x0 + 4 + lw - font.width(t), ty, on(k == row, true));
            });
        }
        int by = top + 166;
        if (o.get("edit").getAsBoolean()) {
            boolean solo = n == 1, give = win != row;
            button(x0 + 8, by, lw, () -> solo ? give ? tr("Zalicz mimo to", "Pass anyway") : tr("Nie zaliczaj", "Fail it") : give ? tr("Daj wygraną", "Give the win") : tr("Nikt nie wygrywa", "Nobody wins"),
                () -> send(Msg.of("verdict", "r", give ? row : -1)));
        }
        if (o.get("rematch").getAsBoolean()) button(x0 + 8, by - 18, lw, () -> tr("Rewanż", "Rematch"), () -> { send(Msg.of("rematch", "id", o.get("type").getAsString())); onClose(); });

        JsonArray takes = rows.get(row).getAsJsonObject().getAsJsonArray("takes");
        take = Math.min(take, takes.size() - 1);
        int tw = Math.min(80, (rw - (takes.size() - 1) * 3) / takes.size());
        for (int i = 0; i < takes.size(); i++) {
            int k = i, x = rx + i * (tw + 3);
            String s = (takes.size() > 2 ? "" : tr("Czwórka ", "Verse ")) + (i + 1) + ": " + takes.get(i).getAsJsonObject().get("total").getAsInt();
            custom(x, top + 28, tw, 14, s, () -> { take = k; rebuildWidgets(); }, (g, hot) -> {
                field(g, x, top + 28, tw, 14, k == take, hot, true);
                center(g, font, s, x + tw / 2, top + 31, on(k == take, true));
            });
        }
        JsonObject tk = takes.get(take).getAsJsonObject();
        int turn = tk.get("turn").getAsInt(), y = top + 48;
        List<Verse> vs = new ArrayList<>();
        JsonArray ls = tk.getAsJsonArray("lines"), gs = tk.getAsJsonArray("groups");
        for (int i = 0; i < ls.size() && y < top + 130; i++) {
            int line = i, y1 = y;
            List<String> ws = wrap(font, ls.get(i).getAsString(), rw - 32);
            for (int j = 0; j < ws.size(); j++, y += 10) vs.add(new Verse(i, ws.get(j), j == ws.size() - 1 && i < gs.size() ? gs.get(i).getAsInt() : -1, y, j == ws.size() - 1));
            int y2 = y;
            boolean mine = minecraft.player != null && rows.get(row).getAsJsonObject().get("uuid").getAsString().equals(minecraft.player.getUUID().toString());
            int votes = tk.getAsJsonArray("votes").get(i).getAsInt();
            custom(rx, y1 - 2, rw, y2 - y1 + 2, ls.get(i).getAsString(), () -> { if (!mine) send(Msg.of("vote", "row", row, "take", take, "line", line)); }, (g, hot) -> {
                if (hot && !mine) g.fill(rx, y1 - 2, rx + rw, y2, BG2);
                for (Verse v : vs) if (v.line == line) rhymed(g, font, v.text, v.group, rx + 2, v.y, 1, 0.7 + 0.4 * Math.sin(System.nanoTime() / 3e8 - v.line));
                if (votes > 0 || hot && !mine) { String s = "♥ " + votes; text(g, font, s, rx + rw - 3 - font.width(s), y1, votes > 0 ? RED : DIM); }
            });
            y += 4;
        }
        verses = vs;
        if (Takes.has(no, turn)) button(rx, by, 90, () -> Audio.isPlaying() ? tr("Stop", "Stop") : tr("Odsłuchaj", "Listen"), () -> { if (Audio.isPlaying()) Audio.stop(); else Takes.play(o, turn); });
        button(rx + rw - 100, by, 100, () -> tr("Folder nagrań", "Recordings"), this::folder);
    }

    private void drawBattles(GuiGraphicsExtractor g) {
        JsonObject o = last;
        if (o == null) { center(g, font, tr("Tu pojawi się ostatnia bitwa: teksty, odsłuch, głosy i rewanż.", "Your last battle shows up here: lyrics, playback, votes and rematch."), width / 2, top + 80, DIM); return; }
        JsonArray rows = o.getAsJsonArray("rows");
        int win = o.get("result").getAsInt(), rx = x0 + 136, rw = w - 144;
        item(g, o.get("item").getAsString(), x0 + 8, top + 7);
        String s = o.get("block").getAsString() + ": " + (win < 0 ? rows.size() == 1 ? tr("nie zaliczone", "not passed") : tr("nikt nie wygrywa", "nobody wins") : tr("bierze ", "goes to ") + rows.get(win).getAsJsonObject().get("name").getAsString())
            + (o.get("need").getAsInt() > 0 ? tr(", próg ", ", target ") + o.get("need").getAsInt() : "");
        text(g, font, s, x0 + 29, top + 11, win < 0 ? TEXT : GREEN);
        String b = Beats.ALL.get(o.get("beat").getAsInt()).name() + " " + o.get("bpm").getAsInt() + " BPM";
        text(g, font, b, x0 + w - 8 - font.width(b), top + 11, DIM);
        if (row >= rows.size()) return;
        JsonObject r = rows.get(row).getAsJsonObject(), tk = r.getAsJsonArray("takes").get(Math.min(take, r.getAsJsonArray("takes").size() - 1)).getAsJsonObject();
        int y = top + 48;
        if (!verses.isEmpty()) y = verses.getLast().y + 14;
        if (verses.isEmpty()) { text(g, font, tr("Nic nie było słychać.", "Nothing was heard."), rx + 2, y, DIM); y += 14; }
        String c = (r.get("word").getAsBoolean() ? "" : tr("Nie padła nazwa bloku. ", "The block name is missing. ")) + tk.get("comment").getAsString();
        for (String k : wrap(font, c, rw - 4)) { if (y > top + 142) break; text(g, font, k, rx + 2, y, DIM); y += 10; }
        boolean me = minecraft.player != null && r.get("uuid").getAsString().equals(minecraft.player.getUUID().toString());
        text(g, font, me ? tr("Na swoje wersy się nie głosuje.", "You can't vote for your own lines.") : tr("Kliknij wers, żeby na niego zagłosować.", "Click a line to vote for it."), rx + 2, top + 154, DIM);
    }

    private void folder() {
        try { java.nio.file.Files.createDirectories(Takes.DIR); } catch (java.io.IOException e) { RhymeMod.LOG.warn("Folder nagrań: {}", e.toString()); }
        com.mojang.blaze3d.Blaze3D.openPath(Takes.DIR);
    }

    // ---- Profil ----

    private void drawProfile(GuiGraphicsExtractor g) {
        JsonObject o = profile;
        if (o == null || minecraft.player == null) return;
        PlayerData.Stats s = Msg.GSON.fromJson(o.get("stats"), PlayerData.Stats.class);
        int lw = 150, rx = x0 + lw + 18, rw = w - lw - 26, l = x0 + 8;
        face(g, minecraft.player.getUUID().toString(), l + 1, top + 10, 32, INK);
        text(g, font, cut(font, minecraft.player.getGameProfile().name(), lw - 42), l + 42, top + 11, ACC);
        long open = types.values().stream().filter(Info::open).count();
        text(g, font, tr("Bloki: ", "Blocks: ") + open + "/" + types.size(), l + 42, top + 24, TEXT);
        bar(g, l + 43, top + 37, lw - 44, 4, types.isEmpty() ? 0 : open / (double) types.size(), FILL);
        String[][] st = {{tr("Bitwy", "Battles"), s.duelWins + "/" + s.duels}, {"Solo", s.soloWins + "/" + s.solos}, {tr("Czwórki", "Verses"), "" + s.verses}, {tr("Średnia", "Average"), "" + (s.verses == 0 ? 0 : Math.round(s.sum / (double) s.verses))}, {tr("Rekord", "Best"), "" + s.best}};
        for (int i = 0; i < st.length; i++) {
            int y = top + 54 + i * 14;
            g.fill(l, y - 3, l + lw, y + 9, i % 2 == 0 ? BG2 : 0);
            text(g, font, st[i][0], l + 4, y, DIM);
            text(g, font, st[i][1], l + lw - 4 - font.width(st[i][1]), y, TEXT);
        }
        BlockTypes.Type bt = BlockTypes.ALL.get(s.bestBlock);
        text(g, font, tr("wygrane / wszystkie", "won / total"), l + 4, top + 126, DIM);
        g.fill(rx - 9, top + 8, rx - 8, top + 182, INK);
        int y = top + 8;
        text(g, font, tr("Najlepsza czwórka", "Best verse") + (s.best > 0 ? ": " + s.best + (bt == null ? "" : ", " + bt.name(settings.ui)) : ""), rx, y, ACC);
        y += 12;
        if (s.bestLines == null || s.bestLines.isEmpty()) { text(g, font, tr("Jeszcze nic nie nawinąłeś.", "No verses yet."), rx, y, DIM); y += 10; }
        else for (String k : s.bestLines) { text(g, font, cut(font, k, rw), rx, y, TEXT); y += 10; }
        y = lines(g, tr("Twoje wersy z głosami", "Your voted lines"), o.getAsJsonArray("mine"), false, rx, y + 5, rw);
        lines(g, tr("Najlepsze wersy serwera", "Best lines on the server"), o.getAsJsonArray("top"), true, rx, y + 5, rw);
    }

    private int lines(GuiGraphicsExtractor g, String title, JsonArray a, boolean names, int x, int y, int w) {
        text(g, font, title, x, y, ACC);
        y += 12;
        if (a.isEmpty()) { text(g, font, tr("Brak. Głosuje się w zakładce Bitwy.", "None yet. Vote in the Battles tab."), x, y, DIM); return y + 10; }
        for (JsonElement e : a) {
            if (y > top + 176) break;
            JsonObject o = e.getAsJsonObject();
            String v = "♥ " + o.get("votes").getAsInt(), who = names ? o.get("name").getAsString() + ": " : "";
            text(g, font, v, x + w - font.width(v), y, RED);
            text(g, font, who, x, y, DIM);
            text(g, font, cut(font, o.get("text").getAsString(), w - font.width(v) - font.width(who) - 6), x + font.width(who), y, TEXT);
            y += 10;
        }
        return y;
    }

    // ---- Ustawienia ----

    private void settingsTab() {
        if (!canEdit && sub == TESTS) sub = MINE;
        String[] names = {tr("Moje", "Mine"), tr("Serwer", "Server"), tr("Testy", "Tests")};
        for (int i = 0; i < (canEdit ? 3 : 2); i++) {
            int k = i, x = x0 + 8 + i * 58;
            custom(x, top + 7, 56, 14, names[i], () -> { sub = k; openList = null; rebuildWidgets(); }, (g, hot) -> {
                field(g, x, top + 7, 56, 14, sub == k, hot, true);
                center(g, font, names[k], x + 28, top + 10, on(sub == k, true));
            });
        }
        int cw = (in - 10) / 2, l = x0 + 8, r = l + cw + 10;
        switch (sub) {
            case SERVER -> server(l, r, cw);
            case TESTS -> tests(l, r, cw);
            default -> mine(l, r, cw);
        }
    }

    private static final int H = 19;

    /** Ustawienia tego gracza, zapisane u niego. */
    private void mine(int l, int r, int cw) {
        int y = top + 28;
        List<String> mics = Audio.microphones(), langs = List.of("polski", "English");
        select(l, y, cw, tr("Mikrofon: ", "Microphone: "), mics.stream().map(m -> m.isEmpty() ? tr("domyślny", "default") : m).toList(), List.of(Math.max(0, mics.indexOf(settings.mic))), false, i -> settings.mic = mics.get(i));
        select(l, y + H, cw, tr("Język rapowania: ", "Rap language: "), langs, List.of(settings.lang.equals("en") ? 1 : 0), false, i -> { settings.lang = i == 1 ? "en" : "pl"; hello(); });
        select(l, y + 2 * H, cw, tr("Język moda: ", "Mod language: "), langs, List.of(settings.ui.equals("en") ? 1 : 0), false, i -> { settings.ui = i == 1 ? "en" : "pl"; hello(); });
        select(l, y + 3 * H, cw, tr("Model głosu: ", "Voice model: "), List.of(tr("szybki, 60 MB", "fast, 60 MB"), tr("normalny, 190 MB", "normal, 190 MB"), tr("dokładny, 570 MB", "accurate, 570 MB")),
            List.of(List.of(Settings.MODELS).indexOf(settings.model)), false, i -> settings.model = Settings.MODELS[i]);
        button(l, y + 4 * H, cw, () -> tr("Test mikrofonu (4 s)", "Test microphone (4 s)"), this::micTest);
        slider(r, y, cw, TIER_FILL[1], 0, 100, 1, Math.round(settings.beatVolume * 100), v -> tr("Głośność bitu: ", "Beat volume: ") + v + "%", v -> settings.beatVolume = v / 100f, false);
        button(r, y + H, cw, () -> Audio.isPlaying() ? "Stop" : tr("Posłuchaj bitu", "Play a beat"), () -> { if (Audio.isPlaying()) Audio.stop(); else preview(edit.pickBeat()); });
        button(r, y + 2 * H, cw, () -> tr("Zapisuj nawijki na dysku: ", "Save verses to disk: ") + yes(settings.saveTakes), () -> settings.saveTakes ^= true);
        button(r, y + 3 * H, cw, () -> tr("Inni mogą cię odsłuchać: ", "Others can replay you: ") + yes(settings.shareTakes), () -> settings.shareTakes ^= true);
        button(r, y + 4 * H, cw, () -> tr("Otwórz folder z nagraniami", "Open the recordings folder"), this::folder);
        button(r, y + 5 * H, cw, () -> tr("Wygląd: ", "Look: ") + (settings.dark ? tr("ciemny", "dark") : tr("jasny", "light")), () -> { settings.dark ^= true; theme(settings.dark); });
    }

    private static String yes(boolean b) { return b ? tr("tak", "yes") : tr("nie", "no"); }

    private void preview(int beat) {
        int bpm = edit.tempo > 0 ? edit.tempo : Beats.ALL.get(beat).bpm();
        POOL.execute(() -> Audio.play(Beats.render(beat, System.nanoTime() & 0xFFFF, bpm, 4), settings.beatVolume));
    }

    /** Zasady wspólne dla wszystkich. Zmienia je host albo op, reszta tylko je widzi. */
    private void server(int l, int r, int cw) {
        String[] p = {tr("Łatwy", "Easy"), tr("Normalny", "Normal"), tr("Hardkor", "Hardcore")};
        int pw = (cw - 4) / 3;
        for (int i = 0; i < 3; i++) {
            int k = i;
            button(l + i * (pw + 2), top + 28, pw, () -> p[k], () -> { edit.preset(k); dirty = true; rebuildWidgets(); }).active = canEdit;
        }
        int half = (cw - 4) / 2, y = top + 28;
        for (int i = 0; i < 4; i++) { // próg i cooldown obok siebie
            int k = i, ry = top + 61 + i * 31;
            slider(l, ry, half, TIER_FILL[i], 0, 100, 1, edit.threshold[k], v -> tr("próg ", "need ") + v, v -> edit.threshold[k] = v, true);
            slider(l + half + 4, ry, half, TIER_FILL[i], 0, 600, 10, edit.cooldown[k], v -> "cooldown " + time(v), v -> edit.cooldown[k] = v, true);
        }
        slider(r, y, cw, TIER_FILL[1], 1, 4, 1, edit.rounds, v -> tr("Czwórek na gracza: ", "Verses per player: ") + v, v -> edit.rounds = v, true);
        slider(r, y + H, cw, TIER_FILL[1], 5, 60, 1, edit.contestSeconds, v -> tr("Czas na wejście: ", "Time to join: ") + v + " s", v -> edit.contestSeconds = v, true);
        slider(r, y + 2 * H, cw, TIER_FILL[1], 3, 60, 1, edit.thinkSeconds, v -> tr("Czas na wymyślanie: ", "Time to think: ") + v + " s", v -> edit.thinkSeconds = v, true);
        slider(r, y + 3 * H, cw, TIER_FILL[1], 59, 140, 1, edit.tempo == 0 ? 59 : edit.tempo, v -> v < 60 ? tr("Tempo: z bitu", "Tempo: from the beat") : tr("Tempo: ", "Tempo: ") + v + " BPM", v -> { edit.tempo = v < 60 ? 0 : v; tempoIdle = 8; }, true);
        List<String> beats = new ArrayList<>(List.of(tr("Miks wszystkich", "Mix of all")));
        for (Beats.Beat b : Beats.ALL) beats.add(b.name() + ", " + b.bpm() + " BPM");
        List<Integer> on = edit.beats.isEmpty() ? List.of(0) : edit.beats.stream().map(b -> b + 1).toList();
        select(r, y + 4 * H, cw - 62, tr("Bity: ", "Beats: "), beats, on, true, i -> {
            if (i == 0) edit.beats.clear();
            else if (!edit.beats.remove((Integer) (i - 1))) { edit.beats.add(i - 1); preview(i - 1); }
            dirty = true;
        }).active = canEdit;
        button(r + cw - 60, y + 4 * H, 60, () -> Audio.isPlaying() ? "Stop" : tr("Posłuchaj", "Play"), () -> { if (Audio.isPlaying()) Audio.stop(); else preview(edit.pickBeat()); });
        button(r, y + 5 * H, cw, () -> tr("Nazwa bloku w tekście: ", "Must say the block: ") + yes(edit.needWord), () -> { edit.needWord ^= true; dirty = true; }).active = canEdit;
        button(r, y + 6 * H, cw, () -> tr("Mod podaje słowo: ", "Mod gives a word: ") + yes(edit.giveRhyme), () -> { edit.giveRhyme ^= true; dirty = true; }).active = canEdit;
    }

    /** Skróty do sprawdzania moda. To samo robi komenda /rymtest. */
    private void tests(int l, int r, int cw) {
        int y = top + 28;
        List<String> blocks = new ArrayList<>(List.of(tr("wszystkie", "all"))), ids = new ArrayList<>(List.of("all")), names = new ArrayList<>(), who = new ArrayList<>();
        for (BlockTypes.Type t : BlockTypes.ALL.values()) { blocks.add(t.name(settings.ui)); ids.add(t.id()); }
        minecraft.getConnection().getOnlinePlayers().stream().sorted(Comparator.comparing(i -> i.getProfile().name())).forEach(i -> { names.add(i.getProfile().name()); who.add(i.getProfile().id().toString()); });
        if (testWho >= who.size()) testWho = 0;
        select(l, y, cw, tr("Blok: ", "Block: "), blocks, List.of(testBlock), false, i -> testBlock = i);
        select(l, y + H, cw, tr("Gracz: ", "Player: "), names, List.of(testWho), false, i -> testWho = i);
        Consumer<String> op = o -> send(Msg.of("test", "op", o, "id", ids.get(testBlock), "who", who.get(testWho)));
        int half = (cw - 4) / 2;
        button(l, y + 2 * H, half, () -> tr("Odblokuj", "Unlock"), () -> op.accept("unlock"));
        button(l + half + 4, y + 2 * H, half, () -> tr("Zablokuj", "Lock"), () -> op.accept("lock"));
        button(l, y + 3 * H, cw, () -> tr("Wyczyść cooldowny i próby", "Clear cooldowns and attempts"), () -> op.accept("cooldown"));
        button(r, y, cw, () -> tr("Uruchom bitwę wszystkich", "Start a battle for everyone"), () -> { if (testBlock == 0) testBlock = 1; op.accept("battle"); onClose(); });
        button(r, y + H, cw, () -> tr("Ustaw wynik: wygrywa ", "Set the result: winner ") + names.get(testWho), () -> { op.accept("win"); onClose(); });
        button(r, y + 2 * H, cw, () -> tr("Przerwij bitwę", "Cancel the battle"), () -> op.accept("cancel"));
        button(r, y + 4 * H, cw, () -> tr("Podgląd na ilu graczy: ", "Preview player count: ") + demo, () -> demo = demo % 8 + 1);
        button(r, y + 5 * H, half, () -> tr("Ekran VS", "VS screen"), () -> { onClose(); BattleHud.demo("vs", demo); });
        button(r + half + 4, y + 5 * H, half, () -> tr("Wyniki", "Results"), () -> { onClose(); BattleHud.demo("result", demo); });
    }

    private void drawSettings(GuiGraphicsExtractor g) {
        int cw = (in - 10) / 2, l = x0 + 8, r = l + cw + 10;
        String who = switch (sub) {
            case SERVER -> canEdit ? tr("dla wszystkich, działa od razu", "for everyone, applies instantly") : tr("zmienia ", "changed by ") + (host.isEmpty() ? tr("operator serwera", "server operators") : host);
            case TESTS -> tr("tylko host i op", "host and operators only");
            default -> tr("tylko u ciebie", "only for you");
        };
        text(g, font, cut(font, who, 180), x0 + w - 8 - Math.min(180, font.width(who)), top + 10, DIM);
        if (sub == TESTS) {
            line(g, tr("To samo komendą: /rymtest odblokuj, zablokuj, cooldown, bitwa, wygrywa, przerwij.", "Same as the command: /raptest unlock, lock, cooldown, battle, win, cancel."), l, top + 110, cw, DIM);
            line(g, tr("Podgląd pokazuje tylko tobie ekran z udawanymi graczami.", "The preview is visible only to you and uses fake players."), r, top + 146, cw, DIM);
            return;
        }
        if (sub == SERVER) {
            String[] names = tiers();
            String[][] ex = {{"oak_log", "dirt", "sand"}, {"stone", "coal_ore", "iron_ore"}, {"gold_ore", "redstone_ore"}, {"diamond_ore"}};
            for (int i = 0; i < 4; i++) {
                int y = top + 51 + i * 31;
                text(g, font, names[i], l, y, TIER[i]);
                for (int k = 0; k < ex[i].length; k++) { // miniatury przykładowych bloków
                    g.pose().pushMatrix();
                    g.pose().translate(l + cw - 10 - k * 11, y - 2);
                    g.pose().scale(0.625f);
                    item(g, "minecraft:" + ex[i][k], 0, 0);
                    g.pose().popMatrix();
                }
            }
            line(g, tr("Bez podanego słowa -20 punktów. Solo to zawsze jedna czwórka.", "Missing the word costs 20 points. Solo is always one verse."), r, top + 164, cw, DIM);
            return;
        }
        bar(g, l, top + 126, cw, 4, Math.sqrt(Math.min(1, Audio.level * 1.4)), OLIVE);
        line(g, !Speech.status.isEmpty() ? Speech.status : test, l, top + 134, cw, TEXT);
        line(g, tr("Bity i tempo bitew ustawia się w zakładce Serwer.", "Battle beats and tempo are in the Server tab."), r, top + 148, cw, DIM);
    }

    // ---- lista rozwijana ----

    private String openList; // etykieta otwartej listy
    private int scroll;
    private Runnable addOptions;
    private final List<AbstractButton> options = new ArrayList<>();

    /** Pole z listą. multi = zaznacza się kilka pozycji, a lista zostaje otwarta. */
    private AbstractButton select(int x, int y, int w, String label, List<String> names, List<Integer> on, boolean multi, IntConsumer pick) {
        String value = on.size() == 1 ? names.get(on.getFirst()) : on.size() + tr(" wybrane", " selected");
        AbstractButton[] b = new AbstractButton[1];
        b[0] = custom(x, y, w, 16, label + value, () -> { openList = label; scroll = 0; rebuildWidgets(); }, (g, hot) -> {
            boolean open = label.equals(openList);
            field(g, x, y, w, 16, false, hot || open, b[0].active);
            text(g, font, label, x + 5, y + 4, DIM);
            text(g, font, cut(font, value, w - font.width(label) - 18), x + 5 + font.width(label), y + 4, on(false, b[0].active));
            for (int i = 0; i < 3; i++) g.fill(x + w - 11 + i, y + 6 + i, x + w - 6 - i, y + 7 + i, b[0].active ? TEXT : DIM); // strzałka
        });
        if (label.equals(openList)) addOptions = () -> {
            int rows = Math.min(9, names.size()), h = rows * 13 + 2, ty = y + 17 + h <= height - 4 ? y + 17 : y - h - 1;
            scroll = Math.clamp(scroll, 0, names.size() - rows);
            for (int i = 0; i < rows; i++) {
                int k = scroll + i, oy = ty + 1 + i * 13;
                boolean first = i == 0, sel = on.contains(k);
                options.add(custom(x, oy, w, 13, names.get(k), () -> { if (!multi) openList = null; pick.accept(k); rebuildWidgets(); }, (g, hot) -> {
                    if (first) { g.nextStratum(); box(g, x - 1, ty - 1, w + 2, h + 2, 1, 2, BG); }
                    if (hot) g.fill(x, oy, x + w, oy + 13, HOT);
                    if (multi) { g.fill(x + 4, oy + 3, x + 11, oy + 10, INK); g.fill(x + 5, oy + 4, x + 10, oy + 9, sel ? FILL : BG2); }
                    else if (sel) g.fill(x, oy, x + 3, oy + 13, FILL);
                    text(g, font, cut(font, names.get(k), w - 20), x + (multi ? 16 : 6), oy + 3, sel ? ACC : TEXT);
                    if (names.size() > rows && first) { int bh = h * rows / names.size(); g.fill(x + w - 3, ty + (h - bh) * scroll / (names.size() - rows), x + w, ty + (h - bh) * scroll / (names.size() - rows) + bh, DIM); }
                }));
            }
        };
        return b[0];
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (openList == null) return super.mouseClicked(e, twice);
        for (AbstractButton b : List.copyOf(options)) if (b.mouseClicked(e, twice)) return true;
        openList = null; // kliknięcie obok zamyka listę
        rebuildWidgets();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (openList == null) return super.mouseScrolled(x, y, dx, dy);
        scroll -= (int) Math.signum(dy);
        rebuildWidgets();
        return true;
    }

    @Override public void onClose() {
        if (openList != null) { openList = null; rebuildWidgets(); } else super.onClose();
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

    // ---- klocki ----

    private interface Draw { void draw(GuiGraphicsExtractor g, boolean hot); }

    private AbstractButton custom(int x, int y, int w, int h, String name, Runnable click, Draw draw) {
        AbstractButton b = new AbstractButton(x, y, w, h, Component.literal(name)) {
            @Override public void onPress(InputWithModifiers in) { click.run(); }
            @Override protected void extractContents(GuiGraphicsExtractor g) { draw.draw(g, active && (isHovered() || isFocused())); }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        };
        return addRenderableWidget(b);
    }

    private AbstractButton button(int x, int y, int w, Supplier<String> label, Runnable click) {
        AbstractButton[] b = new AbstractButton[1];
        return b[0] = custom(x, y, w, 16, label.get(), click, (g, hot) -> {
            boolean act = b[0].active;
            field(g, x, y, w, 16, false, hot, act);
            center(g, font, cut(font, label.get(), w - 8), x + w / 2 + 1, y + 4, on(false, act));
        });
    }

    private void slider(int x, int y, int w, int color, int min, int max, int step, int val, IntFunction<String> label, IntConsumer set, boolean server) {
        AbstractSliderButton s = new AbstractSliderButton(x, y, w, 16, Component.literal(label.apply(val)), (double) (val - min) / (max - min)) {
            private int v() { return min + (int) Math.round(value * (max - min) / step) * step; }
            @Override protected void updateMessage() { setMessage(Component.literal(label.apply(v()))); }
            @Override protected void applyValue() { set.accept(v()); if (server) dirty = true; }
            @Override public void extractWidgetRenderState(GuiGraphicsExtractor g) {
                int x = getX(), y = getY(), w = getWidth(), h = getHeight(), at = (int) Math.round(value * (w - 3));
                boolean hot = active && (isHovered() || isFocused());
                field(g, x, y, w, h, false, hot, active);
                g.fill(x + 1, y + 1, x + Math.max(1, at), y + h - 1, alpha(color, active ? 1 : 0.4));
                g.fill(x + at, y, x + at + 3, y + 4, INK); // uchwyt tylko na brzegach, żeby nie zasłaniał napisu
                g.fill(x + at, y + h - 4, x + at + 3, y + h, INK);
                String s = getMessage().getString();
                center(g, font, cut(font, s, w - 6), x + w / 2, y + 4, active ? TEXT : DIM);
                handleCursor(g);
            }
        };
        s.active = !server || canEdit;
        addRenderableWidget(s);
    }

    @Override public void tick() {
        if (tempoIdle > 0 && --tempoIdle == 0) preview(edit.pickBeat()); // nowe tempo od razu słychać
        if (dirty && ++idle >= 4) { dirty = false; idle = 0; send(Msg.of("rules", "rules", edit)); }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        box(g, x0 - 2, top - 22, w + 4, 214, 2, 4, BG);
        g.fill(x0, top - 20, x0 + w, top, ORANGE); // nagłówek
        g.fill(x0, top, x0 + w, top + 1, INK);
        text(g, font, "Rhyme Mod", x0 + 8, top - 14, CREAM);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        switch (tab) { // najpierw treść, potem przyciski, żeby rozwinięta lista wszystko zakrywała
            case BLOCKS -> drawBlocks(g);
            case BATTLES -> drawBattles(g);
            case PROFILE -> drawProfile(g);
            default -> drawSettings(g);
        }
        super.extractRenderState(g);
    }

    @Override public void removed() {
        if (dirty) send(Msg.of("rules", "rules", edit));
        settings.save();
        Audio.stop();
        if (!settings.model.equals(loadedModel)) { loadedModel = settings.model; loadVoice(); }
    }

    @Override public boolean isPauseScreen() { return false; }
}
