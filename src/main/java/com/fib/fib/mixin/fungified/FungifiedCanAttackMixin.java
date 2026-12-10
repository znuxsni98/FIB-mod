package com.fib.fib.mixin.fungified;

import com.fib.fib.fungified.FungifiedNeutralityManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 真中立第一道拦截（源头过滤）：拦截 LivingEntity#canAttack(LivingEntity)
 * 彻底阻止 NearestAttackableTargetGoal 等标准索敌扫描到真菌化玩家，消除转头抽搐与警报误触发
 */
@Mixin(LivingEntity.class)
public abstract class FungifiedCanAttackMixin {

    @Inject(
            method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void fib$sporeTrueNeutralityCanAttack(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.getLastHurtByMob() == target) return;
        if (FungifiedNeutralityManager.shouldSporeIgnorePlayer(self, target)) {
            cir.setReturnValue(false);
        }
    }
}
