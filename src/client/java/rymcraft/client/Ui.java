package rymcraft.client;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Wspólny wygląd HUD-u i ustawień: kolory i kilka klocków do rysowania. */
final class Ui {
    static final int BG = 0xE6171320, BG2 = 0xFF241D33, LINE = 0xFF3A3050, TEXT = 0xFFF4F0FF, DIM = 0xFFA79FBD, GOLD = 0xFFFFC83D, GREEN = 0xFF5BE38A, RED = 0xFFFF5D6C;
    /** Kolor pierwszego i drugiego gracza. */
    static final int[] SIDE = {0xFF43C6F5, 0xFFFF6BA6};
    /** Poziomy trudności: łatwy, średni, trudny, hardkor. */
    static final int[] TIER = {0xFF5BE38A, 0xFFFFC83D, 0xFFFF8A3D, 0xFFC77DFF};
    /** Kolory kolejnych rymów w zwrotce. */
    static final int[] RHYME = {0xFFFFC83D, 0xFF5BE3D0, 0xFFFF8AD0, 0xFFB0E35B};

    static int alpha(int c, double a) { return (int) (Math.clamp(a, 0, 1) * (c >>> 24)) << 24 | c & 0xFFFFFF; }
    /** Płynne dojście do 1: szybko na starcie, wolno na końcu. */
    static double ease(double x) { x = Math.clamp(x, 0, 1); return 1 - Math.pow(1 - x, 3); }

    /** Panel ze ściętymi rogami i kolorowym paskiem na górze. */
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
        g.fill(x + 1, y, x + w - 1, y + h, BG);
        g.fill(x, y + 1, x + 1, y + h - 1, BG);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, BG);
        g.fill(x + 1, y, x + w - 1, y + 2, accent);
    }

    static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double v, int color) {
        g.fill(x, y, x + w, y + h, BG2);
        int f = (int) Math.round(w * Math.clamp(v, 0, 1));
        if (f > 0) g.fill(x, y, x + f, y + h, color);
    }

    /** Tekst w skali, x to lewy brzeg albo środek. */
    static void big(GuiGraphicsExtractor g, Font f, String s, float x, float y, float scale, int color, boolean center) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        g.text(f, s, center ? -f.width(s) / 2 : 0, 0, color);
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
}
