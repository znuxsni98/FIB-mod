package com.fib.fib.mixin.client;

import com.fib.fib.init.item.ModItems;
import com.fib.fib.miscellaneous.DisguisedGingerHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 伪装的姜客户端渲染破绽：
 * 每 20 秒短暂闪现一次紫红黑闪烁的「姜」物品图标，其余时间与原食物完全一致。
 */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsGingerMixin {

    @Unique
    private static ItemStack fib$cachedGingerStack;

    @ModifyVariable(
            method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private ItemStack fib$flickerDisguisedGinger(ItemStack stack) {
        if (DisguisedGingerHandler.isDisguisedGinger(stack) && DisguisedGingerHandler.shouldFlickerNow()) {
            if (fib$cachedGingerStack == null) {
                fib$cachedGingerStack = new ItemStack(ModItems.UNSTABLE_GINGER.get());
            }
            return fib$cachedGingerStack;
        }
        return stack;
    }
}
