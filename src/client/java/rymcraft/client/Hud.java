package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import rymcraft.*;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** To, co wisi na ekranie poza bitwą: ranking, zegar speedruna, droga na ustawkę, Pisanka i kto mówi. */
final class Hud {
    private static JsonObject run, meet, note;
    private static long runAt, meetAt, noteAt;

    static void clear() { run = meet = note = null; }
    static JsonObject run() { return run; }

    static void receive(JsonObject o) {
        long now = System.nanoTime();
        switch (o.get("t").getAsString()) {
            case "run" -> { run = o; runAt = now; MenuScreen.refresh(); }
            case "meet" -> { if (meet == null || o.get("left").getAsInt() < 0) meetAt = now; meet = o.get("left").getAsInt() < 0 ? null : o; }
            default -> { note = o; noteAt = now; }
        }
    }
    static void noteOff() { if (System.nanoTime() - noteAt > 5_000_000_000L) note = null; }

    private static int gw, gh; // rozmiar ekranu po dopasowaniu do kadru w trybie nagrywania

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        shift = low; // panele rysują się po pasku bossa, więc bierze on wysokość z poprzedniej klatki
        low = 0;
        if (mc.player == null || mc.gui.hud.isHidden() || BattleHud.full()) return;
        Font f = mc.font;
        float z = Film.zoom();
        gw = (int) (g.guiWidth() / z);
        gh = (int) (g.guiHeight() / z);
        g.pose().pushMatrix();
        g.pose().scale(z);
        if (run != null && run.get("on").getAsBoolean() && !(BattleHud.results() && gw < 560)) clock(g, f); // w wąskim oknie karta wyniku zajmuje ten róg
        note(g, f);
        if (!BattleHud.busy()) meet(g, f, mc);
        if (settings.board && !BattleHud.results()) board(g, f); // karty wyników sięgają aż tu
        g.pose().popMatrix();
        if (Film.on()) return;
        talk(g, f);
    }

    /** Ranking przy prawej krawędzi: pierwsza piątka i ty. */
    private static void board(GuiGraphicsExtractor g, Font f) {
        List<Rank> l = ranks;
        if (l.isEmpty()) return;
        List<Rank> show = new ArrayList<>(l.subList(0, Math.min(5, l.size())));
        int me = -1;
        for (int i = 0; i < l.size(); i++) if (me(l.get(i).uuid())) me = i;
        if (me >= 5) show.add(l.get(me));
        int w = 98, h = show.size() * 10 + 15, x = gw - w - 5, y = Math.max(30, gh / 2 - h / 2);
        box(g, x, y, w, h, 1, 2, BG);
        g.fill(x + 1, y + 1, x + w - 1, y + 11, ORANGE);
        text(g, f, "Respect", x + 5, y + 2, CREAM);
        for (int i = 0; i < show.size(); i++) {
            Rank r = show.get(i);
            int ry = y + 14 + i * 10, place = i < 5 ? i : me;
            String v = String.valueOf(r.respect());
            if (me(r.uuid())) g.fill(x + 1, ry - 1, x + w - 1, ry + 9, BG2);
            text(g, f, place + 1 + ".", x + 4, ry, DIM);
            text(g, f, cut(f, r.name(), w - 24 - f.width(v)), x + 17, ry, r.top() == 1 ? ACC : r.top() == 2 ? SIDE[1] : r.top() == 3 ? SIDE[0] : TEXT);
            text(g, f, v, x + w - 4 - f.width(v), ry, TEXT);
        }
    }

    /** Zegar jak w speedrunach: zielony, z setnymi, pod nim splity. */
    private static void clock(GuiGraphicsExtractor g, Font f) {
        boolean on = run.get("running").getAsBoolean();
        long t = run.get("ticks").getAsLong() * 50 + (on ? (System.nanoTime() - runAt) / 1_000_000 : 0), s = t / 1000;
        String big = (s >= 3600 ? s / 3600 + ":" + String.format("%02d", s / 60 % 60) : "" + s / 60) + ":" + String.format("%02d", s % 60), small = String.format(".%02d", t / 10 % 100);
        int green = on || t == 0 ? 0xFF55FF55 : 0xFFFFD75E, x = 6, y = 26;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(2);
        g.text(f, big, 0, 0, green, true);
        g.pose().popMatrix();
        g.text(f, small, x + f.width(big) * 2 + 1, y + 7, green, true);
        y += 20;
        for (JsonElement e : run.getAsJsonArray("splits")) {
            JsonObject o = e.getAsJsonObject();
            long at = o.get("at").getAsLong();
            g.text(f, cut(f, o.get("name").getAsString(), 62), x, y, at < 0 ? 0xFFB8B8B8 : 0xFF55FF55, true);
            g.text(f, at < 0 ? "-" : time((int) (at / 20)), x + 66, y, at < 0 ? 0xFF8A8A8A : 0xFFFFFFFF, true);
            y += 10;
        }
    }

    /** Pasek z kierunkiem, odległością i czasem do ustawki. */
    private static void meet(GuiGraphicsExtractor g, Font f, Minecraft mc) {
        if (meet == null) return;
        double x = meet.get("x").getAsInt() + 0.5 - mc.player.getX(), z = meet.get("z").getAsInt() + 0.5 - mc.player.getZ(), far = Math.hypot(x, z);
        double left = Math.max(0, meet.get("left").getAsInt() - (System.nanoTime() - meetAt) / 1e9 % 1), in = move((System.nanoTime() - meetAt) / 1e9, 0.35);
        boolean same = meet.get("same").getAsBoolean();
        int pot = meet.get("pot").getAsInt(), w = 190, cx = gw / 2, y = 6 - (int) ((1 - in) * 50);
        panel(g, cx - w / 2, y, w, 30, ORANGE);
        // strzałka z prostokątów, obrócona w stronę ustawki
        double a = Math.atan2(-x, z) - Math.toRadians(mc.player.getYRot());
        g.pose().pushMatrix();
        g.pose().translate(cx - w / 2f + 15, y + 17);
        g.pose().rotate((float) a);
        if (same && far > 4) { // grot i trzonek
            for (int i = 0; i < 6; i++) g.fill(-i, -8 + i, i + 1, -7 + i, ACC);
            g.fill(-1, -2, 2, 8, ACC);
        }
        else g.fill(-4, -4, 5, 5, OLIVE);
        g.pose().popMatrix();
        text(g, f, tr("Ustawka: ", "Meetup: ") + (!same ? tr("w innym wymiarze", "in another dimension") : far <= 8 ? tr("jesteś na miejscu", "you are here") : Math.round(far) + " m"), cx - w / 2 + 29, y + 7, TEXT);
        text(g, f, tr("na miejscu: ", "here: ") + meet.get("here").getAsInt() + "/" + meet.get("of").getAsInt() + (pot > 0 ? tr(", Pisanki w puli: ", ", sheets in the pot: ") + pot : ""), cx - w / 2 + 29, y + 17, DIM);
        String t = time((int) Math.ceil(left));
        text(g, f, t, cx + w / 2 - 8 - f.width(t), y + 12, ACC);
    }

    /** Pisanka: odkryte wersy gotowej zwrotki i rymy do następnego. Trzyma się z lewej, aż skończy się bitwa. */
    private static void note(GuiGraphicsExtractor g, Font f) {
        if (note == null) return;
        double t = (System.nanoTime() - noteAt) / 1e9;
        if (t > 300) { note = null; return; }
        JsonArray lines = note.getAsJsonArray("lines");
        List<String> verse = new ArrayList<>();
        for (JsonElement e : lines) { boolean first = true; for (String s : wrap(f, e.getAsString(), 134)) { verse.add((first ? "" : "  ") + s); first = false; } }
        int w = 150, tall = 18 + verse.size() * 10, h = tall + 70, x = 5 - (int) ((1 - move(t, 0.35)) * 170), y = Math.max(4, Math.min(gh / 2 - h / 2, gh - h - 20));
        box(g, x, y, w, h, 1, 2, 0xFFFFF3C9);
        text(g, f, tr("Pisanka ", "Cheat sheet ") + lines.size() + "/4", x + 5, y + 5, RUST);
        for (int i = 0; i < verse.size(); i++) text(g, f, verse.get(i), x + 7, y + 17 + i * 10, INK);
        g.fill(x + 5, y + tall - 1, x + w - 5, y + tall, 0xFFD9C48A);
        y += tall - 2;
        text(g, f, cut(f, tr("Rymy do: ", "Rhymes for: ") + note.get("word").getAsString(), w - 8), x + 5, y + 5, RUST);
        int ly = y + 17;
        for (JsonElement e : note.getAsJsonArray("rhymes")) { if (ly > y + 40) break; text(g, f, cut(f, e.getAsString(), w - 8), x + 9, ly, INK); ly += 10; }
        text(g, f, tr("prawie rymy:", "near rhymes:"), x + 5, ly + 1, 0xFF6B6257);
        List<String> n = new ArrayList<>();
        note.getAsJsonArray("near").forEach(e -> n.add(e.getAsString()));
        text(g, f, cut(f, String.join(", ", n), w - 8), x + 9, ly + 11, INK);
    }

    private static void talk(GuiGraphicsExtractor g, Font f) {
        if (!rules.voice || settings.voice != Talk.ALWAYS) return;
        int x = 5, y = gh - 14;
        boolean live = System.nanoTime() - Talk.spoke < 300_000_000L;
        int c = Talk.muted && !settings.pushToTalk ? 0xFFFF6B5A : live ? 0xFF8CE06A : 0xFF9A9A9A;
        g.fill(x + 2, y, x + 6, y + 6, c); // mikrofon
        g.fill(x, y + 4, x + 1, y + 7, c);
        g.fill(x + 7, y + 4, x + 8, y + 7, c);
        g.fill(x + 1, y + 7, x + 7, y + 8, c);
        g.fill(x + 3, y + 8, x + 5, y + 10, c);
        if (Talk.muted && !settings.pushToTalk) for (int i = 0; i < 10; i++) g.fill(x - 1 + i, y + i, x + 1 + i, y + 1 + i, 0xFFFF6B5A);
        String who = String.join(", ", Talk.talking());
        if (!who.isEmpty()) g.text(f, who, x + 13, y + 1, 0xFF8CE06A, true);
    }
}
