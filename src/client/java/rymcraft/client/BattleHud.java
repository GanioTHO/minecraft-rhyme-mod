package rymcraft.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import static rymcraft.client.RhymeClient.tr;

/** Panel bitwy na górze ekranu. */
final class BattleHud {
    private static final int GOLD = 0xFFFFC83D, WHITE = 0xFFFFFFFF, GREY = 0xFFAAAAAA, RED = 0xFFFF5555, GREEN = 0xFF55FF55, BG = 0xB0101014;
    private static volatile JsonObject cur;
    private static volatile long since, beat;
    private static volatile boolean stt;

    static void clear() { cur = null; }
    static void show(JsonObject o) {
        since = System.nanoTime();
        beat = o.get("t").getAsString().equals("perform") ? since : 0;
        stt = false;
        cur = o.get("t").getAsString().equals("clear") ? null : o;
    }
    /** U nawijającego liczymy od momentu, gdy mikrofon i bit naprawdę ruszyły. */
    static void beatStarted() { beat = System.nanoTime(); }
    static void transcribing() { stt = true; }

    static void draw(GuiGraphicsExtractor g) {
        Font f = Minecraft.getInstance().font;
        int cx = g.guiWidth() / 2;
        String st = !Speech.status.isEmpty() ? Speech.status : RhymeClient.error;
        if (!st.isEmpty()) g.text(f, st, 4, 4, RhymeClient.error.isEmpty() ? GOLD : RED);
        JsonObject o = cur;
        if (o == null) return;
        double t = (System.nanoTime() - since) / 1e9;
        switch (o.get("t").getAsString()) {
            case "prep" -> {
                List<String> n = new ArrayList<>();
                o.getAsJsonArray("names").forEach(e -> n.add(e.getAsString()));
                box(g, cx, 110, 20, 46);
                g.centeredText(f, String.join(" vs ", n) + "  |  " + o.get("block").getAsString(), cx, 26, GOLD);
                g.centeredText(f, tr("Start za ", "Starting in ") + (int) Math.max(0, Math.ceil(o.get("seconds").getAsInt() - t)) + " s", cx, 38, WHITE);
                g.centeredText(f, o.get("contest").getAsBoolean() ? tr("[R] albo /kontestuj, żeby wejść do bitwy", "[R] or /contest to join the battle")
                    : tr("Wymyśl 4 wersy", "Think of 4 lines"), cx, 50, o.get("contest").getAsBoolean() ? RED : GREY);
            }
            case "perform" -> {
                double b = 60.0 / o.get("bpm").getAsInt(), x = (System.nanoTime() - beat) / 1e9 / b;
                int bars = o.get("bars").getAsInt(), bar = (int) (x / 4);
                boolean me = Minecraft.getInstance().player != null && o.get("who").getAsString().equals(Minecraft.getInstance().player.getUUID().toString());
                box(g, cx, 110, 20, 52);
                g.centeredText(f, o.get("name").getAsString() + "  |  " + o.get("block").getAsString(), cx, 26, GOLD);
                if (stt || x >= (bars + 1) * 4) { g.centeredText(f, tr("Słucham, co tam poszło...", "Listening back..."), cx, 42, WHITE); return; }
                if (bar < 1) g.centeredText(f, String.valueOf(4 - (int) x), cx, 42, WHITE);
                else {
                    g.centeredText(f, (me ? tr("NAWIJASZ!  wers ", "YOUR VERSE!  line ") : tr("wers ", "line ")) + bar + "/" + bars, cx, 38, me ? RED : WHITE);
                    for (int i = 0; i < bars * 4; i++) {
                        int px = cx - 96 + i * 12;
                        g.fill(px, 52, px + 10, 58, i < x - 4 ? (i % 4 == 0 ? GOLD : WHITE) : 0xFF44444A);
                    }
                }
                if (me) {
                    int w = (int) (192 * Math.min(1, Audio.level * 1.5));
                    g.fill(cx - 96, 64, cx + 96, 67, 0xFF44444A);
                    g.fill(cx - 96, 64, cx - 96 + w, 67, GREEN);
                }
            }
            case "judging" -> {
                box(g, cx, 110, 20, 22);
                g.centeredText(f, tr("Sędzia ocenia...", "The judge is thinking..."), cx, 27, GOLD);
            }
            case "result" -> {
                if (t > 14) { cur = null; return; }
                JsonArray rows = o.getAsJsonArray("rows");
                int w = Math.min(190, g.guiWidth() / 2 - 6), x0 = cx - (rows.size() == 2 ? w + 2 : w / 2);
                for (int i = 0; i < rows.size(); i++) row(g, f, rows.get(i).getAsJsonObject(), x0 + i * (w + 4), 20, w, o.get("need").getAsInt());
            }
            default -> {}
        }
    }

    private static void row(GuiGraphicsExtractor g, Font f, JsonObject r, int x, int y, int w, int need) {
        boolean won = r.get("won").getAsBoolean();
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[]{r.get("name").getAsString() + "   " + r.get("total").getAsInt() + (need > 0 ? " / " + need : "") + (won ? "   " + tr("WYGRANA", "WIN") : ""), won ? GREEN : RED});
        int p = r.get("punch").getAsInt();
        l.add(new Object[]{tr("rymy ", "rhymes ") + r.get("rhymes").getAsInt() + "  flow " + r.get("flow").getAsInt() + tr("  sens ", "  sense ") + r.get("sense").getAsInt()
            + (p >= 0 ? "  punch " + p : ""), GOLD});
        r.getAsJsonArray("lines").forEach(e -> l.add(new Object[]{e.getAsString(), WHITE}));
        l.add(new Object[]{r.get("comment").getAsString(), GREY});
        List<FormattedCharSequence> txt = new ArrayList<>();
        List<Integer> col = new ArrayList<>();
        for (Object[] a : l) for (FormattedCharSequence s : f.split(Component.literal((String) a[0]), w - 10)) { txt.add(s); col.add((Integer) a[1]); }
        g.fill(x, y, x + w, y + 8 + txt.size() * 10, BG);
        for (int i = 0; i < txt.size(); i++) g.text(f, txt.get(i), x + 5, y + 5 + i * 10, col.get(i));
    }

    private static void box(GuiGraphicsExtractor g, int cx, int half, int y, int h) { g.fill(cx - half, y, cx + half, y + h, BG); }
}
