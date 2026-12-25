package com.fib.fib.init.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jetbrains.annotations.NotNull;

/**
 * 寒冰封冻效果（持续受低温喷射 8 秒后触发 3 秒）：
 * <ul>
 *   <li>生物无法移动、无法攻击（配合 {@code CryoFreezeManager} 与客户端输入拦截）；</li>
 *   <li>客户端渲染时将生物本体纹理替换为冰块纹理。</li>
 * </ul>
 */
public class FrozenSolidMobEffect extends MobEffect {

    private static final String MOVE_UUID = "c4e7f910-3b2a-4d8e-912c-5a6b7c8d9e01";
    private static final String ATK_SPEED_UUID = "c4e7f910-3b2a-4d8e-912c-5a6b7c8d9e02";
    private static final String ATK_DMG_UUID = "c4e7f910-3b2a-4d8e-912c-5a6b7c8d9e03";

    public FrozenSolidMobEffect() {
        super(MobEffectCategory.HARMFUL, 0x7CE8FF);
        this.addAttributeModifier(Attributes.MOVEMENT_SPEED, MOVE_UUID, -1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL);
        this.addAttributeModifier(Attributes.ATTACK_SPEED, ATK_SPEED_UUID, -1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL);
        this.addAttributeModifier(Attributes.ATTACK_DAMAGE, ATK_DMG_UUID, -1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    @Override
    public void applyEffectTick(@NotNull LivingEntity entity, int amplifier) {
        entity.setTicksFrozen(Math.max(entity.getTicksFrozen(), entity.getTicksRequiredToFreeze()));
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }
}
