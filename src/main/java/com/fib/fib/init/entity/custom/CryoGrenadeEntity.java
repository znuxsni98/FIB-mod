package com.fib.fib.init.entity.custom;

import com.fib.fib.compat.sporecold.SporeColdManager;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.miscellaneous.turret.TurretDamageTypes;
import com.fib.fib.miscellaneous.turret.TurretSporeCompat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/**
 * 冰冻手雷投射物：落地爆裂产生半径 3.5 格低温雾云、造成冰冻伤害并执行小范围类 CDU 净化。
 */
public class CryoGrenadeEntity extends ThrowableItemProjectile {

    private static final double BLAST_RADIUS = 3.5D;
    private static final double CDU_PURIFY_RADIUS = 3.0D;
    private static final float IMPACT_DAMAGE = 6.0F;

    public CryoGrenadeEntity(EntityType<? extends CryoGrenadeEntity> type, Level level) {
        super(type, level);
    }

    public CryoGrenadeEntity(Level level, LivingEntity shooter) {
        super(ModEntities.CRYO_GRENADE.get(), shooter, level);
    }

    public CryoGrenadeEntity(Level level, double x, double y, double z) {
        super(ModEntities.CRYO_GRENADE.get(), x, y, z, level);
    }

    @Override
    protected @NotNull Item getDefaultItem() {
        return ModItems.CRYO_GRENADE.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            level().addParticle(ParticleTypes.SNOWFLAKE, getX(), getY(), getZ(), 0.0D, 0.01D, 0.0D);
        }
    }

    @Override
    protected void onHit(@NotNull HitResult result) {
        super.onHit(result);
        if (level().isClientSide || !(level() instanceof ServerLevel sl)) {
            return;
        }
        Vec3 center = result.getLocation();
        detonate(sl, center);
        discard();
    }

    private void detonate(ServerLevel level, Vec3 center) {
        Entity owner = getOwner();

        // 1. 音效与冰霜爆裂粒子
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 1.0F, 0.75F);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.PLAYER_HURT_FREEZE, SoundSource.NEUTRAL, 0.9F, 1.1F);
        level.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y + 0.3D, center.z,
                40, 1.4D, 0.7D, 1.4D, 0.06D);
        level.sendParticles(ParticleTypes.CLOUD, center.x, center.y + 0.2D, center.z,
                16, 1.2D, 0.4D, 1.2D, 0.04D);

        // 2. 范围冰冻伤害与 Spore 寒冷削弱
        double r2 = BLAST_RADIUS * BLAST_RADIUS;
        AABB box = new AABB(center, center).inflate(BLAST_RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (target.position().distanceToSqr(center) > r2) continue;
            if (shouldSkipFriendly(owner, target)) continue;

            float dmg = SporeHierarchy.isSporeMob(target) ? IMPACT_DAMAGE * 1.35F : IMPACT_DAMAGE;
            target.hurt(TurretDamageTypes.freeze(level, this, owner), dmg);
            target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 100, target.getTicksFrozen() + 120));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, 1));
            target.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), 160, 1));
            if (SporeHierarchy.isSporeMob(target)) {
                SporeColdManager.applyCryoRocketFrostbite(target);
            }
        }

        // 3. 小范围类 CDU 方块净化与局部低温场
        TurretSporeCompat.purifyBlocksOnly(level, center, CDU_PURIFY_RADIUS);
        SporeColdManager.registerCryoRocketZone(level, center, (float) CDU_PURIFY_RADIUS);

        // 4. 滞留 3 秒的低温雾云
        AreaEffectCloud cloud = new AreaEffectCloud(level, center.x, center.y + 0.1D, center.z);
        if (owner instanceof LivingEntity livingOwner) {
            cloud.setOwner(livingOwner);
        }
        cloud.setParticle(ParticleTypes.SNOWFLAKE);
        cloud.setRadius((float) BLAST_RADIUS);
        cloud.setRadiusOnUse(-0.2F);
        cloud.setWaitTime(5);
        cloud.setDuration(60);
        cloud.setRadiusPerTick(-cloud.getRadius() / (float) cloud.getDuration());
        cloud.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), 80, 0));
        cloud.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0));
        level.addFreshEntity(cloud);
    }

    private static boolean shouldSkipFriendly(Entity owner, LivingEntity target) {
        if (target == owner) return true;
        if (owner instanceof CryoCleanerEntity cleaner) {
            if (target instanceof CryoCleanerEntity) return true;
            if (target instanceof AbstractVillager || target instanceof IronGolem) return true;
            if (target instanceof Player player && !cleaner.isHostileToPlayer(player)) return true;
        }
        return false;
    }
}
