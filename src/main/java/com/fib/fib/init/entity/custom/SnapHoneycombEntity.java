package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.miscellaneous.ExplosiveBandageHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 炸脾投掷物：落地/碰撞瞬间摔炮式炸裂（无地形破坏），受击敌对生物立刻丢失追逐目标；
 * 不会误伤友方玩家、村民或已驯服宠物。
 */
public class SnapHoneycombEntity extends ThrowableItemProjectile {

    private static final double POP_RADIUS = 3.5D;
    private static final float DIRECT_DAMAGE = 4.0F;
    private static final float SPLASH_DAMAGE = 3.0F;
    private static final long DAZE_TICKS = 80L; // 4 秒内无法重新锁定仇恨

    public SnapHoneycombEntity(EntityType<? extends SnapHoneycombEntity> type, Level level) {
        super(type, level);
    }

    public SnapHoneycombEntity(Level level, LivingEntity shooter) {
        super(ModEntities.SNAP_HONEYCOMB.get(), shooter, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.SNAP_HONEYCOMB.get();
    }

    private static boolean isProtectedFriendly(Entity entity) {
        if (entity instanceof Player) return true;
        if (entity instanceof AbstractVillager) return true;
        return entity instanceof TamableAnimal tamable && tamable.isTame();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (this.level().isClientSide || !(this.level() instanceof ServerLevel sl)) {
            return;
        }

        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();

        // 摔炮清脆炸响 + 蜜蜡火花粒子（不破坏方块）
        sl.playSound(null, x, y, z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1.0F, 1.65F);
        sl.playSound(null, x, y, z, SoundEvents.BEEHIVE_EXIT, SoundSource.PLAYERS, 0.85F, 1.35F);
        sl.sendParticles(ParticleTypes.POOF, x, y, z, 14, 0.35D, 0.35D, 0.35D, 0.08D);
        sl.sendParticles(ParticleTypes.WAX_ON, x, y, z, 18, 0.55D, 0.45D, 0.55D, 0.12D);
        sl.sendParticles(ParticleTypes.CRIT, x, y, z, 12, 0.4D, 0.4D, 0.4D, 0.15D);

        Entity owner = this.getOwner();
        DamageSource snapSource = sl.damageSources().thrown(this, owner);
        Set<Mob> affectedMobs = new HashSet<>();

        // 直接碰撞伤害（不误伤友方玩家/村民/驯服宠物）
        Entity directHit = null;
        if (result instanceof EntityHitResult ehr) {
            directHit = ehr.getEntity();
            if (directHit != owner && directHit.isAlive() && !isProtectedFriendly(directHit)) {
                directHit.hurt(snapSource, DIRECT_DAMAGE);
                if (directHit instanceof Mob mob) {
                    affectedMobs.add(mob);
                }
            }
        }

        // 摔炮范围爆炸溅射伤害（仅作用于非友方生物）
        AABB box = new AABB(x - POP_RADIUS, y - POP_RADIUS, z - POP_RADIUS,
                x + POP_RADIUS, y + POP_RADIUS, z + POP_RADIUS);
        List<Mob> nearby = sl.getEntitiesOfClass(Mob.class, box,
                m -> m.isAlive() && m != owner && m != directHit && !isProtectedFriendly(m));
        for (Mob target : nearby) {
            if (target.distanceToSqr(x, y, z) <= POP_RADIUS * POP_RADIUS) {
                target.hurt(snapSource, SPLASH_DAMAGE);
                affectedMobs.add(target);
            }
        }

        // 清除所有受击生物的追逐目标、仇恨记忆并施加 4 秒失目标锁定
        long until = sl.getGameTime() + DAZE_TICKS;
        for (Mob mob : affectedMobs) {
            clearChaseTarget(mob, until);
        }

        this.discard();
    }

    private static void clearChaseTarget(Mob mob, long dazedUntil) {
        mob.getPersistentData().putLong(ExplosiveBandageHandler.TAG_SNAP_DAZED_UNTIL, dazedUntil);
        mob.setTarget(null);
        mob.setLastHurtByMob(null);
        mob.setLastHurtByPlayer(null);
        if (mob instanceof NeutralMob neutral) {
            neutral.stopBeingAngry();
        }
        mob.getNavigation().stop();
        var brain = mob.getBrain();
        brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        brain.eraseMemory(MemoryModuleType.NEAREST_VISIBLE_ATTACKABLE_PLAYER);
        brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
    }
}
