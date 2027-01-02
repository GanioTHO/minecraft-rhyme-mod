package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.*;
import rymcraft.*;
import static rymcraft.client.RhymeClient.tr;
import static rymcraft.client.Ui.*;

/** Wszystko, co widać w trakcie bitwy: przygotowanie, ekran VS, nawijka, ocena, wyniki. */
final class BattleHud {
    private static final int Y = 8;
    private static volatile JsonObject cur;
    private static volatile long since, beat;
    private static volatile boolean stt;
    /** Ostatnie poziomy mikrofonu do rysowania fali. */
    private static final float[] wave = new float[48];
    private static long waveAt;

    static void clear() { cur = null; }
    static void show(JsonObject o) {
        String t = o.get("t").getAsString();
        since = System.nanoTime();
        beat = t.equals("perform") ? since : 0;
        stt = false;
        Arrays.fill(wave, 0);
        cur = t.equals("clear") ? null : o;
    }
    /** U nawijającego liczymy od momentu, gdy mikrofon i bit naprawdę ruszyły. */
    static void beatStarted() { beat = System.nanoTime(); }
    static void transcribing() { stt = true; }

    /** Podgląd z udawanymi graczami, tylko lokalnie (zakładka Testy). */
    static void demo(String t, int n) {
        Minecraft mc = Minecraft.getInstance();
        List<String> names = new ArrayList<>(), ids = new ArrayList<>();
        String[] fake = {"Ziomek", "MC Kilof", "Creeper", "Dj Enderman", "Zbyszek", "Wiktoria", "Alojzy"};
        for (int i = 0; i < n; i++) { names.add(i == 0 ? mc.player.getGameProfile().name() : fake[i - 1]); ids.add(i == 0 ? mc.player.getUUID().toString() : new UUID(i * 7919L, i * 104729L).toString()); }
        Map<String, Object> o = new HashMap<>(Map.of("t", t, "block", BlockTypes.ALL.get("oak").name(RhymeClient.settings.ui), "item", "minecraft:oak_log", "rematch", false, "seconds", 3.75, "uuids", ids, "names", names));
        if (t.equals("result")) {
            List<Object> rows = new ArrayList<>();
            List<String> lines = List.of("Siedzę pod dębem i mam już swój plan", "siekiera w dłoni, na bicie jestem sam", "rąbię to drewno, aż leci z niego wiór", "a cała ekipa śpiewa ze mną jak chór");
            for (int i = 0; i < n; i++) {
                int s = 82 - i * 9 % 50;
                Object take = Map.of("turn", i, "total", s, "comment", tr("Przykładowy komentarz.", "Sample comment."), "lines", lines, "groups", new int[]{0, 0, 1, 1}, "votes", new int[4]);
                rows.add(Map.ofEntries(Map.entry("total", s), Map.entry("rhymes", s), Map.entry("flow", s - 6), Map.entry("sense", s - 3), Map.entry("punch", -1), Map.entry("name", names.get(i)), Map.entry("uuid", ids.get(i)), Map.entry("word", i != 3), Map.entry("missed", List.of()), Map.entry("best", 0), Map.entry("takes", List.of(take))));
            }
            o.putAll(Map.of("rows", rows, "result", 0, "need", n == 1 ? 50 : 0, "edit", true));
        }
        show(Msg.GSON.toJsonTree(o).getAsJsonObject());
    }

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        int cx = g.guiWidth() / 2;
        String st = !Speech.status.isEmpty() ? Speech.status : RhymeClient.error;
        if (!st.isEmpty()) {
            panel(g, 4, 4, Math.min(f.width(st) + 12, g.guiWidth() - 8), 18, RhymeClient.error.isEmpty() ? FILL : ORANGE);
            text(g, f, cut(f, st, g.guiWidth() - 20), 10, 9, TEXT);
        }
        JsonObject o = cur;
        if (o == null) return;
        double t = (System.nanoTime() - since) / 1e9;
        switch (o.get("t").getAsString()) {
            case "prep" -> prep(g, f, o, cx, t);
            case "vs" -> vs(g, f, o, t);
            case "ask" -> ask(g, f, o, cx, t);
            case "perform" -> perform(g, f, o, cx, mc);
            case "judging" -> judging(g, f, cx, t);
            case "result" -> result(g, f, o, cx, t);
            default -> {}
        }
    }

    private static void prep(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, double t) {
        JsonArray n = o.getAsJsonArray("names"), u = o.getAsJsonArray("uuids"), hints = o.getAsJsonArray("hints");
        boolean can = o.get("contest").getAsBoolean();
        double total = o.get("seconds").getAsDouble(), left = Math.max(0, total - t);
        String b = o.get("block").getAsString(), need = o.get("word").getAsString();
        if (!need.isEmpty()) need = tr("Nawiń słowo: ", "Say the word: ") + need;
        if (!hints.isEmpty()) {
            List<String> h = new ArrayList<>();
            hints.forEach(e -> h.add(e.getAsString()));
            need += (need.isEmpty() ? "" : "  •  ") + tr("wpleć: ", "use: ") + String.join(", ", h);
        }
        int w = 236, x = cx - w / 2, extra = need.isEmpty() ? 0 : 12, half = (n.size() + 1) / 2;
        panel(g, x, Y, w, 62 + extra, can ? ORANGE : FILL);
        if (n.size() <= 2) {
            face(g, u.get(0).getAsString(), x + 9, Y + 11, 24, side(0));
            text(g, f, cut(f, n.get(0).getAsString(), 60), x + 39, Y + 11, side(0));
            if (n.size() == 2) {
                face(g, u.get(1).getAsString(), x + w - 33, Y + 11, 24, side(1));
                String s = cut(f, n.get(1).getAsString(), 60);
                text(g, f, s, x + w - 39 - f.width(s), Y + 11, side(1));
            } else {
                g.fill(x + w - 34, Y + 10, x + w - 8, Y + 36, INK);
                g.fill(x + w - 33, Y + 11, x + w - 9, Y + 35, can ? t % 0.8 < 0.4 ? ORANGE : FILL : BG2);
                center(g, f, can ? "R" : "?", x + w - 21, Y + 19, can ? INK : DIM);
            }
        } else for (int i = 0; i < Math.min(8, n.size()); i++) { // po równo na obie strony bloku
            boolean l = i < half;
            int k = l ? i : i - half;
            if (k < 4) face(g, u.get(i).getAsString(), l ? x + 9 + k * 20 : x + w - 25 - k * 20, Y + 13, 16, side(i));
        }
        item(g, o.get("item").getAsString(), cx - 8, Y + 6);
        center(g, f, b, cx, Y + 25, TEXT);
        String sec = String.valueOf((int) Math.ceil(left));
        int rounds = o.get("rounds").getAsInt();
        center(g, f, can ? tr("Wejdź do bitwy: [R] albo /kontestuj", "Join the battle: [R] or /contest")
            : (rounds > 1 && n.size() > 1 ? tr("Wymyśl ", "Think of ") + rounds + tr(" x 4 wersy", " x 4 lines") : tr("Wymyśl 4 wersy", "Think of 4 lines")) + "  •  " + sec + " s", can ? cx - 10 : cx, Y + 41, can ? RED : DIM);
        if (can) text(g, f, sec, x + w - 21 - f.width(sec) / 2, Y + 41, TEXT);
        if (extra > 0) center(g, f, cut(f, need, w - 14), cx, Y + 53, ACC);
        bar(g, x + 8, Y + 54 + extra, w - 16, 3, left / total, can ? ORANGE : FILL);
    }

    private static void ask(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, double t) {
        double total = o.get("seconds").getAsInt();
        if (t > total) { cur = null; return; }
        int w = 236, x = cx - w / 2;
        panel(g, x, Y, w, 50, FILL);
        face(g, o.get("uuid").getAsString(), x + 9, Y + 10, 24, side(1));
        text(g, f, cut(f, o.get("name").getAsString() + tr(" chce rewanżu", " wants a rematch"), 160), x + 40, Y + 9, TEXT);
        text(g, f, cut(f, o.get("block").getAsString() + tr(": obronisz = podwójny drop", ": defend it = double drop"), w - 48), x + 40, Y + 20, DIM);
        text(g, f, tr("[R] przyjmij", "[R] accept"), x + 40, Y + 31, GREEN);
        item(g, o.get("item").getAsString(), x + w - 25, Y + 27);
        bar(g, x + 8, Y + 43, w - 16, 3, 1 - t / total, FILL);
    }

    // ---- ekran VS ----

    private static final Identifier LEFT = tex("vs_left"), RIGHT = tex("vs_right");
    private static final int TW = 1024, TH = 576;
    private static Model.Simple wide, slim;

    private static Identifier tex(String n) { return Identifier.fromNamespaceAndPath("rymcraft", "textures/gui/" + n + ".png"); }
    /** Dojazd z lekkim przestrzeleniem, jak na sprężynie. */
    private static double back(double x) { x = Math.clamp(x, 0, 1) - 1; return 1 + 2.4 * x * x * x + 1.4 * x * x; }

    private static void vs(GuiGraphicsExtractor g, Font f, JsonObject o, double t) {
        double total = o.get("seconds").getAsDouble();
        if (t > total) { cur = null; return; }
        int gw = g.guiWidth(), gh = g.guiHeight(), cx = gw / 2, cy = gh / 2;
        double in = ease(t / 0.45), out = ease((t - total + 0.5) / 0.5), vis = Math.min(in, 1 - out), away = (1 - in + out * out) * gw * 0.6;
        // tło: dwie połówki wjeżdżają z boków i cały czas lekko się rozsuwają
        double sc = Math.max(gw / (double) TW, gh / (double) TH) * (1.02 + 0.012 * t);
        int w = (int) Math.ceil(TW * sc), h = (int) Math.ceil(TH * sc), c = alpha(-1, vis);
        g.fill(0, 0, gw, gh, alpha(INK, vis * 0.85));
        g.blit(GuiPipeline.TEXTURED, LEFT, cx - w / 2 - (int) away, cy - h / 2, 0, 0, w, h, TW, TH, TW, TH, c);
        g.blit(GuiPipeline.TEXTURED, RIGHT, cx - w / 2 + (int) away, cy - h / 2, 0, 0, w, h, TW, TH, TW, TH, c);
        JsonArray n = o.getAsJsonArray("names"), u = o.getAsJsonArray("uuids");
        int count = Math.min(8, n.size()), half = (count + 1) / 2;
        for (int i = 0; i < count; i++) {
            boolean l = i < half;
            int k = l ? i : i - half, m = l ? half : count - half;
            double slide = back((t - 0.25 - k * 0.1) / 0.55), gone = ease((t - total + 0.45) / 0.45);
            int slot = (int) (gw * 0.42 / m), sh = (int) Math.min(gh * 0.66, slot * 2.1), sw = sh * 3 / 5;
            int mid = (int) (gw * 0.02) + slot * k + slot / 2, off = (int) ((1 - slide + gone) * gw * 0.55) - (int) (t * 2);
            int px = l ? mid - off : gw - mid + off, top = cy - sh / 2 - 4 + (l ? gh / 24 : -gh / 24);
            skin(g, u.get(i).getAsString(), px, top, sw, sh, l ? -28 : 28);
            float s = m == 1 ? 1.8f : m == 2 ? 1.2f : 1;
            String name = cut(f, n.get(i).getAsString(), (int) ((slot - 6) / s));
            int nw = (int) (f.width(name) * s) + 14, nh = (int) (8 * s) + 8, ny = top + sh + 2;
            if (off < gw / 2) box(g, px - nw / 2, ny, nw, nh, 2, 2, CREAM);
            if (off < gw / 2) big(g, f, name, px, ny + 4, s, INK, true);
        }
        // napis VS: spada z góry skali, błyska i oddycha
        double hit = (t - 0.6) / 0.25;
        if (hit > 0) {
            double ls = gh * (count > 2 ? 0.026 : 0.036) * (hit < 1 ? 3 - 2 * ease(hit) : 1 + 0.03 * Math.sin(t * 7)) * (1 + out * 0.6);
            double shake = hit > 1 && hit < 2.5 ? Math.sin(t * 90) * (2.5 - hit) * 2 : 0, va = Math.min(hit, 1 - out);
            g.pose().pushMatrix();
            g.pose().translate((float) (cx + shake), cy);
            g.pose().scale((float) ls);
            if (va > 0.05) { // krem z obwódką i twardym cieniem z tuszu
                int c2 = alpha(INK, va);
                for (int i = 0; i < 9; i++) { g.pose().pushMatrix(); g.pose().translate((i % 3 - 1) * 0.5f, (i / 3 - 1) * 0.5f); text(g, f, "VS", -6, -4, c2); g.pose().translate(0.6f, 0.6f); text(g, f, "VS", -6, -4, c2); g.pose().popMatrix(); }
                text(g, f, "VS", -6, -4, alpha(CREAM, va));
            }
            g.pose().popMatrix();
            if (hit > 1) g.fill(0, 0, gw, gh, alpha(-1, 0.55 * (1 - ease((hit - 1) / 1.2))));
        }
        double late = Math.min(ease((t - 1) / 0.3), 1 - out);
        if (late <= 0.05) return;
        String b = (o.get("rematch").getAsBoolean() ? tr("Rewanż o: ", "Rematch for: ") : tr("Walka o: ", "Battle for: ")) + o.get("block").getAsString();
        int bw = f.width(b) + 32, by = count > 2 ? 10 : gh - 30; // przy tłumie na dole są nicki
        if (late < 0.5) return;
        box(g, cx - bw / 2, by, bw, 20, 2, 2, FILL);
        text(g, f, b, cx - bw / 2 + 25, by + 6, INK);
        if (late > 0.9) item(g, o.get("item").getAsString(), cx - bw / 2 + 4, by + 2);
    }

    private static void skin(GuiGraphicsExtractor g, String uuid, int cx, int y, int w, int h, float turn) {
        if (cx + w < 0 || cx - w > g.guiWidth()) return;
        Minecraft mc = Minecraft.getInstance();
        UUID id = UUID.fromString(uuid);
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(id);
        PlayerSkin s = info == null ? DefaultPlayerSkin.get(id) : info.getSkin();
        boolean thin = s.model() == PlayerModelType.SLIM;
        if (wide == null) {
            wide = new Model.Simple(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), RenderTypes::entityCutout);
            slim = new Model.Simple(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), RenderTypes::entityCutout);
        }
        g.skin(thin ? slim : wide, s.body().texturePath(), 0.97f * h / 2.125f, -5, turn, -1.0625f, cx - w / 2, y, cx - w / 2 + w, y + h);
    }

    private static void perform(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, Minecraft mc) {
        double b = 60.0 / o.get("bpm").getAsInt(), x = (System.nanoTime() - beat) / 1e9 / b;
        int bars = o.get("bars").getAsInt(), bar = (int) (x / 4), w = 236, l = cx - w / 2, c = side(o.get("slot").getAsInt()), rounds = o.get("rounds").getAsInt();
        boolean me = mc.player != null && o.get("who").getAsString().equals(mc.player.getUUID().toString()), done = stt || x >= (bars + 1) * 4;
        double pulse = done ? 0 : Math.pow(1 - (x - Math.floor(x)), 2); // błysk w rytm bitu
        String hint = o.get("hint").getAsString(), say = o.get("word").getAsString();
        if (!say.isEmpty()) say = tr("Nawiń słowo: ", "Say the word: ") + say;
        if (!hint.isEmpty()) say += (say.isEmpty() ? "" : "  •  ") + tr("wpleć: ", "use: ") + hint;
        boolean row = me && !done && !say.isEmpty();
        int h = me && !done ? row ? 86 : 74 : 56;
        panel(g, l, Y, w, h, c);
        g.fill(l + 2, Y + 2, l + w - 2, Y + 4 + (int) (pulse * 3), c); // pasek podskakuje w rytm bitu
        face(g, o.get("who").getAsString(), l + 9, Y + 10, 20, c);
        text(g, f, cut(f, o.get("name").getAsString(), 90), l + 35, Y + 10, c);
        text(g, f, o.get("block").getAsString() + (rounds > 1 ? tr("  •  czwórka ", "  •  verse ") + o.get("round").getAsInt() + "/" + rounds : ""), l + 35, Y + 21, DIM);
        item(g, o.get("item").getAsString(), l + w - 26, Y + 12);
        if (done) {
            center(g, f, tr("Słucham, co tam poszło", "Listening back") + ".".repeat(1 + (int) (System.nanoTime() / 400_000_000L % 3)), cx, Y + 40, TEXT);
            return;
        }
        if (bar < 1) big(g, f, String.valueOf(4 - (int) x), l + w - 48, Y + 8, 2.5f + (float) pulse * 0.6f, ACC, true);
        else {
            String s = bar + "/" + bars;
            big(g, f, s, l + w - 48, Y + 13, 1.6f, TEXT, true);
        }
        int gap = 4, cw = (w - 16 - gap * (bars - 1)) / bars; // każdy wers to osobny segment po 4 uderzenia
        for (int i = 0; i < bars; i++) {
            int sx = l + 8 + i * (cw + gap);
            for (int k = 0; k < 4; k++) {
                int px = sx + k * cw / 4, pw = cw / 4 - 1, idx = i * 4 + k;
                double p = x - 4 - idx;
                g.fill(px, Y + 40, px + pw, Y + 48, p < 0 ? INK : p < 1 ? pulse > 0.3 ? ORANGE : FILL : FILL);
            }
        }
        if (row) center(g, f, cut(f, say, w - 14), cx, Y + 73, ACC);
        if (me) {
            long now = System.nanoTime();
            if (now - waveAt > 40_000_000L) {
                System.arraycopy(wave, 1, wave, 0, wave.length - 1);
                wave[wave.length - 1] = (float) Math.sqrt(Math.min(1, Audio.level * 1.4));
                waveAt = now;
            }
            int ww = w - 16, mid = Y + 61;
            for (int i = 0; i < wave.length; i++) {
                int px = l + 8 + i * ww / wave.length, hh = Math.max(1, Math.round(wave[i] * 8));
                g.fill(px, mid - hh, px + ww / wave.length - 1, mid + hh, GREEN);
            }
        }
    }

    private static void judging(GuiGraphicsExtractor g, Font f, int cx, double t) {
        panel(g, cx - 80, Y, 160, 34, FILL);
        center(g, f, tr("Sędzia ocenia", "The judge is thinking"), cx, Y + 8, TEXT);
        for (int i = 0; i < 5; i++) {
            int h = (int) (2 + 2 * Math.sin(t * 7 - i * 0.9));
            g.fill(cx - 19 + i * 8, Y + 24 - h, cx - 14 + i * 8, Y + 25 + h / 2, ORANGE);
        }
    }

    // ---- wyniki ----

    private static final double STEP = 0.42; // czas liczenia jednej kategorii

    private static String[] cats() { return new String[]{tr("rymy", "rhymes"), "flow", tr("sens", "sense"), "punch"}; }
    private static int[] vals(JsonObject r) { return new int[]{r.get("rhymes").getAsInt(), r.get("flow").getAsInt(), r.get("sense").getAsInt(), r.get("punch").getAsInt()}; }

    private static void result(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, double t) {
        JsonArray rows = o.getAsJsonArray("rows");
        int n = rows.size(), win = o.get("result").getAsInt(), cats = vals(rows.get(0).getAsJsonObject())[3] >= 0 ? 4 : 3;
        // punkty liczą się kategoria po kategorii, gracz po graczu, a na koniec spada pieczątka
        double each = n <= 2 ? cats * STEP + 0.25 : 0.55, end = 0.5 + n * each + 0.2;
        if (t > end + 14) { cur = null; return; }
        int bottom;
        if (n <= 2) {
            int w = Math.min(196, g.guiWidth() / 2 - 8), x0 = n == 2 ? cx - w - 3 : cx - w / 2;
            bottom = 0;
            for (int i = 0; i < n; i++) bottom = Math.max(bottom, card(g, f, rows.get(i).getAsJsonObject(), x0 + i * (w + 6), w, o, i, win, cats, t, 0.5 + i * each, end));
        } else bottom = ranking(g, f, o, rows, cx, win, t, each, end);
        double a = ease((t - end - 0.6) / 0.4);
        if (a < 0.05) return;
        String keys = (o.get("rematch").getAsBoolean() ? tr("[R] rewanż   ", "[R] rematch   ") : "") + tr("[K] odsłuchaj, głosuj na wersy", "[K] listen, vote for lines") + (o.get("edit").getAsBoolean() ? tr(", zmień wynik", ", change the result") : "");
        int kw = f.width(keys) + 14, ky = Math.min(bottom + 12, g.guiHeight() - 60);
        if (a < 0.9) return;
        box(g, cx - kw / 2, ky, kw, 15, 1, 2, FILL);
        center(g, f, keys, cx, ky + 4, INK);
    }

    /** Pieczątka wbijana na koniec: rdzawa, przekrzywiona, wystaje poza kartę. */
    private static void stamp(GuiGraphicsExtractor g, Font f, String s, int x, int y, double t) {
        if (t <= 0) return;
        double k = ease(t / 0.18);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.toRadians(-7));
        g.pose().scale((float) (1.6 * (3 - 2 * k)));
        int w = f.width(s);
        box(g, -w / 2 - 6, -8, w + 12, 16, 1, 1, RUST);
        text(g, f, s, -w / 2, -3, CREAM);
        g.pose().popMatrix();
    }

    private static int card(GuiGraphicsExtractor g, Font f, JsonObject r, int x, int w, JsonObject o, int i, int win, int cats, double t, double start, double end) {
        boolean won = win == i, two = o.getAsJsonArray("rows").size() == 2, reveal = t > end;
        int need = o.get("need").getAsInt(), total = r.get("total").getAsInt(), color = side(i);
        JsonArray takes = r.getAsJsonArray("takes");
        JsonObject best = takes.get(r.get("best").getAsInt()).getAsJsonObject();
        JsonArray lines = best.getAsJsonArray("lines"), groups = best.getAsJsonArray("groups");
        List<String> txt = new ArrayList<>();
        List<Integer> grp = new ArrayList<>();
        for (int k = 0; k < lines.size(); k++) {
            List<String> ws = wrap(f, lines.get(k).getAsString(), w - 18);
            for (int j = 0; j < ws.size(); j++) { txt.add(ws.get(j)); grp.add(j == ws.size() - 1 && k < groups.size() ? groups.get(k).getAsInt() : -1); }
        }
        List<String> notes = new ArrayList<>();
        if (!r.get("word").getAsBoolean()) notes.add(tr("Nie padło słowo: ", "Never said: ") + o.get("block").getAsString());
        for (JsonElement m : r.getAsJsonArray("missed")) notes.add(tr("Brak słowa: ", "Missing word: ") + m.getAsString() + " (-20)");
        int red = notes.size();
        List<String> cm = wrap(f, best.get("comment").getAsString(), w - 16);
        notes.addAll(cm.subList(0, Math.min(2, cm.size())));
        int chips = takes.size() > 1 ? 12 : 0, h = 62 + chips + txt.size() * 10 + 5 + notes.size() * 10 + (won ? 16 : 4), y = Y - (int) ((1 - ease(t / 0.35)) * 40);
        panel(g, x, y, w, h, reveal ? won ? OLIVE : ORANGE : color);
        face(g, r.get("uuid").getAsString(), x + 9, y + 10, 20, color);
        text(g, f, cut(f, r.get("name").getAsString(), w - 90), x + 35, y + 10, color);
        String verdict = !reveal ? "..." : won ? tr("Bierze: ", "Takes: ") + o.get("block").getAsString() : win < 0 && two ? tr("Bez zwycięzcy", "No winner") : two ? tr("Przegrana", "Defeat") : tr("Za mało", "Not enough");
        text(g, f, cut(f, verdict, w - 90), x + 35, y + 21, !reveal ? DIM : won ? GREEN : RED);

        int[] v = vals(r);
        String[] names = cats();
        int sw = (w - 16 - (cats - 1) * 6) / cats;
        double sum = 0;
        for (int k = 0; k < cats; k++) {
            double p = ease((t - start - k * STEP) / STEP);
            sum += p / cats;
            int sx = x + 8 + k * (sw + 6);
            text(g, f, names[k], sx, y + 38, p > 0 && p < 1 ? TEXT : DIM);
            String s = String.valueOf((int) Math.round(v[k] * p));
            if (f.width(names[k]) + f.width(s) + 2 <= sw) text(g, f, s, sx + sw - f.width(s), y + 38, TEXT);
            bar(g, sx, y + 49, sw, 3, v[k] / 100.0 * p, FILL);
        }
        String tot = String.valueOf((int) Math.round(total * sum)), of = need > 0 ? "/" + need : "";
        big(g, f, tot, x + w - 9 - f.width(tot) * 2 - f.width(of), y + 11, 2, TEXT, false);
        if (need > 0) text(g, f, of, x + w - 8 - f.width(of), y + 18, DIM);
        g.fill(x + 8, y + 56, x + w - 8, y + 57, INK);
        if (chips > 0) { // wynik każdej czwórki, poniżej tekst najlepszej
            int px = x + 8;
            for (int k = 0; k < takes.size(); k++) {
                String s = (k + 1) + ": " + takes.get(k).getAsJsonObject().get("total").getAsInt();
                text(g, f, s, px, y + 62, alpha(k == r.get("best").getAsInt() ? ACC : DIM, Math.max(0.05, sum)));
                px += f.width(s) + 10;
            }
        }
        for (int k = 0; k < txt.size(); k++) {
            double a = ease((t - start - k * 0.15) / 0.3);
            if (a > 0.05) rhymed(g, f, txt.get(k), grp.get(k), x + 9, y + 62 + chips + k * 10, a, 0.8 + 0.5 * Math.sin(t * 4 - k * 0.5));
        }
        for (int k = 0; k < notes.size(); k++) text(g, f, cut(f, notes.get(k), w - 16), x + 8, y + 62 + chips + txt.size() * 10 + 5 + k * 10, alpha(k < red ? RED : DIM, Math.max(0.06, ease((t - start - 0.8) / 0.4))));
        if (won) stamp(g, f, two ? tr("WYGRANA", "WINNER") : tr("ZALICZONE", "UNLOCKED"), x + w - 54, y + h - 15, t - end);
        return y + h;
    }

    /** 3 i więcej osób: tabela od najlepszego, a pod nią najlepsza czwórka zwycięzcy. */
    private static int ranking(GuiGraphicsExtractor g, Font f, JsonObject o, JsonArray rows, int cx, int win, double t, double each, double end) {
        int n = rows.size(), shown = Math.min(8, n), w = 260, x = cx - w / 2, rh = 17;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> i == win ? -1000 : -rows.get(i).getAsJsonObject().get("total").getAsInt()));
        boolean reveal = t > end;
        List<String> txt = new ArrayList<>();
        List<Integer> grp = new ArrayList<>();
        if (win >= 0) {
            JsonObject r = rows.get(win).getAsJsonObject(), best = r.getAsJsonArray("takes").get(r.get("best").getAsInt()).getAsJsonObject();
            for (int k = 0; k < best.getAsJsonArray("lines").size(); k++) { txt.add(cut(f, best.getAsJsonArray("lines").get(k).getAsString(), w - 18)); grp.add(best.getAsJsonArray("groups").get(k).getAsInt()); }
        }
        int list = 24 + shown * rh, h = list + (txt.isEmpty() ? 4 : 18 + txt.size() * 10), y = Y - (int) ((1 - ease(t / 0.35)) * 40);
        panel(g, x, y, w, h, reveal && win >= 0 ? OLIVE : FILL);
        item(g, o.get("item").getAsString(), x + 6, y + 4);
        text(g, f, o.get("block").getAsString() + (!reveal ? "" : win < 0 ? tr(": nikt nie wygrywa", ": nobody wins") : tr(": bierze ", ": goes to ") + rows.get(win).getAsJsonObject().get("name").getAsString()), x + 26, y + 9, reveal && win >= 0 ? GREEN : TEXT);
        for (int k = 0; k < shown; k++) { // odkrywamy od końca, zwycięzca na deser
            int i = order.get(k), ry = y + 22 + k * rh;
            JsonObject r = rows.get(i).getAsJsonObject();
            double p = ease((t - 0.5 - (shown - 1 - k) * each) / 0.5);
            if (i == win && reveal) g.fill(x + 4, ry - 1, x + w - 4, ry + 14, alpha(OLIVE, 0.4 + 0.15 * Math.sin(t * 5)));
            text(g, f, String.valueOf(k + 1), x + 9, ry + 3, k == 0 ? ACC : DIM);
            if (p <= 0) { text(g, f, "...", x + 22, ry + 3, DIM); continue; }
            face(g, r.get("uuid").getAsString(), x + 21, ry + 1, 11, side(i));
            text(g, f, cut(f, r.get("name").getAsString(), 74), x + 37, ry + 3, side(i));
            int total = r.get("total").getAsInt();
            if (!r.get("word").getAsBoolean()) text(g, f, tr("bez nazwy bloku", "no block name"), x + 116, ry + 3, alpha(RED, p));
            else bar(g, x + 116, ry + 5, 112, 4, total / 100.0 * p, FILL);
            String s = String.valueOf((int) Math.round(total * p));
            text(g, f, s, x + w - 9 - f.width(s), ry + 3, TEXT);
        }
        for (int k = 0; k < txt.size(); k++) {
            double a = ease((t - end - k * 0.12) / 0.3);
            if (a > 0.05) rhymed(g, f, txt.get(k), grp.get(k), x + 9, y + list + 4 + k * 10, a, 0.8 + 0.5 * Math.sin(t * 4 - k * 0.5));
        }
        if (win >= 0) stamp(g, f, tr("WYGRANA", "WINNER"), x + w - 50, y + h - 15, t - end);
        return y + h;
    }
}
