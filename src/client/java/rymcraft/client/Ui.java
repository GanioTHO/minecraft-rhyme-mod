package rymcraft.client;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Wspólny wygląd HUD-u i menu: paleta w dwóch wariantach i kilka klocków do rysowania. Kolory zmienia się tylko tutaj. */
final class Ui {
    /** Te same w obu wariantach: tusz ramek i cieni, krem, pomarańcz nagłówka, rdzawy stempla, musztarda wypełnień, oliwka. */
    static final int INK = 0xFF1D1A18, CREAM = 0xFFF4EDE0, ORANGE = 0xFFE5572E, RUST = 0xFFB8431F, FILL = 0xFFF3A641, OLIVE = 0xFF7C8F5C;
    /** BG panel, BG2 pole, HOT pole pod myszą, TRACK puste miejsce paska, TEXT i DIM tekst, ACC wyróżniony tekst, GREEN i RED dobry i zły wynik. */
    static int BG, BG2, HOT, TRACK, TEXT, DIM, ACC, GREEN, RED;
    /** Kolory graczy, poziomów trudności (tekst i wypełnienie) i kolejnych rymów. */
    static int[] SIDE, TIER, TIER_FILL, RHYME;
    /** Poziomy trudności na tle świata, czyli przy celowniku. */
    static final int[] TIER_WORLD = {0xFFB4CF85, 0xFFF3A641, 0xFFFF8A63, 0xFFA9BDEB};

    static void theme(boolean dark) {
        BG = dark ? 0xFF2A2522 : CREAM;
        BG2 = dark ? 0xFF3D3631 : 0xFFE8DCC4;
        HOT = dark ? 0xFF57493C : 0xFFF9CF93;
        TRACK = dark ? 0xFF14110F : 0xFFD3C5AA;
        TEXT = dark ? CREAM : INK;
        DIM = dark ? 0xFFB3A898 : 0xFF6B6257;
        ACC = dark ? FILL : RUST;
        GREEN = dark ? 0xFFA9C47A : 0xFF4E6130;
        RED = dark ? 0xFFFF8468 : 0xFFB3261E;
        SIDE = dark ? new int[]{0xFFFF8A63, 0xFF9DB8F2, 0xFFA9C47A, 0xFFF3A641, 0xFFDB9BCB, 0xFF74CFC7, 0xFFDDAA86, 0xFFCFC7B8} : new int[]{RUST, 0xFF1F3F7A, 0xFF4E6130, 0xFF8F5600, 0xFF762F66, 0xFF176460, 0xFF6E4326, 0xFF4B4640};
        TIER = dark ? new int[]{0xFFA9C47A, 0xFFF3A641, 0xFFFF8A63, 0xFFA9BDEB} : new int[]{0xFF4E6130, 0xFF8F5600, RUST, 0xFF1F3F7A};
        TIER_FILL = dark ? new int[]{0xFF5C6B42, 0xFF9A6216, 0xFFA5401F, 0xFF3C5186} : new int[]{0xFFA3B583, FILL, 0xFFEF8C6B, 0xFF9CB0D6};
        RHYME = dark ? new int[]{0xFFF3A641, 0xFF8FD6A8, 0xFF9DB8F2, 0xFFEBA0D6} : new int[]{RUST, 0xFF1E6B45, 0xFF1F4FA3, 0xFF8A2F7D};
    }
    static { theme(false); }

    static int side(int i) { return SIDE[i % SIDE.length]; }

    /** Tekst bez cienia, bo na jasnym tle cień tylko brudzi litery. */
    static void text(GuiGraphicsExtractor g, Font f, String s, int x, int y, int color) { g.text(f, s, x, y, color, false); }
    static void center(GuiGraphicsExtractor g, Font f, String s, int x, int y, int color) { text(g, f, s, x - f.width(s) / 2, y, color); }

    /** Prostokąt w ramce z tuszu i twardym cieniem przesuniętym o shadow. */
    static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int border, int shadow, int fill) {
        if (shadow > 0) g.fill(x + shadow, y + shadow, x + w + shadow, y + h + shadow, INK);
        g.fill(x, y, x + w, y + h, INK);
        g.fill(x + border, y + border, x + w - border, y + h - border, fill);
    }

    /** Przycisk albo pole: on = wybrane, hot = pod myszą. */
    static void field(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, boolean hot, boolean active) {
        box(g, x, y, w, h, 1, active ? 1 : 0, on ? FILL : hot ? HOT : BG2);
        if (!active) g.fill(x, y, x + w, y + h, alpha(BG, 0.45));
    }
    /** Tekst na polu: na musztardzie zawsze ciemny. */
    static int on(boolean on, boolean active) { return on ? INK : active ? TEXT : DIM; }

    static int alpha(int c, double a) { return (int) (Math.clamp(a, 0, 1) * (c >>> 24)) << 24 | c & 0xFFFFFF; }
    /** Płynne dojście do 1: szybko na starcie, wolno na końcu. */
    static double ease(double x) { x = Math.clamp(x, 0, 1); return 1 - Math.pow(1 - x, 3); }

    /** Panel HUD-u: gruba ramka, twardy cień i kolorowy pasek pod górną krawędzią. */
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
        box(g, x, y, w, h, 2, 3, BG);
        g.fill(x + 2, y + 2, x + w - 2, y + 4, accent);
    }

    static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double v, int color) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, INK);
        g.fill(x, y, x + w, y + h, TRACK);
        int f = (int) Math.round(w * Math.clamp(v, 0, 1));
        if (f > 0) g.fill(x, y, x + f, y + h, color);
    }

    /** Tekst w skali, x to lewy brzeg albo środek. */
    static void big(GuiGraphicsExtractor g, Font f, String s, float x, float y, float scale, int color, boolean center) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        text(g, f, s, center ? -f.width(s) / 2 : 0, 0, color);
        g.pose().popMatrix();
    }

    static void face(GuiGraphicsExtractor g, String uuid, int x, int y, int size, int border) {
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, border);
        var c = Minecraft.getInstance().getConnection();
        var info = c == null ? null : c.getPlayerInfo(UUID.fromString(uuid));
        if (info == null) g.fill(x, y, x + size, y + size, BG2);
        else PlayerFaceExtractor.extractRenderState(g, info.getSkin(), x, y, size);
    }

    static void item(GuiGraphicsExtractor g, String id, int x, int y) {
        g.fakeItem(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))), x, y);
    }

    static String cut(Font f, String s, int w) { return f.width(s) <= w ? s : f.plainSubstrByWidth(s, w - f.width("...")) + "..."; }

    /** Mała kłódka 7x9 rysowana prostokątami. */
    static void lock(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 1, y, x + 6, y + 1, color);
        g.fill(x + 1, y, x + 2, y + 4, color);
        g.fill(x + 5, y, x + 6, y + 4, color);
        g.fill(x, y + 4, x + 7, y + 9, color);
        g.fill(x + 3, y + 5, x + 4, y + 8, INK);
    }

    /** Mały zegar 9x9 do cooldownu. */
    static void clock(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 2, y, x + 7, y + 9, color);
        g.fill(x, y + 2, x + 9, y + 7, color);
        g.fill(x + 1, y + 1, x + 8, y + 8, color);
        g.fill(x + 4, y + 2, x + 5, y + 5, INK);
        g.fill(x + 4, y + 4, x + 7, y + 5, INK);
    }

    static String time(int s) { return s / 60 + ":" + String.format("%02d", s % 60); }

    /** Łamie tekst do szerokości; ostatni kawałek jest zawsze na końcu listy. */
    static java.util.List<String> wrap(Font f, String s, int w) {
        java.util.List<String> r = new java.util.ArrayList<>();
        while (f.width(s) > w) {
            int at = s.lastIndexOf(' ', Math.max(1, f.plainSubstrByWidth(s, w).length()));
            if (at <= 0) break;
            r.add(s.substring(0, at));
            s = s.substring(at + 1);
        }
        r.add(s);
        return r;
    }

    /** Końcówka wersu w kolorze swojego rymu (group = -1: bez rymu), z pulsującą poświatą. */
    static void rhymed(GuiGraphicsExtractor g, Font f, String s, int group, int x, int y, double a, double glow) {
        if (group < 0) { text(g, f, s, x, y, alpha(TEXT, a)); return; }
        int sp = s.lastIndexOf(' ') + 1, c = RHYME[group % RHYME.length];
        String head = s.substring(0, sp), end = s.substring(sp);
        int ex = x + f.width(head), ew = f.width(end);
        for (int i = 3; i > 0; i--) g.fill(ex - i, y - i + 1, ex + ew + i - 1, y + 7 + i, alpha(c, a * glow * 0.1));
        text(g, f, head, x, y, alpha(TEXT, a));
        text(g, f, end, ex, y, alpha(c, a));
    }
}
