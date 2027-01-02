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

/** Menu pod K. Zakładki: Bloki, Bitwy, Drzewko, Profil, Ustawienia. Ustawienia są w SettingsTab. */
public class MenuScreen extends PanelScreen {
    static final int BLOCKS = 0, BATTLES = 1, TREE = 2, PROFILE = 3, SETTINGS = 4;
    static int tab = BLOCKS;
    private static final int RESULT = 0, HISTORY = 1, COMPARE = 2, CHALLENGE = 3;
    private static int battleSub, row, take, seen = Integer.MIN_VALUE, rival, give, want;
    private static String pinned = "oak", opinion = "", filter = "";
    private static boolean needHistory = true;

    final SettingsTab opts = new SettingsTab(this);
    private String hover;

    public MenuScreen() { super("Minecraft Rhyme Mod"); }

    /** Nowe dane z serwera. Ustawień i pola, w którym ktoś pisze, nie przebudowujemy. */
    static void refresh() {
        if (Minecraft.getInstance().gui.screen() instanceof MenuScreen m && (tab != SETTINGS || SettingsTab.sub == SettingsTab.RUN) && !(m.getFocused() instanceof EditBox)) m.rebuildWidgets();
    }
    /** Otwarta została bitwa z historii. */
    static void openBattle() { battleSub = RESULT; seen = Integer.MIN_VALUE; turn(1); refresh(); }

    private JsonObject battle() { return viewed != null ? viewed : last; }

    @Override protected void init() {
        frame(384, 206);
        begin();
        String[] names = {tr("Bloki", "Blocks"), tr("Bitwy", "Battles"), tr("Drzewko", "Tree"), tr("Profil", "Profile"), tr("Ustawienia", "Settings")};
        String[] about = {tr("Co masz, co jest zablokowane i jaki jest próg.", "What you have, what is locked and the targets."), tr("Wyniki, historia, porównania i wyzwania.", "Results, history, comparisons and challenges."), tr("Craftingi odblokowywane za Respect.", "Craftings unlocked with Respect."), tr("Twoje statystyki, tytuł i najlepsze wersy.", "Your stats, title and best lines."), tr("Mikrofon, dźwięk, wygląd i zasady serwera.", "Microphone, sound, look and server rules.")};
        int tw = 60, tx = x0 + w - 5 * (tw + 2) - 3;
        for (int i = 0; i < names.length; i++) {
            int k = i, x = tx + i * (tw + 2), y = top - 17;
            tip = about[i];
            head.add(custom(x, y, tw, 14, names[i], () -> go(k), (g, hot) -> {
                field(g, x, y, tw, 14, k == tab, hot, true);
                center(g, font, names[k], x + tw / 2, y + 3, on(k == tab, true));
            }));
        }
        switch (tab) {
            case BLOCKS -> blocks();
            case BATTLES -> battles();
            case TREE -> tree();
            case SETTINGS -> opts.init();
            default -> {}
        }
        finish();
    }

    private void go(int t) {
        if (t == tab && !(t == BATTLES && viewed != null)) return;
        turn(t > tab ? 1 : -1);
        tab = t;
        openList = null;
        viewed = null;
        rebuildWidgets();
    }

    @Override protected void body(GuiGraphicsExtractor g) {
        switch (tab) {
            case BLOCKS -> drawBlocks(g);
            case BATTLES -> drawBattles(g);
            case TREE -> drawTree(g);
            case PROFILE -> drawProfile(g);
            default -> opts.draw(g);
        }
    }

    // ---- Bloki: tylko podgląd, walczy się patrząc na blok ----

    private static final int CW = 48, CH = 45, COLS = 7;
    private int pad() { return (w - COLS * (CW + 4) + 4) / 2; }

    private void blocks() {
        int n = 0;
        for (BlockTypes.Type t : BlockTypes.ALL.values()) {
            if (!types.containsKey(t.id())) continue;
            int x = x0 + pad() + n % COLS * (CW + 4), y = top + 9 + n++ / COLS * (CH + 5);
            custom(x, y, CW, CH, t.name(settings.ui), () -> { pinned = t.id(); rebuildWidgets(); }, (g, hot) -> cell(g, t, x, y, hot));
        }
        Info i = types.get(pinned);
        if (i == null || !i.rematch()) return;
        String id = pinned;
        tip("Jedna szansa na rewanż. Wygrasz: też masz blok. Przegrasz: podwójny cooldown, a rywal ma podwójny drop.", "One rematch. Win and you get the block too. Lose: double cooldown for you, double drop for them.");
        button(x0 + w - pad() - 110, bottom - 24, 110, () -> tr("Rewanż", "Rematch"), () -> { send(Msg.of("rematch", "id", id)); onClose(); });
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
        String label = t.name(settings.ui);
        big(g, font, label, x + CW / 2f, y + 24, Math.min(1, (CW - 3f) / font.width(label)), mine ? INK : TEXT, true);
        String s = mine ? i.x2() ? tr("masz, x2", "yours, x2") : tr("masz", "yours") : cd > 0 ? time(cd) : tr("próg ", "need ") + i.need();
        center(g, font, s, x + CW / 2, y + 34, mine ? INK : cd > 0 ? RED : TIER[t.tier()]);
        if (!i.first().isEmpty()) crown(g, x + CW - 11, y + (mine ? 3 : 6), me(i.first(), t.id()));
    }
    private static boolean me(String first, String id) { var p = Minecraft.getInstance().player; return p != null && first.equals(p.getGameProfile().name()); }
    /** Mała korona pierwszego właściciela; złota, gdy to ty. */
    private static void crown(GuiGraphicsExtractor g, int x, int y, boolean mine) {
        int c = mine ? FILL : CREAM;
        g.fill(x - 1, y - 1, x + 8, y + 7, INK);
        g.fill(x, y + 4, x + 7, y + 6, c);
        for (int i = 0; i < 7; i += 3) g.fill(x + i, y + (i == 3 ? 0 : 1), x + i + 1, y + 4, c);
        g.fill(x + 1, y + 3, x + 6, y + 4, c);
    }

    private void drawBlocks(GuiGraphicsExtractor g) {
        BlockTypes.Type t = BlockTypes.ALL.get(hover != null ? hover : pinned);
        hover = null;
        Info i = types.get(t.id());
        if (i == null) return;
        String[] tiers = SettingsTab.tiers();
        int x = x0 + pad(), wide = w - 2 * pad(), y = top + 113, cd = i.cooldown();
        g.fill(x, y - 5, x + wide, y - 4, INK);
        text(g, font, t.name(settings.ui), x, y, TEXT);
        text(g, font, tiers[t.tier()], x + font.width(t.name(settings.ui)) + 8, y, TIER[t.tier()]);
        y += 13;
        if (i.open()) y = para(g, t.gate() ? tr("Możesz tam wchodzić.", "You can enter it.") : tr("Masz ten blok.", "You have this block."), x, y, wide, 1, GREEN);
        else if (cd > 0) y = para(g, tr("Cooldown po przegranej: ", "Cooldown after a loss: ") + time(cd), x, y, wide, 1, RED);
        else y = para(g, tr("Próg solo ", "Solo target ") + i.need() + tr(". Żeby zawalczyć, spójrz na ", ". To battle, look at the ") + (t.gate() ? "portal" : tr("blok", "block")) + tr(" i wciśnij R.", " and press R.") + (rules.needWord ? tr(" W tekście musi paść: ", " You must say: ") + t.name(rules.lang) + "." : ""), x, y, wide, 2, TEXT);
        if (i.x2()) y = para(g, tr("Podwójny drop za obronę w rewanżu.", "Double drop for defending a rematch."), x, y, wide, 1, ACC);
        if (!i.first().isEmpty()) y = para(g, tr("Pierwszy na serwerze: ", "First on the server: ") + i.first(), x, y, wide, 1, ACC);
        y = para(g, i.owners().isEmpty() ? tr("Nikt inny go nie ma.", "Nobody else has it.") : tr("Mają go: ", "Owned by: ") + String.join(", ", i.owners()), x, y, wide, 2, DIM);
        if (i.rematch()) para(g, tr("Masz prawo do rewanżu.", "You can ask for a rematch."), x, bottom - 20, wide - 120, 1, ACC);
    }

    // ---- Bitwy ----

    private record Verse(int line, Row row, int y) {}
    private List<Verse> verses = List.of();

    private void battles() {
        tabs(x0 + 8, top + 6, 62, new String[]{tr("Wynik", "Result"), tr("Historia", "History"), "A / B", tr("Wyzwanie", "Challenge")}, new String[]{tr("Ostatnia bitwa: teksty, punkty, odsłuch i głosy.", "The last battle: lyrics, points, playback and votes."), tr("Wszystkie bitwy na serwerze, odkąd na nim grasz.", "All battles on the server since you first joined."), tr("Posłuchaj dwóch zwrotek i powiedz, która lepsza. Pomaga dostroić ocenę.", "Listen to two verses and say which is better. It helps tune the scoring."), tr("Wyzwij kogoś na bitwę o serce albo przedmiot.", "Challenge someone to a battle for a heart or an item.")}, battleSub, i -> { battleSub = i; if (i == HISTORY) needHistory = true; if (i == RESULT) viewed = null; });
        switch (battleSub) {
            case HISTORY -> history();
            case COMPARE -> compare();
            case CHALLENGE -> challenge();
            default -> result();
        }
    }

    private static boolean flag(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
    private static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }

    private void result() {
        verses = List.of();
        JsonObject o = battle();
        if (o == null) return;
        JsonArray rows = o.getAsJsonArray("rows");
        int win = o.get("result").getAsInt(), n = rows.size(), lw = 118, rx = x0 + lw + 18, rw = w - lw - 26, no = o.get("no").getAsInt();
        if (seen != no) { // nowa bitwa: pokaż zwycięzcę i jego najlepszą czwórkę
            row = Math.max(0, win);
            take = rows.get(row).getAsJsonObject().get("best").getAsInt();
            opinion = "";
        }
        seen = no;
        row = Math.min(row, n - 1);
        boolean edit = flag(o, "edit"), ask = !str(o, "ask").isEmpty();
        int list = bottom - (edit || ask ? 62 : 24) - (top + 45), rh = Math.min(24, list / n);
        for (int i = 0; i < n; i++) {
            int k = i, y = top + 45 + i * rh;
            JsonObject r = rows.get(i).getAsJsonObject();
            custom(x0 + 8, y, lw, rh - 2, str(r, "name"), () -> { row = k; take = r.get("best").getAsInt(); rebuildWidgets(); }, (g, hot) -> {
                int s = Math.min(15, rh - 7), ty = y + (rh - 3 - 7) / 2;
                field(g, x0 + 8, y, lw, rh - 3, k == row, hot, true);
                if (k == win) g.fill(x0 + 9, y + 1, x0 + 12, y + rh - 4, OLIVE);
                face(g, str(r, "uuid"), x0 + 15, y + (rh - 3 - s) / 2, s, INK);
                String t = r.get("total").getAsString();
                text(g, font, cut(font, str(r, "name"), lw - s - 20 - font.width(t)), x0 + 20 + s, ty, k == row ? INK : side(k));
                text(g, font, t, x0 + 4 + lw - font.width(t), ty, on(k == row, true));
            });
        }
        int by = bottom - 21;
        if (ask) { // ktoś zaproponował zmianę wyniku, czeka na zgodę wszystkich
            String left = " (" + o.get("agree").getAsInt() + "/" + o.get("of").getAsInt() + ")";
            tip("Ktoś zaproponował zmianę wyniku. Wejdzie, gdy zgodzą się wszyscy.", "Someone proposed changing the result. It applies once everyone agrees.");
            button(x0 + 8, by, lw, () -> (flag(o, "agreed") ? tr("Czeka na innych", "Waiting for others") : tr("Zgadzam się", "I agree")) + left, () -> send(Msg.of("agree"))).active = !flag(o, "agreed");
        } else if (edit) {
            boolean solo = n == 1, grant = win != row;
            tip("Mod źle ocenił? Zaproponuj inny wynik. Inni gracze muszą się zgodzić.", "Did the mod get it wrong? Propose another result. The other players must agree.");
            button(x0 + 8, by, lw, () -> solo ? grant ? tr("Zalicz mimo to", "Pass anyway") : tr("Nie zaliczaj", "Fail it") : grant ? tr("Daj wygraną", "Give the win") : tr("Nikt nie wygrywa", "Nobody wins"), () -> send(Msg.of("verdict", "r", grant ? row : -1)));
        }
        if (flag(o, "rematch")) tip("Jedna szansa na rewanż. Wygrasz: też masz blok. Przegrasz: podwójny cooldown, a rywal ma podwójny drop.", "One rematch. Win and you get the block too. Lose: double cooldown for you, double drop for them.");
        if (flag(o, "rematch")) button(x0 + 8, by - 18, lw, () -> tr("Rewanż", "Rematch"), () -> { send(Msg.of("rematch", "id", str(o, "type"))); onClose(); });

        JsonObject me = rows.get(row).getAsJsonObject();
        JsonArray takes = me.getAsJsonArray("takes");
        take = Math.min(take, takes.size() - 1);
        int tw = Math.min(80, (rw - (takes.size() - 1) * 3) / takes.size());
        for (int i = 0; i < takes.size(); i++) {
            int k = i, x = rx + i * (tw + 3);
            String s = (takes.size() > 2 ? "" : tr("Czwórka ", "Verse ")) + (i + 1) + ": " + takes.get(i).getAsJsonObject().get("total").getAsInt();
            custom(x, top + 45, tw, 14, s, () -> { take = k; rebuildWidgets(); }, (g, hot) -> {
                field(g, x, top + 45, tw, 14, k == take, hot, true);
                center(g, font, s, x + tw / 2, top + 48, on(k == take, true));
            });
        }
        JsonObject tk = takes.get(take).getAsJsonObject();
        int turn = tk.get("turn").getAsInt();
        List<Verse> vs = new ArrayList<>();
        if (tk.has("lines")) {
            JsonArray ls = tk.getAsJsonArray("lines");
            int y = top + 64;
            boolean mine = RhymeClient.me(str(me, "uuid")), votable = viewed == null && !mine;
            for (int i = 0; i < ls.size() && y < bottom - 58; i++) {
                int line = i, y1 = y;
                for (Row r : rows(font, ls.get(i).getAsString(), marks(tk, i), rw - 30)) { vs.add(new Verse(i, r, y)); y += 10; }
                int y2 = y, votes = tk.getAsJsonArray("votes").get(i).getAsInt();
                custom(rx, y1 - 2, rw, y2 - y1 + 2, ls.get(i).getAsString(), () -> { if (votable) send(Msg.of("vote", "row", row, "take", take, "line", line)); }, (g, hot) -> {
                    if (hot && votable) g.fill(rx, y1 - 2, rx + rw, y2, BG2);
                    for (Verse v : vs) if (v.line == line) rhymed(g, font, v.row, rx + 2, v.y, 1, 0.7 + 0.4 * Math.sin(System.nanoTime() / 3e8 - v.line));
                    if (votes > 0 || hot && votable) { String s = "♥ " + votes; text(g, font, s, rx + rw - 3 - font.width(s), y1, votes > 0 ? RED : DIM); }
                });
                y += 3;
            }
            if (!vs.isEmpty()) {
                JsonObject beat = o;
                tip("Puszcza tę czwórkę razem z bitem.", "Plays this verse together with the beat.");
                button(rx, by, 88, () -> Takes.playing(no, turn) ? "Stop" : tr("Odsłuchaj", "Listen"), () -> { if (Takes.playing(no, turn)) Audio.stop(); else Takes.listen(no, turn, beat); });
            }
        }
        verses = vs;
        tip("Otwiera folder z bitwami zapisanymi na twoim dysku.", "Opens the folder with battles saved on your disk.");
        button(rx + rw - 100, by, 100, () -> tr("Folder nagrań", "Recordings"), SettingsTab::folder);
        input(rx, by - H, rw - 58, tr("Co nie gra w tej ocenie?", "What's off about this score?"), opinion, 500, s -> opinion = s);
        tip("Zapisuje twoją opinię przy tej bitwie. Posłuży do poprawiania oceny.", "Saves your feedback next to this battle. It is used to improve the scoring.");
        button(rx + rw - 55, by - H, 55, () -> tr("Wyślij", "Send"), () -> { if (opinion.isBlank()) return; send(Msg.of("feedback", "no", no, "text", opinion)); opinion = ""; rebuildWidgets(); });
    }

    private void drawResult(GuiGraphicsExtractor g) {
        JsonObject o = battle();
        if (o == null) { center(g, font, tr("Tu pojawi się ostatnia bitwa: teksty, odsłuch, głosy i rewanż.", "Your last battle shows up here: lyrics, playback, votes and rematch."), width / 2, top + 90, DIM); return; }
        JsonArray rows = o.getAsJsonArray("rows");
        int win = o.get("result").getAsInt(), lw = 118, rx = x0 + lw + 18, rw = w - lw - 26;
        String b = o.has("at") ? date(o.get("at").getAsLong()) : Beats.ALL.get(o.get("beat").getAsInt()).name() + " " + o.get("bpm").getAsInt() + " BPM";
        item(g, str(o, "item"), x0 + 8, top + 24);
        String s = str(o, "block") + ": " + (win < 0 ? rows.size() == 1 ? tr("nie zaliczone", "not passed") : tr("nikt nie wygrywa", "nobody wins") : rows.size() == 1 ? tr("zaliczone", "passed") : tr("wygrywa ", "won by ") + str(rows.get(win).getAsJsonObject(), "name"))
            + (o.get("need").getAsInt() > 1 ? tr(", próg ", ", target ") + o.get("need").getAsInt() : "");
        text(g, font, cut(font, s, w - 46 - font.width(b)), x0 + 29, top + 28, win < 0 ? TEXT : GREEN);
        text(g, font, b, x0 + w - 8 - font.width(b), top + 28, DIM);
        if (!str(o, "ask").isEmpty()) para(g, tr("Propozycja: ", "Proposed: ") + str(o, "ask"), x0 + 8, bottom - 54, lw, 3, ACC);
        else if (flag(o, "edit")) para(g, rows.size() == 1 ? tr("Zmiana za zgodą całego serwera.", "Needs the whole server to agree.") : tr("Zmiana za zgodą wszystkich z bitwy.", "Changes need consent of all rappers."), x0 + 8, bottom - (flag(o, "rematch") ? 60 : 43), lw, 2, DIM);
        if (row >= rows.size()) return;
        JsonObject r = rows.get(row).getAsJsonObject(), tk = r.getAsJsonArray("takes").get(Math.min(take, r.getAsJsonArray("takes").size() - 1)).getAsJsonObject();
        int y = verses.isEmpty() ? top + 64 : verses.getLast().y + 14;
        if (!tk.has("lines")) { para(g, tr("Ta osoba nie udostępnia swoich nawijek.", "This player doesn't share their verses."), rx + 2, y, rw - 4, 2, DIM); return; }
        if (verses.isEmpty()) { text(g, font, tr("Nic nie było słychać.", "Nothing was heard."), rx + 2, y, DIM); y += 12; }
        for (String k : wrap(font, (flag(r, "word") ? "" : tr("Nie padło wymagane słowo. ", "The required word is missing. ")) + str(tk, "comment"), rw - 4)) { if (y > bottom - 51) break; text(g, font, k, rx + 2, y, DIM); y += 10; }
        if (y < bottom - 52 && viewed == null) text(g, font, RhymeClient.me(str(r, "uuid")) ? tr("Na swoje wersy się nie głosuje.", "You can't vote for your own lines.") : tr("Kliknij wers, żeby na niego zagłosować.", "Click a line to vote for it."), rx + 2, bottom - 51, DIM);
    }

    private static String date(long ms) { return java.time.format.DateTimeFormatter.ofPattern("d.MM HH:mm").format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())); }

    // Historia

    private void history() {
        if (needHistory) { needHistory = false; send(Msg.of("history", "who", filter, "page", 0)); }
        JsonObject h = history;
        if (h == null) return;
        List<String> names = new ArrayList<>(List.of(tr("wszyscy", "everyone"))), ids = new ArrayList<>(List.of(""));
        for (JsonElement e : h.getAsJsonArray("players")) { names.add(str(e.getAsJsonObject(), "name")); ids.add(str(e.getAsJsonObject(), "uuid")); }
        int page = h.get("page").getAsInt(), pages = h.get("pages").getAsInt(), y = top + 45;
        tip("Pokazuje tylko bitwy wybranego gracza.", "Shows only battles of the chosen player.");
        select(x0 + 8, top + 25, 170, tr("Gracz: ", "Player: "), names, List.of(Math.max(0, ids.indexOf(filter))), false, i -> { filter = ids.get(i); send(Msg.of("history", "who", filter, "page", 0)); });
        button(x0 + w - 108, top + 25, 20, () -> "<", () -> { turn(-1); send(Msg.of("history", "who", filter, "page", page - 1)); }).active = page > 0;
        button(x0 + w - 28, top + 25, 20, () -> ">", () -> { turn(1); send(Msg.of("history", "who", filter, "page", page + 1)); }).active = page < pages - 1;
        for (JsonElement e : h.getAsJsonArray("rows")) {
            JsonObject o = e.getAsJsonObject();
            int ry = y;
            custom(x0 + 8, ry, w - 16, 18, str(o, "block"), () -> send(Msg.of("open", "no", o.get("no").getAsInt())), (g, hot) -> {
                field(g, x0 + 8, ry, w - 16, 18, false, hot, true);
                item(g, str(o, "item"), x0 + 11, ry + 1);
                text(g, font, cut(font, str(o, "block"), 62), x0 + 31, ry + 5, TEXT);
                text(g, font, date(o.get("at").getAsLong()), x0 + 98, ry + 5, DIM);
                int x = x0 + 162, end = x0 + w - 12;
                JsonArray n = o.getAsJsonArray("names");
                for (int i = 0; i < n.size(); i++) {
                    String s = n.get(i).getAsString() + " " + o.getAsJsonArray("totals").get(i).getAsInt();
                    if (x + font.width(s) > end - 12 && i < n.size() - 1 || x + font.width(s) > end) { text(g, font, "+" + (n.size() - i), x, ry + 5, DIM); break; }
                    text(g, font, s, x, ry + 5, i == o.get("result").getAsInt() ? GREEN : n.size() == 1 ? RED : TEXT);
                    x += font.width(s) + 8;
                }
            });
            y += 21;
        }
    }

    private void drawHistory(GuiGraphicsExtractor g) {
        if (history == null) return;
        center(g, font, history.get("page").getAsInt() + 1 + " / " + history.get("pages").getAsInt(), x0 + w - 58, top + 29, TEXT);
        if (history.getAsJsonArray("rows").isEmpty()) center(g, font, tr("Jeszcze nie ma tu żadnej bitwy.", "No battles here yet."), x0 + w / 2, top + 90, DIM);
    }

    // A/B: która czwórka lepsza, na ślepo

    private void compare() {
        int cw = (w - 26) / 2, by = bottom - 21;
        tip("Dwie losowe zwrotki z historii, bez punktów.", "Two random verses from the history, without points.");
        button(x0 + w - 108, top + 5, 100, () -> pair == null ? tr("Losuj parę", "Draw a pair") : tr("Następna para", "Next pair"), () -> { Audio.stop(); turn(1); send(Msg.of("pair")); });
        JsonObject p = pair;
        if (p == null) return;
        for (int i = 0; i < 2; i++) {
            JsonObject o = p.getAsJsonObject(i == 0 ? "a" : "b");
            int x = x0 + 8 + i * (cw + 10), no = o.get("no").getAsInt(), turn = o.get("turn").getAsInt();
            tip("Puszcza tę zwrotkę z bitem.", "Plays this verse with the beat.");
            button(x + cw - 84, top + 26, 80, () -> Takes.playing(no, turn) ? "Stop" : tr("Odsłuchaj", "Listen"), () -> { if (Takes.playing(no, turn)) Audio.stop(); else Takes.listen(no, turn, o); });
        }
        if (compared != null) return;
        String[] n = {tr("Lepsza A", "A is better"), tr("Równo", "Equal"), tr("Lepsza B", "B is better")};
        int bw = (w - 24) / 3, pick[] = {0, 2, 1};
        for (int i = 0; i < 3; i++) {
            int k = i;
            button(x0 + 8 + i * (bw + 4), by, bw, () -> n[k], () -> {
                JsonObject a = p.getAsJsonObject("a"), b = p.getAsJsonObject("b");
                send(Msg.of("compare", "noA", a.get("no").getAsInt(), "turnA", a.get("turn").getAsInt(), "noB", b.get("no").getAsInt(), "turnB", b.get("turn").getAsInt(), "pick", pick[k]));
            });
        }
    }

    private void drawCompare(GuiGraphicsExtractor g) {
        if (pair == null) { para(g, tr("Dostajesz dwie nawijki z historii, bez nicków i punktów. Posłuchaj, przeczytaj i wybierz lepszą. Wybory zapisują się na serwerze i na nich będzie strojona ocena moda.", "You get two verses from history, without names or scores. Listen, read and pick the better one. Your picks are saved on the server and will be used to tune the judge."), x0 + 30, top + 70, w - 60, 6, DIM); return; }
        int cw = (w - 26) / 2;
        for (int i = 0; i < 2; i++) {
            JsonObject o = pair.getAsJsonObject(i == 0 ? "a" : "b");
            int x = x0 + 8 + i * (cw + 10), y = top + 48;
            box(g, x, top + 23, cw, bottom - top - 50, 1, 1, BG2);
            big(g, font, i == 0 ? "A" : "B", x + 7, top + 27, 2, ACC, false);
            item(g, str(o, "item"), x + 24, top + 26);
            text(g, font, cut(font, tr(str(o, "pl"), str(o, "en")), cw - 130), x + 43, top + 31, DIM);
            JsonArray ls = o.getAsJsonArray("lines");
            for (int k = 0; k < ls.size(); k++) {
                for (Row r : rows(font, ls.get(k).getAsString(), compared == null ? null : marks(o, k), cw - 12)) { if (y > bottom - 50) break; rhymed(g, font, r, x + 6, y, 1, 0.8); y += 10; }
                y += 2;
            }
            if (compared != null) { String s = str(o, "name") + ": " + compared.get(i == 0 ? "a" : "b").getAsInt(); text(g, font, s, x + 6, bottom - 38, GREEN); }
        }
        if (compared != null) center(g, font, tr("Zapisane. Punkty przy nickach dał mod.", "Saved. The scores next to the names are from the mod."), x0 + w / 2, bottom - 17, DIM);
    }

    // Wyzwanie o serce albo przedmiot

    private final List<String> rivals = new ArrayList<>(), rivalIds = new ArrayList<>();

    private void challenge() {
        rivals.clear();
        rivalIds.clear();
        if (!rules.stakes || rules.simple) return;
        minecraft.getConnection().getOnlinePlayers().stream().filter(i -> !RhymeClient.me(i.getProfile().id().toString())).sorted(Comparator.comparing(i -> i.getProfile().name())).forEach(i -> { rivals.add(i.getProfile().name()); rivalIds.add(i.getProfile().id().toString()); });
        if (rivals.isEmpty()) return;
        rival = Math.min(rival, rivals.size() - 1);
        int x = x0 + 40, cw = w - 80;
        tip("Kogo wyzywasz. Musi się zgodzić.", "Who you challenge. They have to agree.");
        select(x, top + 78, cw, tr("Z kim: ", "Against: "), rivals, List.of(rival), false, i -> rival = i);
        tip("Co tracisz, jeśli przegrasz.", "What you lose if they win.");
        select(x, top + 78 + H, cw, tr("Stawiam: ", "I put up: "), List.of(tr("serce", "a heart"), tr("to, co trzymam w ręce", "the item in my hand")), List.of(give), false, i -> give = i);
        tip("Co dostajesz, jeśli wygrasz.", "What you get if you win.");
        select(x, top + 78 + 2 * H, cw, tr("Chcę: ", "I want: "), List.of(tr("serce", "a heart"), tr("to, co trzyma w ręce", "the item in their hand")), List.of(want), false, i -> want = i);
        tip("Wysyła wyzwanie. Druga strona ma 30 sekund na odpowiedź.", "Sends the challenge. The other side has 30 seconds to answer.");
        button(x, top + 78 + 3 * H + 4, cw, () -> tr("Wyzwij na bitwę", "Challenge"), () -> { send(Msg.of("stake", "who", rivalIds.get(rival), "give", give == 1 ? "item" : "heart", "take", want == 1 ? "item" : "heart")); onClose(); });
    }

    private void drawChallenge(GuiGraphicsExtractor g) {
        if (!rules.stakes || rules.simple) { center(g, font, tr("Bitwy o stawkę są wyłączone na tym serwerze.", "Stake battles are off on this server."), x0 + w / 2, top + 90, DIM); return; }
        int y = para(g, tr("Bitwa o serce albo przedmiot. Zwycięzca bierze obie stawki, a druga strona musi się zgodzić. Serca liczą się najwyżej do 3 w górę i 3 w dół.", "A battle for a heart or an item. The winner takes both stakes and the other side has to agree. Hearts go up or down by 3 at most."), x0 + 40, top + 32, w - 80, 4, TEXT);
        if (rivals.isEmpty()) text(g, font, tr("Nie ma tu nikogo innego.", "There is nobody else here."), x0 + 40, y + 8, DIM);
    }

    private void drawBattles(GuiGraphicsExtractor g) {
        switch (battleSub) {
            case HISTORY -> drawHistory(g);
            case COMPARE -> drawCompare(g);
            case CHALLENGE -> drawChallenge(g);
            default -> drawResult(g);
        }
    }

    // ---- Drzewko ----

    private record Node(String id, int branch, int cost, String after, String pl, String en, List<String> items, String icon, boolean open) {}
    private List<Node> nodes() { return profile == null ? List.of() : profile.getAsJsonArray("tree").asList().stream().map(e -> Msg.GSON.fromJson(e, Node.class)).toList(); }
    private int free() { PlayerData.Stats s = Msg.GSON.fromJson(profile.get("stats"), PlayerData.Stats.class); return s.respect - s.spent; }
    private Node pointed;

    private void tree() {
        List<Node> all = nodes();
        if (all.isEmpty()) return;
        int cols = 4, cw = (w - 16 - (cols - 1) * 8) / cols, rows = 1;
        for (int b = 0; b < cols; b++) { int k = b; rows = Math.max(rows, (int) all.stream().filter(n -> n.branch == k).count()); }
        int step = Math.min(40, (bottom - top - 80) / rows), h = step - 6, free = free(), picks = profile.get("picks").getAsInt();
        int[] at = new int[cols];
        for (Node n : all) {
            int b = Math.clamp(n.branch, 0, cols - 1), x = x0 + 8 + b * (cw + 8), i = at[b]++, y = top + 38 + i * step;
            boolean ready = n.after.isEmpty() || all.stream().anyMatch(a -> a.id.equals(n.after) && a.open), can = !n.open && (picks > 0 || n.branch != 3 && ready && free >= n.cost);
            custom(x, y, cw, h, tr(n.pl, n.en), () -> { if (can) send(Msg.of("tree", "id", n.id)); }, (g, hot) -> {
                if (hot) pointed = n;
                if (i > 0 && n.branch != 3) g.fill(x + cw / 2 - 1, y - 6, x + cw / 2 + 1, y, INK); // łącznik z poprzednim polem
                box(g, x, y, cw, h, 1, can || hot ? 2 : 0, n.open ? OLIVE : hot ? HOT : can ? FILL : BG2);
                int dark = n.open || can && !hot ? INK : TEXT;
                item(g, n.icon, x + 3, y + (h - 16) / 2);
                List<String> t = wrap(font, tr(n.pl, n.en), cw - 24);
                String c = n.open ? tr("masz", "yours") : n.branch == 3 ? tr("z ustawki", "meetup") : n.cost + "";
                if (h >= 30 && t.size() > 1) { text(g, font, cut(font, t.get(0), cw - 23), x + 21, y + 3, dark); text(g, font, cut(font, t.get(1), cw - 23), x + 21, y + 12, dark); text(g, font, c, x + 21, y + 22, n.open || can && !hot ? INK : DIM); }
                else { text(g, font, cut(font, tr(n.pl, n.en), cw - 23), x + 21, y + h / 2 - 9, dark); text(g, font, c, x + 21, y + h / 2 + 1, n.open || can && !hot ? INK : DIM); }
            });
        }
    }

    private void drawTree(GuiGraphicsExtractor g) {
        List<Node> all = nodes();
        if (all.isEmpty()) { center(g, font, tr("Drzewko jest wyłączone na tym serwerze.", "The tree is off on this server."), x0 + w / 2, top + 90, DIM); return; }
        int cw = (w - 40) / 4, picks = profile.get("picks").getAsInt();
        String s = tr("Respect do wydania: ", "Respect to spend: ") + free() + (picks > 0 ? tr("   Darmowe wybory: ", "   Free picks: ") + picks : "");
        text(g, font, s, x0 + 8, top + 8, ACC);
        String[] b = {tr("Narzędzia", "Tools"), tr("Walka", "Combat"), tr("Magia i podróże", "Magic and travel"), tr("Tylko z ustawek", "Meetups only")};
        for (int i = 0; i < 4; i++) center(g, font, cut(font, b[i], cw), x0 + 8 + i * (cw + 8) + cw / 2, top + 25, DIM);
        g.fill(x0 + 8, bottom - 37, x0 + w - 8, bottom - 36, INK);
        if (pointed == null) para(g, tr("Te przedmioty można robić dopiero po odblokowaniu pola. Respect na koncie rankingu od tego nie spada. To szkic: host może zmienić pola w config/rymcraft-drzewko.json.", "These items can be crafted only after you unlock their field. Spending doesn't lower your rank. This is a draft: the host can edit it in config/rymcraft-drzewko.json."), x0 + 8, bottom - 32, w - 16, 3, DIM);
        else {
            int x = x0 + 8;
            for (String i : pointed.items) { item(g, "minecraft:" + i, x, bottom - 33); x += 18; }
            text(g, font, pointed.open ? tr("Odblokowane.", "Unlocked.") : pointed.branch == 3 ? tr("Tylko za darmowy wybór z ustawki.", "Only with a free pick from a meetup.") : tr("Koszt: ", "Cost: ") + pointed.cost + " Respect" + (pointed.after.isEmpty() || all.stream().anyMatch(a -> a.id.equals(pointed.after) && a.open) ? "" : tr(", najpierw: ", ", first: ") + all.stream().filter(a -> a.id.equals(pointed.after)).map(a -> tr(a.pl, a.en)).findFirst().orElse("")), x0 + 8, bottom - 14, TEXT);
        }
        pointed = null;
    }

    // ---- Profil ----

    private void drawProfile(GuiGraphicsExtractor g) {
        JsonObject o = profile;
        if (o == null || minecraft.player == null) return;
        PlayerData.Stats s = Msg.GSON.fromJson(o.get("stats"), PlayerData.Stats.class);
        int lw = 150, rx = x0 + lw + 18, rw = w - lw - 26, l = x0 + 8, y = top + 8;
        boolean rank = rules.ranks && !rules.simple;
        face(g, minecraft.player.getUUID().toString(), l + 1, top + 10, 32, INK);
        text(g, font, cut(font, minecraft.player.getGameProfile().name(), lw - 42), l + 42, top + 10, ACC);
        long open = types.values().stream().filter(Info::open).count();
        if (rank) {
            int next = Ranks.next(s.respect);
            text(g, font, cut(font, Ranks.title(Ranks.level(s.respect), settings.ui), lw - 42), l + 42, top + 20, TEXT);
            text(g, font, "Respect " + s.respect + (next > 0 ? "/" + next : ""), l + 42, top + 30, DIM);
            bar(g, l + 43, top + 41, lw - 44, 3, next > 0 ? s.respect / (double) next : 1, FILL);
        }
        int hearts = o.get("hearts").getAsInt();
        List<String[]> st = new ArrayList<>(List.of(new String[]{tr("Bloki", "Blocks"), open + "/" + types.size()}, new String[]{tr("Bitwy wygrane", "Battles won"), s.duelWins + "/" + s.duels}, new String[]{tr("Solo zaliczone", "Solo passed"), s.soloWins + "/" + s.solos},
            new String[]{tr("Średnia czwórki", "Average verse"), "" + (s.verses == 0 ? 0 : Math.round(s.sum / (double) s.verses)) + " (" + s.verses + ")"}, new String[]{tr("Rekord", "Best"), "" + s.best}));
        if (s.mobs + s.bosses + s.meetups > 0) st.add(new String[]{tr("Moby, bossy, ustawki", "Mob, boss, meetup"), s.mobs + ", " + s.bosses + ", " + s.meetups});
        if (hearts != 0) st.add(new String[]{tr("Serca z bitew", "Hearts from battles"), (hearts > 0 ? "+" : "") + hearts});
        for (int i = 0; i < st.size(); i++) {
            int sy = top + 56 + i * 14;
            g.fill(l, sy - 3, l + lw, sy + 9, i % 2 == 0 ? BG2 : 0);
            text(g, font, st.get(i)[0], l + 4, sy, DIM);
            text(g, font, st.get(i)[1], l + lw - 4 - font.width(st.get(i)[1]), sy, TEXT);
        }
        List<String> first = BlockTypes.ALL.values().stream().filter(t -> types.containsKey(t.id()) && me(types.get(t.id()).first(), t.id())).map(t -> t.name(settings.ui)).toList();
        if (!first.isEmpty()) para(g, tr("Pierwszy na serwerze: ", "First on the server: ") + String.join(", ", first), l + 4, top + 58 + st.size() * 14, lw - 8, (bottom - top - 62 - st.size() * 14) / 10, ACC);
        g.fill(rx - 9, top + 8, rx - 8, bottom - 8, INK);
        BlockTypes.Type bt = BlockTypes.ALL.get(s.bestBlock);
        text(g, font, tr("Najlepsza czwórka", "Best verse") + (s.best > 0 ? ": " + s.best + (bt == null ? "" : ", " + bt.name(settings.ui)) : ""), rx, y, ACC);
        y += 12;
        if (s.bestLines == null || s.bestLines.isEmpty()) y = para(g, tr("Jeszcze nic nie nawinąłeś.", "No verses yet."), rx, y, rw, 1, DIM);
        else for (String k : s.bestLines) for (String part : wrap(font, k, rw)) { if (y > top + 96) break; text(g, font, part, rx, y, TEXT); y += 10; }
        y = lines(g, tr("Twoje wersy z głosami", "Your voted lines"), o.getAsJsonArray("mine"), false, rx, y + 4, rw);
        lines(g, tr("Najlepsze wersy serwera", "Best lines on the server"), o.getAsJsonArray("top"), true, rx, y + 4, rw);
    }

    private int lines(GuiGraphicsExtractor g, String title, JsonArray a, boolean names, int x, int y, int w) {
        if (y > bottom - 26) return y;
        text(g, font, title, x, y, ACC);
        y += 12;
        if (a.isEmpty()) return para(g, tr("Brak. Głosuje się w zakładce Bitwy.", "None yet. Vote in the Battles tab."), x, y, w, 1, DIM);
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            String v = "♥ " + o.get("votes").getAsInt(), who = names ? str(o, "name") + ": " : "";
            List<String> parts = wrap(font, who + str(o, "text"), w - font.width(v) - 6);
            if (y + parts.size() * 10 > bottom - 4) break;
            text(g, font, v, x + w - font.width(v), y, RED);
            for (String p : parts) { text(g, font, p, x, y, TEXT); y += 10; }
            y += 1;
        }
        return y;
    }

    @Override public void tick() { if (tab == SETTINGS) opts.tick(); }
    @Override public void removed() { opts.close(); }
}
