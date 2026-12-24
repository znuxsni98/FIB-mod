package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 标准反步兵地雷实体。
 * <p>生物踩上即触发；爆炸威力为原版 TNT 的 1.5 倍（6.0F），
 * 30°–150° 倒圆锥范围发射 22 枚破片（无金属射流），并将爆心泥土/草方块转化为沙土/泥土/缠根泥土/灰化土。</p>
 */
public class LandmineEntity extends AbstractLandmineEntity {

    public LandmineEntity(EntityType<? extends LandmineEntity> type, Level level) {
        super(type, level);
    }

    public LandmineEntity(Level level, double x, double y, double z) {
        this(ModEntities.LANDMINE.get(), level);
        this.setPos(x, y, z);
    }

    @Override
    public Item getDropItem() {
        return ModItems.LANDMINE.get();
    }

    @Override
    public int getMineKindId() {
        return 1;
    }

    @Override
    protected boolean shouldTriggerFor(LivingEntity entity) {
        return true;
    }

    @Override
    protected void onDetonate(ServerLevel level) {
        Vec3 origin = this.position().add(0.0, 0.15, 0.0);
        // 原版 TNT (4.0F) 的 1.5 倍 = 6.0F
        level.explode(this, origin.x, origin.y, origin.z, 6.0F, Level.ExplosionInteraction.TNT);
        scorchDirtCrater(level, this.blockPosition(), 7);
        spawnConeShrapnel(level, origin, 22, 30.0D, 90.0D, 1.30D, 1.85D);
    }
}
