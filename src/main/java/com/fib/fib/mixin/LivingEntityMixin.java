package com.fib.fib.mixin;

import com.fib.fib.init.effect.FreezingMobEffect;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.init.effect.RadiationMobEffect;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 冻结与辐射机制增强 Mixin。
 * <ol>
 *   <li>拥有 freezing 药水效果时，视同身处细雪，阻止冻结值衰减；</li>
 *   <li>满冻结受击时，伤害乘以 FreezingMobEffect.DAMAGE_VALUE (1.5倍)；</li>
 *   <li>拥有 radiation 辐射效果时，在底层同时拦截 {@code heal()} 与 {@code setHealth()}，
 *       彻底杜绝其他模组（如 Spore 自愈、Boss 强制回血、吸血、急救）绕过 LivingHealEvent 回血。</li>
 * </ol>
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    /**
     * 目标：LivingEntity.aiStep 内读取 Entity.isInPowderSnow 的那处判断。
     * 作用：拥有 freezing 效果时，视同身处细雪，从而不进入冻结值衰减分支。
     */
    @ModifyExpressionValue(
            method = "aiStep",
            at = @At(value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/entity/LivingEntity;isInPowderSnow:Z")
    )
    private boolean fib$freezingCountsAsPowderSnow(boolean original) {
        return original || ((LivingEntity) (Object) this).hasEffect(ModEffects.FREEZING.get());
    }

    /**
     * 目标：LivingEntity.aiStep 内满冻结时造成的 freeze 伤害调用。
     * 使用 @WrapOperation 显式校验 DamageTypes.FREEZE，避免多模组注入导致 ordinal 错位。
     */
    @WrapOperation(
            method = "aiStep",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z")
    )
    private boolean fib$boostFreezeDamage(LivingEntity instance, DamageSource source, float amount, Operation<Boolean> original) {
        if (source.is(DamageTypes.FREEZE) && instance.hasEffect(ModEffects.FREEZING.get())) {
            return original.call(instance, source, amount * FreezingMobEffect.DAMAGE_VALUE);
        }
        return original.call(instance, source, amount);
    }

    /**
     * 辐射强力禁疗（异常安全包装）：3~5 级或 2 级移动状态下直接阻断 heal() 调用；
     * 使用 try/finally 包裹 ThreadLocal 深度计数，杜绝异常路径泄漏导致抑疗失效。
     */
    @WrapMethod(method = "heal")
    private void fib$radiationWrapHeal(float amount, Operation<Void> original) {
        if (amount <= 0.0F) {
            original.call(amount);
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        if (RadiationMobEffect.shouldCancelHealCompletely(self)) {
            return;
        }
        RadiationMobEffect.enterManagedHeal();
        try {
            original.call(amount);
        } finally {
            RadiationMobEffect.exitManagedHeal();
        }
    }

    /**
     * 辐射强力禁疗（终极兜底）：直接拦截一切绕过 heal()、调用 setHealth() 强行拉高血量的模组回血逻辑。
     */
    @ModifyVariable(method = "setHealth", at = @At("HEAD"), argsOnly = true)
    private float fib$radiationClampSetHealth(float requestedHealth) {
        LivingEntity self = (LivingEntity) (Object) this;
        float filtered = RadiationMobEffect.filterSetHealth(self, self.getHealth(), requestedHealth);
        return DarwinAdaptationHandler.filterSetHealth(self, self.getHealth(), filtered);
    }

    /**
     * 原型基因·达尔文底层强免疫拦截：在 hurt() 入口阻断已免疫伤害（含 /kill 与无视无敌帧伤害），
     * 并用 try/finally 标记合法 hurt 上下文，区分正常受击与外部模组绕过 hurt 直接 setHealth 注入。
     */
    @WrapMethod(method = "hurt")
    private boolean fib$darwinWrapHurt(DamageSource source, float amount, Operation<Boolean> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (DarwinAdaptationHandler.shouldBlockHurt(self, source, amount)) {
            return false;
        }
        DarwinAdaptationHandler.enterManagedHurt();
        try {
            return original.call(source, amount);
        } finally {
            DarwinAdaptationHandler.exitManagedHurt();
        }
    }

    /**
     * 原型基因·达尔文防死亡兜底：已免疫伤害源或 /kill 触发 die() 时阻止死亡并维持最低生命。
     */
    @WrapMethod(method = "die")
    private void fib$darwinWrapDie(DamageSource source, Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (DarwinAdaptationHandler.shouldPreventDeath(self, source)) {
            if (self.getHealth() <= 0.0F) {
                DarwinAdaptationHandler.enterManagedHurt();
                try {
                    self.setHealth(Math.max(1.0F, self.getMaxHealth() * 0.25F));
                } finally {
                    DarwinAdaptationHandler.exitManagedHurt();
                }
            }
            return;
        }
        original.call(source);
    }

    /**
     * 原型基因·达尔文拦截 /kill（LivingEntity#kill）：走达尔文适应曲线，前 4 次按比例扣血并累积适应，第 5 次起完全免疫。
     */
    @WrapMethod(method = "kill")
    private void fib$darwinWrapKill(Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide && DarwinAdaptationHandler.hasDarwinGene(self)
                && com.fib.fib.Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            DamageSource killSrc = self.damageSources().genericKill();
            if (DarwinAdaptationHandler.shouldBlockHurt(self, killSrc, Float.MAX_VALUE)) {
                return;
            }
            // 未完全免疫前：以可控伤害触发一次 hurt 流程（配合 onLivingHurt 钳制）而不直接秒杀
            float safeDmg = Math.max(1.0F, self.getMaxHealth() * 0.25F);
            self.hurt(killSrc, safeDmg);
            return;
        }
        original.call();
    }
}
