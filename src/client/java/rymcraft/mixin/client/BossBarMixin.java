package rymcraft.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rymcraft.client.RhymeClient;

/** Pasek życia bossa zjeżdża pod panel moda, zamiast się z nim nakładać. */
@Mixin(BossHealthOverlay.class)
abstract class BossBarMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void rymcraft$down(GuiGraphicsExtractor g, CallbackInfo ci) {
        int y = RhymeClient.panelBottom();
        if (y > g.guiHeight() * 0.6) { ci.cancel(); return; } // wyniki na cały ekran
        g.pose().pushMatrix();
        g.pose().translate(0, y);
    }
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void rymcraft$up(GuiGraphicsExtractor g, CallbackInfo ci) { if (!ci.isCancelled()) g.pose().popMatrix(); }
}
