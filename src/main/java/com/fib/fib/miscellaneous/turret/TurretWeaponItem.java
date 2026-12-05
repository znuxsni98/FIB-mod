package com.fib.fib.miscellaneous.turret;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 炮塔武器物品。
 *
 * <p>五把武器<b>各是一个普通物品</b>，靠 {@link #weaponId} 区分。
 * 放进炮塔的武器槽后，用 {@link #getWeaponId()} 读出来驱动显隐与参数。</p>
 */
public class TurretWeaponItem extends net.minecraft.world.item.Item {

    /** 该物品对应哪把武器。 */
    private final TurretWeaponId weaponId;

    public TurretWeaponItem(TurretWeaponId weaponId, Properties properties) {
        super(properties);
        this.weaponId = weaponId;
    }

    public TurretWeaponId getWeaponId() {
        return this.weaponId;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        TurretWeaponId w = this.weaponId;
        tooltip.add(Component.translatable("item.fib_mod.turret_weapon.range",
                (int) w.damageRange).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.fib_mod.turret_weapon.sector",
                (int) w.sectorRadius, (int) w.sectorHalfAngleDeg).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.fib_mod.turret_weapon.pitch",
                (int) w.pitchMax, (int) -w.pitchMin).withStyle(ChatFormatting.DARK_GRAY));
        // 弹药：告诉玩家该往弹药槽放哪种 TACZ 弹药，否则根本不知道用什么
        tooltip.add(Component.translatable("item.fib_mod.turret_weapon.ammo",
                w.getAmmoHint()).withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
