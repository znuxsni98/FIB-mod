package com.fib.fib.mixin.spore;

import com.fib.fib.compat.sporecold.SporeColdManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 软兼容 Mixin：接管 Spore {@code UtilityEntity#Cold()}，
 * 使菌丘（Mound）死亡信号阻断等类器官低温判定同步读取 LSO 动态世界温度与寒冰火箭弹低温场。
 */
@Pseudo
@Mixin(targets = "com.Harbinger.Spore.Sentities.BaseEntities.UtilityEntity", remap = false)
public abstract class SporeUtilityColdMixin {

    @Inject(method = "Cold()Z", at = @At("HEAD"), cancellable = true, remap = false)
    private void fib$useLsoUtilityColdCheck(CallbackInfoReturnable<Boolean> cir) {
        Boolean result = SporeColdManager.evaluateIsCold((LivingEntity) (Object) this);
        if (result != null) {
            cir.setReturnValue(result);
        }
    }
}
