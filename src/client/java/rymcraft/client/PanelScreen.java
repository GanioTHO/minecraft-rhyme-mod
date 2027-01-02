package rymcraft.client;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** Okno moda: ramka z nagłówkiem, przyciski, suwaki, listy rozwijane, pola tekstowe i płynne wjeżdżanie. */
abstract class PanelScreen extends Screen {
    protected static final int H = 19; // odstęp między wierszami pól
    protected int x0, top, w, bottom;
    private final long born = System.nanoTime();
    /** Treść jedzie z boku po zmianie zakładki: od kiedy i w którą stronę. */
    private static long turned;
    private static int side;

    protected PanelScreen(String title) { super(Component.literal(title)); }

    void rebuild() { rebuildWidgets(); }

    /** Treść pod przyciskami. */
    protected abstract void body(GuiGraphicsExtractor g);

    protected void frame(int wide, int high) {
        w = Math.min(wide, width - 12);
        int h = Math.min(high, height - 36);
        x0 = (width - w) / 2;
        top = Math.max(26, (height - h) / 2 + 8);
        bottom = top + h;
    }
    protected static void turn(int dir) { side = dir; turned = System.nanoTime(); }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        float up = (float) ((1 - move((System.nanoTime() - born) / 1e9, 0.28)) * (height - top + 30));
        g.pose().pushMatrix();
        g.pose().translate(0, up);
        box(g, x0 - 2, top - 22, w + 4, bottom - top + 24, 2, 4, BG);
        g.fill(x0, top - 20, x0 + w, top, ORANGE); // nagłówek
        g.fill(x0, top, x0 + w, top + 1, INK);
        text(g, font, "Rhyme Mod", x0 + 8, top - 14, CREAM);
        double k = 1 - move((System.nanoTime() - turned) / 1e9, 0.22);
        boolean clip = k > 0.001 && up < 0.5f;
        if (clip) { // nagłówek stoi, jedzie tylko treść
            for (AbstractWidget b : head) b.extractRenderState(g);
            g.enableScissor(x0, top + 1, x0 + w, bottom);
            g.pose().translate((float) (k * side * w), 0);
        }
        body(g); // najpierw treść, potem przyciski, żeby rozwinięta lista wszystko zakrywała
        super.extractRenderState(g);
        if (clip) g.disableScissor();
        g.pose().popMatrix();
        drawTip(g);
    }

    // ---- opis opcji po najechaniu ----

    private final Map<AbstractWidget, String> tips = new IdentityHashMap<>();
    protected String tip = "";
    private String shown = "";
    private long tipAt;

    /** Opis następnego dodanego pola, widoczny po najechaniu na nie. */
    protected void tip(String pl, String en) { tip = tr(pl, en); }
    private <T extends AbstractWidget> T tipped(T b) { if (!tip.isEmpty()) tips.put(b, tip); tip = ""; return b; }

    private void drawTip(GuiGraphicsExtractor g) {
        AbstractWidget b = openList != null ? null : tips.keySet().stream().filter(AbstractWidget::isHovered).findFirst().orElse(null);
        String s = b == null ? "" : tips.get(b);
        if (!s.equals(shown)) { shown = s; tipAt = System.nanoTime(); }
        if (b == null || System.nanoTime() - tipAt < 350_000_000L) return; // nie miga przy samym przejeżdżaniu myszką
        List<String> l = wrap(font, s, 190);
        int tw = l.stream().mapToInt(font::width).max().orElse(0) + 12, th = l.size() * 10 + 8, x = Math.clamp(b.getX(), 4, Math.max(4, width - tw - 4)), y = b.getY() + b.getHeight() + 4;
        if (y + th > height - 4) y = b.getY() - th - 4;
        g.nextStratum();
        box(g, x, y, tw, th, 1, 2, CREAM);
        for (int i = 0; i < l.size(); i++) text(g, font, l.get(i), x + 6, y + 5 + i * 10, INK);
    }

    protected final List<AbstractWidget> head = new ArrayList<>();

    // ---- lista rozwijana ----

    protected String openList; // etykieta otwartej listy
    private int scroll;
    private Runnable addOptions;
    private final List<AbstractButton> options = new ArrayList<>();

    /** Wołane na początku i na końcu init(): lista ma się rysować na wierzchu. */
    protected void begin() { addOptions = null; options.clear(); head.clear(); tips.clear(); tip = ""; }
    protected void finish() { if (addOptions != null) addOptions.run(); }

    /** Pole z listą. multi = zaznacza się kilka pozycji, a lista zostaje otwarta. */
    protected AbstractButton select(int x, int y, int w, String label, List<String> names, List<Integer> on, boolean multi, IntConsumer pick) {
        String value = names.isEmpty() ? "-" : on.size() == 1 ? names.get(Math.min(on.getFirst(), names.size() - 1)) : on.size() + tr(" wybrane", " selected");
        AbstractButton[] b = new AbstractButton[1];
        b[0] = custom(x, y, w, 16, label + value, () -> { openList = label; scroll = multi ? 0 : on.getFirst() - 4; rebuildWidgets(); }, (g, hot) -> {
            boolean open = label.equals(openList);
            field(g, x, y, w, 16, false, hot || open, b[0].active);
            text(g, font, label, x + 5, y + 4, DIM);
            text(g, font, cut(font, value, w - font.width(label) - 18), x + 5 + font.width(label), y + 4, on(false, b[0].active));
            for (int i = 0; i < 3; i++) g.fill(x + w - 11 + i, y + 6 + i, x + w - 6 - i, y + 7 + i, b[0].active ? TEXT : DIM); // strzałka
        });
        if (label.equals(openList) && !names.isEmpty()) addOptions = () -> {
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

    // ---- klocki ----

    protected interface Draw { void draw(GuiGraphicsExtractor g, boolean hot); }

    protected AbstractButton custom(int x, int y, int w, int h, String name, Runnable click, Draw draw) {
        AbstractButton b = new AbstractButton(x, y, w, h, Component.literal(name)) {
            @Override public void onPress(InputWithModifiers in) { click.run(); }
            @Override protected void extractContents(GuiGraphicsExtractor g) { draw.draw(g, active && (isHovered() || isFocused())); }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        };
        return addRenderableWidget(tipped(b));
    }

    protected AbstractButton button(int x, int y, int w, Supplier<String> label, Runnable click) {
        AbstractButton[] b = new AbstractButton[1];
        return b[0] = custom(x, y, w, 16, label.get(), click, (g, hot) -> {
            boolean act = b[0].active;
            field(g, x, y, w, 16, false, hot, act);
            center(g, font, cut(font, label.get(), w - 4), x + w / 2 + 1, y + 4, on(false, act));
        });
    }

    /** Rząd małych zakładek z opisami. */
    protected void tabs(int x, int y, int tw, String[] names, String[] about, int on, IntConsumer pick) {
        for (int i = 0; i < names.length; i++) {
            int k = i, tx = x + i * (tw + 2);
            tip = about[i];
            custom(tx, y, tw, 14, names[i], () -> { if (k != on) { turn(k > on ? 1 : -1); openList = null; pick.accept(k); rebuildWidgets(); } }, (g, hot) -> {
                field(g, tx, y, tw, 14, on == k, hot, true);
                center(g, font, cut(font, names[k], tw - 4), tx + tw / 2, y + 3, on(on == k, true));
            });
        }
    }

    protected AbstractSliderButton slider(int x, int y, int w, int color, int min, int max, int step, int val, IntFunction<String> label, IntConsumer set) {
        return addRenderableWidget(tipped(new AbstractSliderButton(x, y, w, 16, Component.literal(label.apply(val)), Math.clamp((double) (val - min) / (max - min), 0, 1)) {
            private int v() { return min + (int) Math.round(value * (max - min) / step) * step; }
            @Override protected void updateMessage() { setMessage(Component.literal(label.apply(v()))); }
            @Override protected void applyValue() { set.accept(v()); }
            @Override public void extractWidgetRenderState(GuiGraphicsExtractor g) {
                int x = getX(), y = getY(), w = getWidth(), h = getHeight(), at = (int) Math.round(value * (w - 3));
                boolean hot = active && (isHovered() || isFocused());
                field(g, x, y, w, h, false, hot, active);
                g.fill(x + 1, y + 1, x + Math.max(1, at), y + h - 1, alpha(color, active ? 1 : 0.4));
                g.fill(x + at, y, x + at + 3, y + 4, INK); // uchwyt tylko na brzegach, żeby nie zasłaniał napisu
                g.fill(x + at, y + h - 4, x + at + 3, y + h, INK);
                center(g, font, cut(font, getMessage().getString(), w - 6), x + w / 2, y + 4, active ? TEXT : DIM);
                handleCursor(g);
            }
        }));
    }

    /** Pole do pisania. Treść trzyma ten, kto je dodał, więc odświeżenie okna jej nie kasuje. */
    protected EditBox input(int x, int y, int w, String hint, String value, int max, Consumer<String> changed) {
        EditBox[] box = new EditBox[1];
        custom(x, y, w, 16, hint, () -> {}, (g, hot) -> {
            field(g, x, y, w, 16, false, false, true);
            if (box[0].getValue().isEmpty() && !box[0].isFocused()) text(g, font, cut(font, hint, w - 10), x + 5, y + 4, DIM);
        }).active = false;
        EditBox e = box[0] = new EditBox(font, x + 5, y + 4, w - 10, 12, Component.literal(hint));
        e.setBordered(false);
        e.setMaxLength(max);
        e.setTextColor(TEXT);
        e.setTextShadow(false);
        e.setValue(value);
        e.setResponder(changed);
        return addRenderableWidget(e);
    }

    protected static String yes(boolean b) { return b ? tr("tak", "yes") : tr("nie", "no"); }

    /** Tekst łamany do max linijek, zwraca y pod nim. */
    protected int para(GuiGraphicsExtractor g, String s, int x, int y, int w, int max, int color) {
        for (String k : wrap(font, s, w).stream().limit(max).toList()) { text(g, font, cut(font, k, w), x, y, color); y += 10; }
        return y + 1;
    }

    @Override public boolean isPauseScreen() { return false; }
}
