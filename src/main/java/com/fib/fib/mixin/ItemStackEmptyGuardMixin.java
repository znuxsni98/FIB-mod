package com.fib.fib.mixin;

import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 防止第三方模组（例如 Spore ArmedInfected#enchantItems）对空槽位返回的
 * 全局单例 ItemStack.EMPTY 调用 enchant / addTagElement，从而污染全服所有空物品堆栈的 NBT。
 */
@Mixin(ItemStack.class)
public abstract class ItemStackEmptyGuardMixin {

    @Shadow
    public abstract boolean isEmpty();

    @Inject(method = "enchant", at = @At("HEAD"), cancellable = true)
    private void fib$guardEmptyEnchant(Enchantment enchantment, int level, CallbackInfo ci) {
        if (this.isEmpty()) {
            ci.cancel();
        }
    }

    @Inject(method = "addTagElement", at = @At("HEAD"), cancellable = true)
    private void fib$guardEmptyAddTagElement(String key, Tag tag, CallbackInfo ci) {
        if ((Object) this == ItemStack.EMPTY) {
            ci.cancel();
        }
    }
}
