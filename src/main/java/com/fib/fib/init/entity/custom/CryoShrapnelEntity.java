package com.fib.fib.init.entity.custom;

import com.fib.fib.compat.sporecold.SporeColdManager;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 冰冻炸弹高速破片投射物。
 * <p>单枚命中实体造成约 15 颗心（30.0F）的极寒穿透伤害并附加强烈冰冻效果；
 * 穿透雪层/草丛等非实心方块，命中实心方块时碎裂并冻结落点表面。</p>
 */
public class CryoShrapnelEntity extends ThrowableProjectile {

    /** 单枚破片基础伤害：30.0F = 15 颗心。 */
    public static final float SHRAPNEL_DAMAGE = 30.0F;
    private static final int MAX_LIFETIME_TICKS = 90;

    public CryoShrapnelEntity(EntityType<? extends CryoShrapnelEntity> type, Level level) {
        super(type, level);
    }

    public CryoShrapnelEntity(Level level, double x, double y, double z) {
        super(ModEntities.CRYO_SHRAPNEL.get(), x, y, z, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected float getGravity() {
        return 0.032F;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (this.tickCount > MAX_LIFETIME_TICKS) {
                this.discard();
                return;
            }
            if (level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY(), getZ(), 2, 0.04, 0.04, 0.04, 0.01);
            }
        } else {
            Vec3 vel = getDeltaMovement();
            level().addParticle(ParticleTypes.SNOWFLAKE,
                    getX() - vel.x * 0.25, getY() - vel.y * 0.25, getZ() - vel.z * 0.25,
                    0.0, 0.0, 0.0);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level().isClientSide) return;

        Entity target = result.getEntity();
        // 避免破片伤害被同 tick 爆炸无敌帧吞掉
        target.invulnerableTime = 0;
        boolean hurt = target.hurt(level().damageSources().freeze(), SHRAPNEL_DAMAGE);
        // 若目标免疫原版冰冻伤害（或部分模组生物免疫 freeze tag），回退魔法穿透伤害确保破片命中生效
        if (!hurt && target.isAlive()) {
            target.invulnerableTime = 0;
            target.hurt(level().damageSources().magic(), SHRAPNEL_DAMAGE);
        }

        if (target instanceof LivingEntity living) {
            living.setTicksFrozen(Math.min(living.getTicksRequiredToFreeze() + 260, living.getTicksFrozen() + 180));
            living.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), 160, 1));
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 140, 2));
            SporeColdManager.applyCryoRocketFrostbite(living);
        }

        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    14, 0.25, 0.25, 0.25, 0.12);
            sl.sendParticles(ParticleTypes.SNOWFLAKE,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    10, 0.3, 0.3, 0.3, 0.08);
            sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.PLAYER_HURT_FREEZE, SoundSource.HOSTILE, 1.2F, 1.15F);
            sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 0.9F, 1.4F);
        }

        this.discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level().isClientSide) return;

        BlockPos hitPos = result.getBlockPos();
        BlockState hitState = level().getBlockState(hitPos);

        // 穿透积雪、草丛、可替换方块等非实心阻挡物，避免刚生成的雪层把破片直接吞掉
        if (hitState.is(Blocks.SNOW) || hitState.canBeReplaced() || !hitState.blocksMotion()) {
            return;
        }

        super.onHitBlock(result);
        BlockPos adjPos = hitPos.relative(result.getDirection());

        if (hitState.is(Blocks.WATER)) {
            level().setBlockAndUpdate(hitPos, Blocks.PACKED_ICE.defaultBlockState());
        } else if (level().getBlockState(adjPos).isAir()
                && Blocks.SNOW.defaultBlockState().canSurvive(level(), adjPos)) {
            level().setBlockAndUpdate(adjPos, Blocks.SNOW.defaultBlockState());
        }

        if (level() instanceof ServerLevel sl) {
            Vec3 loc = result.getLocation();
            sl.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLUE_ICE.defaultBlockState()),
                    loc.x, loc.y, loc.z, 10, 0.15, 0.15, 0.15, 0.1);
            sl.playSound(null, loc.x, loc.y, loc.z,
                    SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.7F, 1.5F);
        }

        this.discard();
    }
}
