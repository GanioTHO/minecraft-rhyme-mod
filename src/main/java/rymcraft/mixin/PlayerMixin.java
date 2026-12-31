package rymcraft.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rymcraft.RhymeMod;

/** Zablokowany blok kopie się z prędkością 0, więc nie pęka ani u gracza, ani na serwerze. */
@Mixin(Player.class)
abstract class PlayerMixin {
    @Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
    private void rymcraft$locked(BlockState state, CallbackInfoReturnable<Float> cir) {
        if (RhymeMod.locked((Player) (Object) this, state)) cir.setReturnValue(0f);
    }
}
