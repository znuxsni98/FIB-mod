package com.fib.fib.mixin;

import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.effect.RadiationMobEffect;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1) 拥有 freezing 效果时，在 aiStep 中将 isInPowderSnow 视为 true，使原版冻伤累积与视野霜冻生效且不衰减。
 * 2) 辐射强力禁疗：拦截 heal() 与绕过 heal() 的 setHealth() 回血。
 * 3) 原型基因·达尔文底层强免疫：拦截 hurt()、die()、kill()、setHealth()，并在 baseTick 守卫
 *    绕过方法的 SynchedEntityData / 反射置零与 dead/deathTime 强制篡改。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Shadow
    protected boolean dead;

    @Shadow
    public int deathTime;

    @ModifyExpressionValue(
            method = "aiStep",
            at = @At(value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/entity/LivingEntity;isInPowderSnow:Z")
    )
    private boolean fib$forcePowderSnow(boolean original) {
        if (original) {
            return true;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        return self.hasEffect(ModEffects.FREEZING.get());
    }

    @WrapMethod(method = "heal")
    private void fib$radiationBlockHeal(float amount, Operation<Void> original) {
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

    @ModifyVariable(method = "setHealth", at = @At("HEAD"), argsOnly = true)
    private float fib$radiationClampSetHealth(float requestedHealth) {
        LivingEntity self = (LivingEntity) (Object) this;
        float filtered = RadiationMobEffect.filterSetHealth(self, self.getHealth(), requestedHealth);
        return DarwinAdaptationHandler.filterSetHealth(self, self.getHealth(), filtered);
    }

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

    @WrapMethod(method = "die")
    private void fib$darwinWrapDie(DamageSource source, Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (DarwinAdaptationHandler.shouldPreventDeath(self, source)) {
            this.dead = false;
            this.deathTime = 0;
            if (self.getHealth() <= 0.0F) {
                DarwinAdaptationHandler.enterManagedHurt();
                try {
                    float restored = Math.max(1.0F, self.getMaxHealth() * 0.25F);
                    self.setHealth(restored);
                    DarwinAdaptationHandler.recordKnownHealth(self, restored);
                } finally {
                    DarwinAdaptationHandler.exitManagedHurt();
                }
            }
            return;
        }
        if (!self.level().isClientSide && DarwinAdaptationHandler.hasDarwinGene(self)) {
            DarwinAdaptationHandler.markLegitimateDeath(self);
        }
        original.call(source);
    }

    @WrapMethod(method = "kill")
    private void fib$darwinWrapKill(Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide && DarwinAdaptationHandler.hasDarwinGene(self)
                && com.fib.fib.Config.DARWIN_BLOCK_KILL_COMMAND.get()) {
            DamageSource killSrc = self.damageSources().genericKill();
            if (DarwinAdaptationHandler.shouldBlockHurt(self, killSrc, Float.MAX_VALUE)) {
                return;
            }
            float safeDmg = Math.max(1.0F, self.getMaxHealth() * 0.25F);
            self.hurt(killSrc, safeDmg);
            return;
        }
        original.call();
    }

    /**
     * 每 tick 完整性看门狗：若外部模组绕过 hurt/setHealth/die 直接篡改 DATA_HEALTH_ID 或反射写死 dead/deathTime，
     * 在 tick 入口立即复位并回写生命值。
     */
    @Inject(method = "baseTick", at = @At("HEAD"))
    private void fib$darwinIntegrityGuard(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        float restored = DarwinAdaptationHandler.checkDirectTamperRecovery(self, this.dead, this.deathTime);
        if (restored > 0.0F) {
            this.dead = false;
            this.deathTime = 0;
            DarwinAdaptationHandler.enterManagedHurt();
            try {
                self.setHealth(restored);
            } finally {
                DarwinAdaptationHandler.exitManagedHurt();
            }
        }
    }
}
