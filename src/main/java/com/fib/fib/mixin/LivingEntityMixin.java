package com.fib.fib.mixin;

import com.fib.fib.init.effect.FreezingMobEffect;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.effect.RadiationMobEffect;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
     * 目标：LivingEntity.aiStep 内满冻结时造成的 freeze 伤害调用中的第二个参数 (amount)。
     * 作用：拥有 freezing 效果时，冻结伤害 × FreezingMobEffect.DAMAGE_VALUE。
     */
    @ModifyArg(
            method = "aiStep",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
                    ordinal = 0),
            index = 1
    )
    private float fib$boostFreezeDamage(float amount) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.hasEffect(ModEffects.FREEZING.get())) {
            return amount * FreezingMobEffect.DAMAGE_VALUE;
        }
        return amount;
    }

    /**
     * 辐射强力禁疗（入口拦截）：3~5 级或 2 级移动状态下直接阻断 heal() 调用。
     */
    @Inject(method = "heal", at = @At("HEAD"), cancellable = true)
    private void fib$radiationBlockHeal(float amount, CallbackInfo ci) {
        if (amount <= 0.0F) {
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        if (RadiationMobEffect.shouldCancelHealCompletely(self)) {
            ci.cancel();
            return;
        }
        RadiationMobEffect.enterManagedHeal();
    }

    @Inject(method = "heal", at = @At("RETURN"))
    private void fib$radiationExitHeal(float amount, CallbackInfo ci) {
        if (amount > 0.0F) {
            RadiationMobEffect.exitManagedHeal();
        }
    }

    /**
     * 辐射强力禁疗（终极兜底）：直接拦截一切绕过 heal()、调用 setHealth() 强行拉高血量的模组回血逻辑。
     */
    @ModifyVariable(method = "setHealth", at = @At("HEAD"), argsOnly = true)
    private float fib$radiationClampSetHealth(float requestedHealth) {
        LivingEntity self = (LivingEntity) (Object) this;
        return RadiationMobEffect.filterSetHealth(self, self.getHealth(), requestedHealth);
    }
}
