package rymcraft.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rymcraft.Placed;

/** Zapamiętuje bloki postawione ręcznie, żeby podwójny drop nie pozwalał ich rozmnażać. */
@Mixin(Block.class)
abstract class BlockMixin {
    @Inject(method = "setPlacedBy", at = @At("HEAD"))
    private void rymcraft$placed(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack, CallbackInfo ci) {
        if (level instanceof ServerLevel l) Placed.add(l, pos, state);
    }
}
