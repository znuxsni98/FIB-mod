package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 跳雷实体（参考 S-Mine）。
 * <p>生物踩踏后先弹射至空中（约 1.8 格胸口高度），随后空爆并向四周倾泻 40 枚高密度破片；
 * 空爆不破坏地形方块，但保留将下方泥土/草方块灼烧转化为沙土/泥土/缠根泥土/灰化土的效果。</p>
 */
public class BouncingMineEntity extends AbstractLandmineEntity {

    private boolean springing = false;
    private int springTicks = 0;
    private static final int AIRBURST_TICKS = 9;

    public BouncingMineEntity(EntityType<? extends BouncingMineEntity> type, Level level) {
        super(type, level);
    }

    public BouncingMineEntity(Level level, double x, double y, double z) {
        this(ModEntities.BOUNCING_MINE.get(), level);
        this.setPos(x, y, z);
    }

    @Override
    public Item getDropItem() {
        return ModItems.BOUNCING_MINE.get();
    }

    @Override
    public int getMineKindId() {
        return 2;
    }

    @Override
    protected boolean shouldTriggerFor(LivingEntity entity) {
        return !springing;
    }

    @Override
    public void triggerDetonation() {
        if (level().isClientSide) return;
        if (!springing) {
            springing = true;
            springTicks = 0;
            setBuried(false);
            this.setDeltaMovement(0.0D, 0.56D, 0.0D);
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.3F, 1.5F);
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 1.0F, 1.35F);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || !springing) return;

        springTicks++;
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 3, 0.05, 0.05, 0.05, 0.01);
        }
        if (springTicks >= AIRBURST_TICKS) {
            if (level() instanceof ServerLevel sl) {
                onDetonate(sl);
                this.discard();
            }
        }
    }

    @Override
    protected void onDetonate(ServerLevel level) {
        Vec3 origin = this.position().add(0.0, 0.15, 0.0);
        // 不破坏地形方块，但保留冲击伤害与爆炸特效
        level.explode(this, origin.x, origin.y, origin.z, 5.0F, Level.ExplosionInteraction.NONE);
        // 保留爆炸后更改泥土/草方块种类的机制
        scorchDirtCrater(level, this.blockPosition().below(2), 6);
        // 空爆释放更多破片（40 枚，覆盖 -25° 到 +45° 全向杀伤带）
        spawnConeShrapnel(level, origin, 40, -25.0D, 45.0D, 1.35D, 2.05D);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        springing = tag.getBoolean("Springing");
        springTicks = tag.getInt("SpringTicks");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Springing", springing);
        tag.putInt("SpringTicks", springTicks);
    }
}
