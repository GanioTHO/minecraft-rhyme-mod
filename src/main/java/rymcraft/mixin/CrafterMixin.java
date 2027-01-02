package rymcraft.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import rymcraft.RhymeMod;

/** Wytwarzacz nie omija drzewka: rzeczy z drzewka robi się tylko ręcznie. */
@Mixin(CrafterBlock.class)
abstract class CrafterMixin {
    @ModifyExpressionValue(method = "dispenseFrom", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack rymcraft$tree(ItemStack result) { return RhymeMod.inTree(result) ? ItemStack.EMPTY : result; }
}
