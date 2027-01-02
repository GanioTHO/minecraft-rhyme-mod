package rymcraft.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rymcraft.RhymeMod;

/** Tytuł przy nicku: na czacie i nad głową. */
@Mixin(Player.class)
abstract class NameMixin {
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void rymcraft$title(CallbackInfoReturnable<Component> cir) { cir.setReturnValue(RhymeMod.nick((Player) (Object) this, cir.getReturnValue())); }
}
