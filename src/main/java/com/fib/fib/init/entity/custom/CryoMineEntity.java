package com.fib.fib.init.entity.custom;

import com.fib.fib.compat.sporecold.CryoBombColdZoneManager;
import com.fib.fib.compat.sporecold.SporeColdManager;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.miscellaneous.turret.TurretSporeCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 冰冻地雷实体（冰冻炸弹的小型版）。
 * <p>踩踏后触发小型极寒爆炸：8 格深度冰封与 Spore 净化、14 格降雪、8 枚冰冻破片、
 * 分级冰冻伤害与 Buff，并产生短时 LSO 低温场。</p>
 */
public class CryoMineEntity extends AbstractLandmineEntity {

    private static final int FREEZE_RADIUS = 8;
    private static final int SNOW_RADIUS = 14;

    public CryoMineEntity(EntityType<? extends CryoMineEntity> type, Level level) {
        super(type, level);
    }

    public CryoMineEntity(Level level, double x, double y, double z) {
        this(ModEntities.CRYO_MINE.get(), level);
        this.setPos(x, y, z);
    }

    @Override
    public Item getDropItem() {
        return ModItems.CRYO_MINE.get();
    }

    @Override
    public int getMineKindId() {
        return 3;
    }

    @Override
    protected boolean shouldTriggerFor(LivingEntity entity) {
        return true;
    }

    @Override
    protected void onDetonate(ServerLevel level) {
        Vec3 origin = this.position().add(0.0, 0.15, 0.0);
        BlockPos bp = this.blockPosition();
        RandomSource rand = level.getRandom();

        // 1. 小型破坏爆炸 + 弹坑泥土转化
        level.explode(this, origin.x, origin.y, origin.z, 3.0F, Level.ExplosionInteraction.TNT);
        scorchDirtCrater(level, bp, 4);

        // 2. 8 格冰封 + 14 格降雪 + Spore 净化
        int r2 = SNOW_RADIUS * SNOW_RADIUS;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -SNOW_RADIUS; dx <= SNOW_RADIUS; dx++) {
            for (int dz = -SNOW_RADIUS; dz <= SNOW_RADIUS; dz++) {
                int h2 = dx * dx + dz * dz;
                if (h2 > r2) continue;
                double dist = Math.sqrt(h2);
                for (int dy = -4; dy <= 5; dy++) {
                    cursor.set(bp.getX() + dx, bp.getY() + dy, bp.getZ() + dz);
                    if (!level.isLoaded(cursor)) continue;
                    BlockState st = level.getBlockState(cursor);
                    if (st.is(Blocks.WATER)) {
                        Block ice = dist <= FREEZE_RADIUS * 0.5 ? Blocks.PACKED_ICE : Blocks.ICE;
                        level.setBlock(cursor, ice.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (dist <= FREEZE_RADIUS && st.is(Blocks.LAVA)) {
                        level.setBlock(cursor, (st.getFluidState().isSource()
                                ? Blocks.OBSIDIAN : Blocks.COBBLESTONE).defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (st.isSolidRender(level, cursor)) {
                        BlockPos above = cursor.above();
                        BlockState aboveSt = level.getBlockState(above);
                        if ((aboveSt.isAir() || aboveSt.is(Blocks.SNOW))
                                && Blocks.SNOW.defaultBlockState().canSurvive(level, above)) {
                            if (dist <= FREEZE_RADIUS || rand.nextFloat() < 0.75F) {
                                int layers = dist <= 5.0D ? (2 + rand.nextInt(3)) : (1 + rand.nextInt(2));
                                level.setBlock(above, Blocks.SNOW.defaultBlockState()
                                        .setValue(SnowLayerBlock.LAYERS, Mth.clamp(layers, 1, 8)), Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
            }
        }
        TurretSporeCompat.purifyBlocksOnly(level, origin, FREEZE_RADIUS);

        // 3. 距离分级冰冻伤害与 Buff
        AABB box = new AABB(origin, origin).inflate(SNOW_RADIUS);
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
        for (LivingEntity e : entities) {
            double d = e.position().distanceTo(origin);
            if (d > SNOW_RADIUS) continue;
            float dmg = d <= 4.0D ? 14.0F : (d <= 9.0D ? 8.0F : 3.0F);
            int dur = d <= 4.0D ? 240 : (d <= 9.0D ? 160 : 80);
            int amp = d <= 4.0D ? 1 : 0;
            e.invulnerableTime = 0;
            e.hurt(level.damageSources().freeze(), dmg);
            e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze() + 260, e.getTicksFrozen() + 180));
            e.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), dur, amp));
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, dur, amp));
            SporeColdManager.applyCryoRocketFrostbite(e);
        }

        // 4. 8 枚冰冻破片
        for (int i = 0; i < 8; i++) {
            double yaw = (Math.PI * 2.0D * i) / 8.0D + (rand.nextDouble() - 0.5D) * 0.25D;
            double pitch = 0.14D + rand.nextDouble() * 0.28D;
            double spd = 1.15D + rand.nextDouble() * 0.30D;
            double vx = Math.cos(yaw) * Math.cos(pitch);
            double vy = Math.sin(pitch);
            double vz = Math.sin(yaw) * Math.cos(pitch);
            CryoShrapnelEntity shard = new CryoShrapnelEntity(level, origin.x + vx * 0.4, origin.y + 0.2, origin.z + vz * 0.4);
            shard.setDeltaMovement(vx * spd, vy * spd, vz * spd);
            level.addFreshEntity(shard);
        }

        // 5. 90 秒局部 LSO 低温场
        CryoBombColdZoneManager.registerZone(level, bp, 1800);

        // 6. 极寒粒子与音效
        level.sendParticles(ParticleTypes.SNOWFLAKE, origin.x, origin.y + 0.5, origin.z, 110, 4.0, 2.0, 4.0, 0.14);
        level.sendParticles(ParticleTypes.CLOUD, origin.x, origin.y + 0.5, origin.z, 55, 3.5, 1.5, 3.5, 0.10);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 2.0F, 0.75F);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.BLOCKS, 2.0F, 0.7F);
    }
}
