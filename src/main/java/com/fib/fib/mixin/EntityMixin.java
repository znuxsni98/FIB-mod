package com.fib.fib.mixin;

import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.init.effect.ModEffects;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1) 让拥有 freezing 效果的实体在灭火判定中等同身处细雪。
 * 2) 原型基因·达尔文反实体抹除拦截：阻止外部超模武器直接调用 remove(KILLED/DISCARDED) 或 setRemoved 蒸发实体
 *    （绝不拦截区块卸载、下线与跨维度切换）。
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @ModifyExpressionValue(
            method = "baseTick",
            at = @At(value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/entity/Entity;isInPowderSnow:Z")
    )
    private boolean fib$freezingAsPowderSnow(boolean original) {
        if (original) {
            return true;
        }
        return (Object) this instanceof LivingEntity living
                && living.hasEffect(ModEffects.FREEZING.get());
    }

    @WrapMethod(method = "remove")
    private void fib$darwinWrapRemove(Entity.RemovalReason reason, Operation<Void> original) {
        if ((Object) this instanceof LivingEntity living
                && DarwinAdaptationHandler.shouldBlockRemoval(living, reason)) {
            return;
        }
        original.call(reason);
    }

    @WrapMethod(method = "setRemoved")
    private void fib$darwinWrapSetRemoved(Entity.RemovalReason reason, Operation<Void> original) {
        if ((Object) this instanceof LivingEntity living
                && DarwinAdaptationHandler.shouldBlockRemoval(living, reason)) {
            return;
        }
        original.call(reason);
    }
}
