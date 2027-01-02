package rymcraft.mixin;

import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rymcraft.*;

/** Tłok nie rusza skrzynki na hasło (shulkera by rozbił) ani sceny. */
@Mixin(PistonBaseBlock.class)
abstract class PistonMixin {
    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private static void rymcraft$stay(BlockState state, Level level, BlockPos pos, Direction dir, boolean destroy, Direction facing, CallbackInfoReturnable<Boolean> cir) {
        if (Chests.locked(level, pos) || Meetups.guarded(level, pos)) cir.setReturnValue(false);
    }
}
