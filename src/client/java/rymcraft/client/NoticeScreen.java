package rymcraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import static rymcraft.client.RhymeClient.*;
import static rymcraft.client.Ui.*;

/** Informacja przy pierwszym wejściu: bitwy są nagrywane i kto je dostaje. Wraca, gdy serwer zmieni tę zasadę. */
final class NoticeScreen extends PanelScreen {
    private final String key;
    private NoticeScreen(String key) { super("Rhyme Mod"); this.key = key; }

    private static String where() {
        var s = Minecraft.getInstance().getCurrentServer();
        return (s == null ? "lokalnie" : s.ip) + (rules.shareAll ? "/wszyscy" : "/wybor");
    }
    static void maybe(Minecraft mc) { if (!settings.notices.contains(where())) show(); }
    static void show() { Minecraft.getInstance().gui.setScreen(new NoticeScreen(where())); }

    @Override protected void init() {
        frame(300, 150);
        begin();
        if (!rules.shareAll) button(x0 + 10, bottom - 44, w - 20, () -> tr("Udostępniaj moje nawijki: ", "Share my verses: ") + yes(settings.shareTakes), () -> { settings.shareTakes ^= true; hello(); });
        button(x0 + w / 2 - 60, bottom - 23, 120, () -> tr("Rozumiem", "Got it"), this::onClose);
    }

    @Override protected void body(GuiGraphicsExtractor g) {
        text(g, font, tr("Bitwy są nagrywane", "Battles are recorded"), x0 + 10, top + 8, ACC);
        int y = para(g, tr("Gdy nawijasz w bitwie, mod nagrywa Twój głos i zapisuje tekst. Ikonka NAGRYWAM pokazuje kiedy. Zwykłej rozmowy nie nagrywa nigdy.", "While you rap in a battle, the mod records your voice and saves the lyrics. The REC icon shows when. Normal talk is never recorded."), x0 + 10, top + 22, w - 20, 5, TEXT);
        para(g, rules.shareAll ? tr("Na tym serwerze nagrania i teksty wszystkich trafiają do wspólnej historii i każdy gracz może je odsłuchać.", "On this server everyone's recordings and lyrics go to a shared history that every player can replay.")
            : tr("Na tym serwerze każdy sam decyduje, czy jego nawijki trafiają do wspólnej historii. Możesz to zmienić w K, Ustawienia, Moje.", "On this server each player decides whether their verses go to the shared history. You can change it in K, Settings, Mine."), x0 + 10, y + 4, w - 20, 4, TEXT);
    }

    @Override public void removed() { settings.notices.add(key); settings.save(); }
}
