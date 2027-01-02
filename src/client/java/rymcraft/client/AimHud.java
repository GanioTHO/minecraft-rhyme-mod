package rymcraft.client;

import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.world.phys.*;
import rymcraft.BlockTypes;
import static rymcraft.client.Ui.*;

/** Cooldowny i progi poza bitwą: lista w menu gry i ikonka przy celowniku na zablokowanym bloku: kłódka z progiem albo zegar z cooldownem. */
final class AimHud {
    /** Lista cooldownów po przegranych w menu gry (Esc). */
    static void pause(net.minecraft.client.gui.screens.Screen s, GuiGraphicsExtractor g) {
        Font f = Minecraft.getInstance().font;
        int y = 8;
        for (BlockTypes.Type t : BlockTypes.ALL.values()) {
            RhymeClient.Info i = RhymeClient.types.get(t.id());
            if (i == null || i.open() || i.cooldown() == 0) continue;
            if (y == 8) { g.text(f, RhymeClient.tr("Cooldown po przegranej", "Cooldown after a loss"), 8, y, CREAM); y += 13; }
            box(g, 8, y, 112, 20, 1, 2, BG);
            item(g, t.icon(), 10, y + 2);
            text(g, f, t.name(RhymeClient.settings.ui), 30, y + 7, TEXT);
            text(g, f, time(i.cooldown()), 114 - f.width(time(i.cooldown())), y + 7, RED);
            y += 23;
        }
    }

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null || mc.player.isCreative() || mc.player.isSpectator() || !mc.options.getCameraType().isFirstPerson()) return;
        if (!(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return;
        var b = mc.level.getBlockState(h.getBlockPos());
        BlockTypes.Type t = b.is(net.minecraft.world.level.block.Blocks.END_PORTAL_FRAME) ? BlockTypes.ALL.get("end") : BlockTypes.of(b);
        RhymeClient.Info i = t == null ? null : RhymeClient.types.get(t.id());
        if (i == null || i.open()) return;
        int x = g.guiWidth() / 2 + 9, y = g.guiHeight() / 2 - 4, cd = i.cooldown();
        if (cd > 0) clock(g, x, y, 0xFFFF8468);
        else lock(g, x + 1, y, TIER_WORLD[t.tier()]);
        g.text(mc.font, cd > 0 ? time(cd) : String.valueOf(i.need()), x + 12, y + 1, cd > 0 ? 0xFFFF8468 : CREAM);
    }
}
