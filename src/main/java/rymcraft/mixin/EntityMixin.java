package rymcraft.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Portal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rymcraft.RhymeMod;

/** Portal do niewywalczonego wymiaru nie rusza. */
@Mixin(Entity.class)
abstract class EntityMixin {
    @Inject(method = "setAsInsidePortal", at = @At("HEAD"), cancellable = true)
    private void rymcraft$gate(Portal portal, BlockPos pos, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer p && RhymeMod.game != null && !RhymeMod.game.mayEnter(p, portal)) ci.cancel();
    }
}
