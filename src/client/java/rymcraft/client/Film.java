package rymcraft.client;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/** Tryb nagrywania: okno gry w proporcjach filmu (także na ultrawide), panele dopasowane do kadru i bez zbędnych dodatków na ekranie. */
final class Film {
    private static int oldW, oldH;
    private static boolean oldFull, on;

    static boolean on() { return on; }
    /** Powiększenie paneli moda: w filmie zajmują stałą część kadru, niezależnie od skali interfejsu. Wychodzi zawsze całkowita liczba pikseli na piksel czcionki, żeby napisy były ostre. */
    static float zoom() {
        if (!on) return 1;
        Window w = Minecraft.getInstance().getWindow();
        double want = w.getWidth() * (RhymeClient.settings.film == 2 ? 0.78 : 0.36) / 236; // 236 = szerokość panelu bitwy
        return (float) (Math.max(1, Math.round(want)) / (double) w.getGuiScale());
    }

    static void set(int mode) {
        Minecraft mc = Minecraft.getInstance();
        Window w = mc.getWindow();
        if (mode == 0) { off(); return; }
        if (!on) { oldW = w.getScreenWidth(); oldH = w.getScreenHeight(); oldFull = mc.options.fullscreen().get(); }
        on = true;
        RhymeClient.settings.film = mode;
        var m = w.findBestMonitor();
        int high = m == null ? 1080 : m.currentMode().getHeight(), wide = m == null ? 1920 : m.currentMode().getWidth();
        int[][] sizes = mode == 1 ? new int[][]{{2560, 1440}, {1920, 1080}, {1600, 900}, {1280, 720}, {854, 480}} : new int[][]{{1080, 1920}, {720, 1280}, {540, 960}, {405, 720}};
        for (int[] s : sizes) if (s[0] <= wide && s[1] <= high - 60 || s == sizes[sizes.length - 1]) { // zapas na belkę okna i pasek zadań
            w.setWindowed(s[0], s[1]);
            break;
        }
    }

    static void off() {
        RhymeClient.settings.film = 0;
        if (!on) return;
        on = false;
        Window w = Minecraft.getInstance().getWindow();
        if (oldFull) w.setFullscreen(true); else w.setWindowed(oldW, oldH);
    }
}
