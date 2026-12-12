package com.fib.fib.mixin.spore;

import com.fib.fib.compat.sporecold.SporeColdManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 软兼容 Mixin：接管 Spore {@code Infected#isFreazing()} 与 {@code Infected#applyColdWeaknessEffects()}，
 * 将原版静态群系温度判定替换为 LSO 动态世界温度（含负数）及寒冰火箭弹低温场判定。
 */
@Pseudo
@Mixin(targets = "com.Harbinger.Spore.Sentities.BaseEntities.Infected", remap = false)
public abstract class SporeInfectedColdMixin {

    @Inject(method = "isFreazing()Z", at = @At("HEAD"), cancellable = true, remap = false)
    private void fib$useLsoColdCheck(CallbackInfoReturnable<Boolean> cir) {
        Boolean result = SporeColdManager.evaluateIsCold((LivingEntity) (Object) this);
        if (result != null) {
            cir.setReturnValue(result);
        }
    }

    @Inject(method = "applyColdWeaknessEffects()V", at = @At("HEAD"), cancellable = true, remap = false)
    private void fib$useModeBFrostbite(CallbackInfo ci) {
        if (SporeColdManager.handleInfectedColdWeakness((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
