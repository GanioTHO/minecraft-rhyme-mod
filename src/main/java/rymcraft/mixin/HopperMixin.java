package rymcraft.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rymcraft.Chests;

/** Lej nie wyciąga rzeczy ze skrzynki na hasło. */
@Mixin(HopperBlockEntity.class)
abstract class HopperMixin {
    @Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true)
    private static void rymcraft$chests(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> cir) {
        if (Chests.locked(level, BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1, hopper.getLevelZ()))) cir.setReturnValue(false);
    }
}
