package rymcraft.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rymcraft.RhymeMod;

/** To samo co przy stole, dla ulepszeń netherytowych. */
@Mixin(SmithingMenu.class)
abstract class SmithingMenuMixin extends ItemCombinerMenu {
    private SmithingMenuMixin() { super(null, 0, null, null, null); }
    @Inject(method = "createResult", at = @At("TAIL"))
    private void rymcraft$tree(CallbackInfo ci) {
        if (player instanceof ServerPlayer p && !RhymeMod.mayCraft(p, resultSlots.getItem(0))) resultSlots.setItem(0, ItemStack.EMPTY);
    }
}
