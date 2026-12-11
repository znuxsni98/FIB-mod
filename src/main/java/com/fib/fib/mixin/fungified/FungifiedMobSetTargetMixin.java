package com.fib.fib.mixin.fungified;

import com.fib.fib.fungified.FungifiedNeutralityManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 真中立与防内斗第三道兜底拦截：拦截绕过 TargetingConditions 直接强塞 setTarget 的特殊 AI
 */
@Mixin(Mob.class)
public abstract class FungifiedMobSetTargetMixin {

    @ModifyVariable(
            method = "setTarget(Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    @Nullable
    private LivingEntity fib$sporeTrueNeutralitySetTarget(@Nullable LivingEntity target) {
        if (target == null) return null;
        Mob self = (Mob) (Object) this;
        if (FungifiedNeutralityManager.shouldPreventSporeInfighting(self, target)) {
            return null;
        }
        if (self.getLastHurtByMob() == target) return target;
        if (FungifiedNeutralityManager.shouldSporeIgnorePlayer(self, target)) {
            return null;
        }
        return target;
    }
}
