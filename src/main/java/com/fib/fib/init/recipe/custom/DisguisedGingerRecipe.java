package com.fib.fib.init.recipe.custom;

import com.fib.fib.init.item.ModItems;
import com.fib.fib.init.item.custom.UnstableGingerItem;
import com.fib.fib.init.recipe.ModRecipes;
import com.fib.fib.miscellaneous.DisguisedGingerHandler;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * 伪装的姜特殊合成配方：
 * 1× 姜 + 1× 任意食物 → 1× 伪装的姜（原食物不消耗，保留在合成格中；输出物与原食物 ID、名称、描述、纹理完全一致）。
 */
public class DisguisedGingerRecipe extends CustomRecipe {

    public DisguisedGingerRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    private static boolean isValidDisguiseTarget(ItemStack stack) {
        return !stack.isEmpty()
                && !stack.is(ModItems.UNSTABLE_GINGER.get())
                && !(stack.getItem() instanceof UnstableGingerItem)
                && stack.isEdible()
                && !DisguisedGingerHandler.isDisguisedGinger(stack);
    }

    @Override
    public boolean matches(CraftingContainer inv, Level level) {
        boolean foundGinger = false;
        boolean foundFood = false;

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;

            if (stack.is(ModItems.UNSTABLE_GINGER.get())) {
                if (foundGinger) return false;
                foundGinger = true;
            } else if (isValidDisguiseTarget(stack)) {
                if (foundFood) return false;
                foundFood = true;
            } else {
                return false;
            }
        }
        return foundGinger && foundFood;
    }

    @Override
    public ItemStack assemble(CraftingContainer inv, RegistryAccess access) {
        ItemStack food = ItemStack.EMPTY;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (isValidDisguiseTarget(stack)) {
                food = stack;
                break;
            }
        }
        if (food.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack disguised = food.copy();
        disguised.setCount(1);
        DisguisedGingerHandler.markDisguisedGinger(disguised);
        return disguised;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingContainer inv) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(inv.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (isValidDisguiseTarget(stack)) {
                ItemStack kept = stack.copy();
                kept.setCount(1);
                remaining.set(i, kept);
            }
        }
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.DISGUISED_GINGER_SERIALIZER.get();
    }
}
