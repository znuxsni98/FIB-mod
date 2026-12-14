package com.fib.fib.compat.lsobodymod;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 真菌共生义体/器官基础物品类。
 * 与 {@code lsobodymod} 为零编译期软依赖关系，即使未安装 lsobodymod 也可安全存在与展示提示。
 */
public class FungalBodyPartItem extends Item {
    private final String tooltipKey;
    private final String slotHintKey;

    public FungalBodyPartItem(Properties properties, String tooltipKey, String slotHintKey) {
        super(properties);
        this.tooltipKey = tooltipKey;
        this.slotHintKey = slotHintKey;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.fib_mod.fungal_track_badge").withStyle(ChatFormatting.DARK_PURPLE));
        if (slotHintKey != null && !slotHintKey.isEmpty()) {
            tooltip.add(Component.translatable(slotHintKey).withStyle(ChatFormatting.GRAY));
        }
        if (tooltipKey != null && !tooltipKey.isEmpty()) {
            tooltip.add(Component.translatable(tooltipKey).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
