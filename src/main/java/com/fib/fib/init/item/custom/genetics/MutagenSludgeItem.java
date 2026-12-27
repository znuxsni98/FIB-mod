package com.fib.fib.init.item.custom.genetics;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 突变废液：基因离心提纯副产物或剪辑失败产物，可用于后续突变药剂/生物工程配方。
 */
public class MutagenSludgeItem extends Item {

    public MutagenSludgeItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.mutagen_sludge.desc")
                .withStyle(ChatFormatting.DARK_GREEN));
    }
}
