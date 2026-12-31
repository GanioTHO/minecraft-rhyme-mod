package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import static rymcraft.client.RhymeClient.tr;
import static rymcraft.client.Ui.*;

/** Panel bitwy na górze ekranu: przygotowanie, nawijka, ocena, wyniki. */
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

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        int cx = g.guiWidth() / 2;
        String st = !Speech.status.isEmpty() ? Speech.status : RhymeClient.error;
        if (!st.isEmpty()) {
            panel(g, 4, 4, Math.min(f.width(st) + 12, g.guiWidth() - 8), 18, RhymeClient.error.isEmpty() ? GOLD : RED);
            g.text(f, cut(f, st, g.guiWidth() - 20), 10, 9, TEXT);
        }
        JsonObject o = cur;
        if (o == null) return;
        double t = (System.nanoTime() - since) / 1e9;
        switch (o.get("t").getAsString()) {
            case "prep" -> prep(g, f, o, cx, t);
            case "perform" -> perform(g, f, o, cx, mc);
            case "judging" -> judging(g, f, cx, t);
            case "result" -> result(g, f, o, cx, t);
            default -> {}
        }
    }

    private static void prep(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, double t) {
        JsonArray n = o.getAsJsonArray("names"), u = o.getAsJsonArray("uuids");
        boolean vs = n.size() == 2, can = o.get("contest").getAsBoolean();
        double total = o.get("seconds").getAsInt(), left = Math.max(0, total - t);
        int w = 236, x = cx - w / 2;
        panel(g, x, Y, w, 62, can ? RED : GOLD);
        face(g, u.get(0).getAsString(), x + 9, Y + 11, 24, SIDE[0]);
        if (vs) face(g, u.get(1).getAsString(), x + w - 33, Y + 11, 24, SIDE[1]);
        else {
            g.fill(x + w - 34, Y + 10, x + w - 8, Y + 36, can ? alpha(RED, 0.35 + 0.3 * Math.sin(t * 6)) : BG2);
            g.centeredText(f, can ? "R" : "?", x + w - 21, Y + 19, can ? TEXT : DIM);
        }
        g.text(f, cut(f, n.get(0).getAsString(), 60), x + 39, Y + 11, SIDE[0]);
        if (vs) { String s = cut(f, n.get(1).getAsString(), 60); g.text(f, s, x + w - 39 - f.width(s), Y + 11, SIDE[1]); }
        item(g, o.get("item").getAsString(), cx - 8, Y + 6);
        String b = o.get("block").getAsString();
        g.centeredText(f, b, cx, Y + 25, TEXT);
        String sec = String.valueOf((int) Math.ceil(left));
        g.centeredText(f, can ? tr("Wejdź do bitwy: [R] albo /kontestuj", "Join the battle: [R] or /contest")
            : tr("Wymyśl 4 wersy", "Think of 4 lines") + "  •  " + sec + " s", can ? cx - 10 : cx, Y + 41, can ? RED : DIM);
        if (can) g.text(f, sec, x + w - 21 - f.width(sec) / 2, Y + 41, TEXT);
        bar(g, x + 8, Y + 54, w - 16, 3, left / total, can ? RED : GOLD);
    }

    private static void perform(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, Minecraft mc) {
        double b = 60.0 / o.get("bpm").getAsInt(), x = (System.nanoTime() - beat) / 1e9 / b;
        int bars = o.get("bars").getAsInt(), bar = (int) (x / 4), w = 236, l = cx - w / 2, c = SIDE[Math.min(1, o.get("slot").getAsInt())];
        boolean me = mc.player != null && o.get("who").getAsString().equals(mc.player.getUUID().toString()), done = stt || x >= (bars + 1) * 4;
        double pulse = done ? 0 : Math.pow(1 - (x - Math.floor(x)), 2); // błysk w rytm bitu
        int h = me && !done ? 74 : 56;
        g.fill(l - 1, Y - 1, l + w + 1, Y + h + 1, alpha(c, pulse * 0.8));
        panel(g, l, Y, w, h, c);
        face(g, o.get("who").getAsString(), l + 9, Y + 10, 20, c);
        g.text(f, cut(f, o.get("name").getAsString(), 90), l + 35, Y + 10, c);
        g.text(f, o.get("block").getAsString(), l + 35, Y + 21, DIM);
        item(g, o.get("item").getAsString(), l + w - 26, Y + 12);
        if (done) {
            g.centeredText(f, tr("Słucham, co tam poszło", "Listening back") + ".".repeat(1 + (int) (System.nanoTime() / 400_000_000L % 3)), cx, Y + 40, TEXT);
            return;
        }
        if (bar < 1) big(g, f, String.valueOf(4 - (int) x), cx, Y + 8, 2.5f + (float) pulse * 0.6f, GOLD, true);
        else {
            String s = bar + "/" + bars;
            big(g, f, s, cx + 28, Y + 13, 1.6f, TEXT, true);
        }
        int gap = 4, cw = (w - 16 - gap * (bars - 1)) / bars; // każdy wers to osobny segment po 4 uderzenia
        for (int i = 0; i < bars; i++) {
            int sx = l + 8 + i * (cw + gap);
            for (int k = 0; k < 4; k++) {
                int px = sx + k * cw / 4, pw = cw / 4 - 1, idx = i * 4 + k;
                double p = x - 4 - idx;
                g.fill(px, Y + 40, px + pw, Y + 48, p < 0 ? BG2 : p < 1 ? alpha(TEXT, 0.6 + 0.4 * pulse) : c);
            }
        }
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
                g.fill(px, mid - hh, px + ww / wave.length - 1, mid + hh, alpha(GREEN, 0.35 + 0.65 * i / wave.length));
            }
        }
    }

    private static void judging(GuiGraphicsExtractor g, Font f, int cx, double t) {
        panel(g, cx - 80, Y, 160, 32, GOLD);
        g.centeredText(f, tr("Sędzia ocenia", "The judge is thinking"), cx, Y + 8, TEXT);
        for (int i = 0; i < 5; i++) {
            int h = (int) (2 + 2 * Math.sin(t * 7 - i * 0.9));
            g.fill(cx - 19 + i * 8, Y + 24 - h, cx - 14 + i * 8, Y + 25 + h / 2, GOLD);
        }
    }

    private static void result(GuiGraphicsExtractor g, Font f, JsonObject o, int cx, double t) {
        if (t > 16) { cur = null; return; }
        JsonArray rows = o.getAsJsonArray("rows");
        boolean two = rows.size() == 2;
        int w = Math.min(196, g.guiWidth() / 2 - 8), x0 = two ? cx - w - 3 : cx - w / 2;
        for (int i = 0; i < rows.size(); i++) card(g, f, rows.get(i).getAsJsonObject(), x0 + i * (w + 6), w, o, two, SIDE[i], t);
    }

    private static void card(GuiGraphicsExtractor g, Font f, JsonObject r, int x, int w, JsonObject o, boolean two, int side, double t) {
        boolean won = r.get("won").getAsBoolean();
        int need = o.get("need").getAsInt(), total = r.get("total").getAsInt(), punch = r.get("punch").getAsInt();
        JsonArray lines = r.getAsJsonArray("lines"), groups = r.getAsJsonArray("groups");
        // wersy: łamane do szerokości karty, ostatnie słowo w kolorze swojego rymu
        List<String> txt = new ArrayList<>();
        List<Integer> grp = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i).getAsString();
            while (f.width(s) > w - 18) {
                int cutAt = s.lastIndexOf(' ', Math.max(1, f.plainSubstrByWidth(s, w - 18).length()));
                if (cutAt <= 0) break;
                txt.add(s.substring(0, cutAt));
                grp.add(-1);
                s = s.substring(cutAt + 1);
            }
            txt.add(s);
            grp.add(i < groups.size() ? groups.get(i).getAsInt() : -1);
        }
        List<String> comment = new ArrayList<>();
        String c = r.get("comment").getAsString();
        while (f.width(c) > w - 16 && comment.size() < 2) {
            int cutAt = c.lastIndexOf(' ', Math.max(1, f.plainSubstrByWidth(c, w - 16).length()));
            if (cutAt <= 0) break;
            comment.add(c.substring(0, cutAt));
            c = c.substring(cutAt + 1);
        }
        comment.add(cut(f, c, w - 16));
        int h = 62 + txt.size() * 10 + 5 + comment.size() * 10 + 4;
        double show = ease(t / 0.35), count = ease((t - 0.3) / 1.1);
        boolean reveal = t > 1.4;
        int y = Y - (int) ((1 - show) * 40);
        if (won && reveal) g.fill(x - 1, y - 1, x + w + 1, y + h + 1, alpha(GREEN, 0.6 + 0.4 * Math.sin(t * 5)));
        panel(g, x, y, w, h, reveal ? won ? GREEN : RED : side);
        face(g, r.get("uuid").getAsString(), x + 9, y + 10, 20, side);
        g.text(f, cut(f, r.get("name").getAsString(), w - 90), x + 35, y + 10, side);
        String verdict = !reveal ? "..." : won ? tr("Bierze: ", "Takes: ") + o.get("block").getAsString() : two ? tr("Przegrana", "Defeat") : tr("Za mało", "Not enough");
        g.text(f, cut(f, verdict, w - 90), x + 35, y + 21, !reveal ? DIM : won ? GREEN : RED);
        String tot = String.valueOf((int) Math.round(total * count));
        String of = need > 0 ? "/" + need : "";
        int tw = f.width(tot) * 2;
        big(g, f, tot, x + w - 9 - tw - f.width(of), y + 11, 2, TEXT, false);
        if (need > 0) g.text(f, of, x + w - 8 - f.width(of), y + 18, DIM);

        String[] names = {tr("rymy", "rhymes"), "flow", tr("sens", "sense"), "punch"};
        int[] vals = {r.get("rhymes").getAsInt(), r.get("flow").getAsInt(), r.get("sense").getAsInt(), punch};
        int n = punch >= 0 ? 4 : 3, sw = (w - 16 - (n - 1) * 6) / n;
        for (int i = 0; i < n; i++) {
            int sx = x + 8 + i * (sw + 6);
            g.text(f, names[i], sx, y + 38, DIM);
            String v = String.valueOf((int) Math.round(vals[i] * count));
            if (f.width(names[i]) + f.width(v) + 2 <= sw) g.text(f, v, sx + sw - f.width(v), y + 38, TEXT);
            bar(g, sx, y + 49, sw, 3, vals[i] / 100.0 * count, RHYME[i]);
        }
        g.fill(x + 8, y + 57, x + w - 8, y + 58, LINE);
        for (int i = 0; i < txt.size(); i++) {
            double a = ease((t - 0.5 - i * 0.12) / 0.3);
            if (a <= 0.05) continue;
            String s = txt.get(i);
            int k = grp.get(i), ly = y + 62 + i * 10, sp = s.lastIndexOf(' ') + 1;
            if (k < 0) g.text(f, s, x + 9, ly, alpha(TEXT, a));
            else {
                String head = s.substring(0, sp), end = s.substring(sp);
                g.text(f, head, x + 9, ly, alpha(TEXT, a));
                g.text(f, end, x + 9 + f.width(head), ly, alpha(RHYME[k % RHYME.length], a));
            }
        }
        for (int i = 0; i < comment.size(); i++) g.text(f, comment.get(i), x + 8, y + 62 + txt.size() * 10 + 5 + i * 10, alpha(DIM, Math.max(0.06, ease((t - 1.2) / 0.4))));
    }
}
