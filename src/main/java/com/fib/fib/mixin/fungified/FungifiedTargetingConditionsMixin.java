package com.fib.fib.mixin.fungified;

import com.fib.fib.fungified.FungifiedNeutralityManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 真中立第二道拦截：封死 forNonCombat() 等绕过 canAttack 的范围搜索扫描
 */
@Mixin(TargetingConditions.class)
public abstract class FungifiedTargetingConditionsMixin {

    @Inject(
            method = "test(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void fib$sporeTrueNeutralityTargetingTest(
            @Nullable LivingEntity attacker,
            LivingEntity target,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (attacker == null) return;
        if (attacker.getLastHurtByMob() == target) return;
        if (FungifiedNeutralityManager.shouldSporeIgnorePlayer(attacker, target)) {
            cir.setReturnValue(false);
        }
    }
}
