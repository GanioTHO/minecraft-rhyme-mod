package rymcraft.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rymcraft.RhymeMod;

/** Chwila, w której mob bierze gracza na cel, to szansa na wyzwanie. */
@Mixin(Mob.class)
abstract class MobMixin {
    @Shadow private LivingEntity target;
    @Inject(method = "setTarget", at = @At("HEAD"))
    private void rymcraft$aggro(LivingEntity to, CallbackInfo ci) {
        if (to instanceof ServerPlayer p && target != p && RhymeMod.game != null) RhymeMod.aggro((Mob) (Object) this, p);
    }
}
