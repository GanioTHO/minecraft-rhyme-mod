package rymcraft.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import rymcraft.RhymeMod;

/** Stół nie pokazuje wyniku, którego gracz nie ma jeszcze w drzewku. */
@Mixin(CraftingMenu.class)
abstract class CraftingMenuMixin {
    @ModifyExpressionValue(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack rymcraft$tree(ItemStack result, @Local(argsOnly = true) Player player) {
        return player instanceof ServerPlayer p && !RhymeMod.mayCraft(p, result) ? ItemStack.EMPTY : result;
    }
}
