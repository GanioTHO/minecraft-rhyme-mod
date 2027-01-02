package rymcraft.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
    /** low: najniższy brzeg paneli u góry w tej klatce, shift: to samo z poprzedniej. */
    static int low, shift;
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
        box(g, x, y, w, h, 2, 3, BG);
        if (y < 20) low = Math.max(low, (int) ((y + h) * Film.zoom()));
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

    /** Ikonka przedmiotu w skali. */
    static void big(GuiGraphicsExtractor g, String id, int x, int y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        item(g, id, 0, 0);
        g.pose().popMatrix();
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

    /** Kawałek wersu po złamaniu; marks = numer rymu każdego słowa. */
    record Row(String text, int[] marks) {}

    /** Łamie wers i rozdziela po kawałkach kolory rymów. */
    static java.util.List<Row> rows(Font f, String line, JsonArray marks, int w) {
        java.util.List<Row> r = new java.util.ArrayList<>();
        int at = 0;
        for (String s : wrap(f, line, w)) {
            int[] m = new int[s.split(" ").length];
            for (int i = 0; i < m.length; i++, at++) m[i] = marks != null && at < marks.size() ? marks.get(at).getAsInt() : -1;
            r.add(new Row(s, m));
        }
        return r;
    }
    static JsonArray marks(JsonObject take, int line) {
        JsonArray m = take.has("marks") ? take.getAsJsonArray("marks") : null;
        return m == null || line >= m.size() ? null : m.get(line).getAsJsonArray();
    }

    /** Wers, w którym każde rymujące się słowo ma kolor swojego rymu i pulsującą poświatę. */
    static void rhymed(GuiGraphicsExtractor g, Font f, Row r, int x, int y, double a, double glow) {
        String[] w = r.text.split(" ");
        for (int i = 0; i < w.length; i++) {
            int k = i < r.marks.length ? r.marks[i] : -1, ww = f.width(w[i]);
            if (k >= 0) for (int j = 3; j > 0; j--) g.fill(x - j, y - j + 1, x + ww + j - 1, y + 7 + j, alpha(RHYME[k % RHYME.length], a * glow * 0.1));
            text(g, f, w[i], x, y, alpha(k < 0 ? TEXT : RHYME[k % RHYME.length], a));
            x += ww + f.width(" ");
        }
    }

    /** Ile z ruchu już się wykonało, 0..1. Przy wyłączonych animacjach od razu 1. */
    static double move(double seconds, double length) { return RhymeClient.settings.anim ? ease(seconds / length) : 1; }

    // ---- przeciwnik na obrazku: duży blok albo żywy model moba ----

    private static String foeId = "", bad = "";
    private static Entity foe;

    /** Blok, mob albo boss wpisany w prostokąt. angle = obrót moba w stopniach. */
    static void foe(GuiGraphicsExtractor g, String entity, String item, int x0, int y0, int x1, int y1, float angle) {
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0 || x1 < 0 || x0 > g.guiWidth()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!entity.isEmpty() && mc.level != null) try {
            if (!entity.equals(foeId) || foe == null || foe.level() != mc.level) {
                foe = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(entity)).create(mc.level, EntitySpawnReason.COMMAND);
                foe.setId(-7001); // model bez numeru nie da się narysować
                foeId = entity;
            }
            var s = state(mc, foe);
            if (s instanceof LivingEntityRenderState l) { l.bodyRot = 180 + angle; l.yRot = 0; l.xRot = 0; }
            boolean dragon = entity.endsWith("ender_dragon");
            float size = dragon ? h * 0.13f : Math.min(h * 0.9f / s.boundingBoxHeight, w * 0.8f / s.boundingBoxWidth);
            g.entity(s, size, new Vector3f(0, dragon ? 1.5f : s.boundingBoxHeight / 2, 0), new Quaternionf().rotateZ((float) Math.PI), new Quaternionf(), x0, y0, x1, y1);
            return;
        } catch (RuntimeException e) { if (!bad.equals(entity)) rymcraft.RhymeMod.LOG.warn("Model {} na obrazku", entity, e); bad = foeId = entity; foe = null; } // model, którego nie da się tak pokazać: zostaje przedmiot
        var st = new TrackingItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(st, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item))), ItemDisplayContext.GUI, mc.level, null, 0);
        g.guiRenderState.addPicturesInPictureState(new BigItem(st, x0, y0, x1, y1, Math.min(w, h), null));
    }
    private static EntityRenderState state(Minecraft mc, Entity e) {
        EntityRenderer<? super Entity, ?> r = mc.getEntityRenderDispatcher().getRenderer(e);
        EntityRenderState s = r.createRenderState(e, 1);
        s.shadowPieces.clear();
        s.outlineColor = 0;
        return s;
    }

    /** Przedmiot narysowany w dowolnej wielkości, a nie powiększony z ikonki. */
    record BigItem(TrackingItemStackRenderState item, int x0, int y0, int x1, int y1, float scale, ScreenRectangle scissorArea) implements PictureInPictureRenderState {
        @Override public ScreenRectangle bounds() { return PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea); }
    }
    static final class BigItemRenderer extends PictureInPictureRenderer<BigItem> {
        @Override public Class<BigItem> getRenderStateClass() { return BigItem.class; }
        @Override protected void renderToTexture(BigItem s, PoseStack pose, SubmitNodeCollector out) {
            pose.scale(1, -1, -1);
            Minecraft.getInstance().gameRenderer.lighting().setupFor(s.item.usesBlockLight() ? Lighting.Entry.ITEMS_3D : Lighting.Entry.ITEMS_FLAT);
            s.item.submit(pose, out, 15728880, OverlayTexture.NO_OVERLAY, 0);
        }
        @Override protected float getTranslateY(int height, int guiScale) { return height / 2f; }
        @Override protected String getTextureLabel() { return "rymcraft_item"; }
    }
}
