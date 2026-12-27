package com.fib.fib.init.item.custom;

import com.fib.fib.miscellaneous.turret.TurretRocketKind;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 炮塔专用独立特种火箭弹物品（地狱火铝热 / 伞降照明 / 寒冰低温）。
 */
public class TurretRocketItem extends Item {

    private final TurretRocketKind kind;

    public TurretRocketItem(TurretRocketKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public TurretRocketKind getKind() {
        return this.kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ChatFormatting accent = switch (this.kind) {
            case HELLFIRE -> ChatFormatting.GOLD;
            case FLARE -> ChatFormatting.YELLOW;
            case CRYO -> ChatFormatting.AQUA;
            case STANDARD_HE -> ChatFormatting.GRAY;
        };
        tooltip.add(Component.translatable("tooltip.fib_mod." + this.kind.getId() + "_rocket.desc1")
                .withStyle(accent));
        tooltip.add(Component.translatable("tooltip.fib_mod." + this.kind.getId() + "_rocket.desc2")
                .withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
