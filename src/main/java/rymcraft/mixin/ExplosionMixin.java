package rymcraft.mixin;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rymcraft.Chests;

/** Wybuch nie otwiera skrzynki na hasło. */
@Mixin(ServerExplosion.class)
abstract class ExplosionMixin {
    @Shadow @Final private ServerLevel level;
    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void rymcraft$chests(List<BlockPos> blocks, CallbackInfo ci) { blocks.removeIf(p -> Chests.locked(level, p)); }
}
