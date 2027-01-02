package rymcraft.mixin.client;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rymcraft.client.RhymeClient;

/** Tytuł i miejsce w rankingu przy nicku na liście pod Tab. */
@Mixin(PlayerTabOverlay.class)
public class TabListMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void rymcraft$title(PlayerInfo info, CallbackInfoReturnable<Component> cir) { cir.setReturnValue(RhymeClient.nick(info.getProfile().id(), cir.getReturnValue())); }
}
