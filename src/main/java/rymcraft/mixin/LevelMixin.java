package rymcraft.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rymcraft.*;

/** Wither, smok i inne moby nie rozbijają skrzynki na hasło, sceny ani areny. */
@Mixin(Level.class)
abstract class LevelMixin {
    private boolean rymcraft$safe(BlockPos p) { Level l = (Level) (Object) this; return Chests.locked(l, p) || Meetups.guarded(l, p); }
    @Inject(method = "removeBlock", at = @At("HEAD"), cancellable = true)
    private void rymcraft$remove(BlockPos pos, boolean moved, CallbackInfoReturnable<Boolean> cir) { if (rymcraft$safe(pos)) cir.setReturnValue(false); }
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true)
    private void rymcraft$destroy(BlockPos pos, boolean drop, Entity by, int depth, CallbackInfoReturnable<Boolean> cir) { if (rymcraft$safe(pos)) cir.setReturnValue(false); }
}
