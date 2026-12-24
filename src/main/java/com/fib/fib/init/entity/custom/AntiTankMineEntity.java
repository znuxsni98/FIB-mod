package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 反坦克地雷实体。
 * <ul>
 *   <li>触发：生物碰撞箱体积 > 4.5 立即触发；体积 <= 4.5 的生物在地雷上跳跃有 25% 概率触发；</li>
 *   <li>爆炸：直径约 12 格（威力 6.0F）；</li>
 *   <li>30°–150° 倒圆锥范围发射 24 枚破片（单枚 20–30 伤害，受盔甲与弹射物保护大幅减伤）；</li>
 *   <li>70°–110° 倒圆锥范围造成 200–300 总伤害的聚能金属射流（几乎无视盔甲并大幅削减命中部位盔甲耐久）。</li>
 * </ul>
 */
public class AntiTankMineEntity extends AbstractLandmineEntity {

    private static final double VOLUME_THRESHOLD = 4.5D;
    private static final float JUMP_TRIGGER_CHANCE = 0.25F;
    private final Map<UUID, Long> lastJumpRollTick = new HashMap<>();

    public AntiTankMineEntity(EntityType<? extends AntiTankMineEntity> type, Level level) {
        super(type, level);
    }

    public AntiTankMineEntity(Level level, double x, double y, double z) {
        this(ModEntities.ANTI_TANK_MINE.get(), level);
        this.setPos(x, y, z);
    }

    @Override
    public Item getDropItem() {
        return ModItems.ANTI_TANK_MINE.get();
    }

    @Override
    public int getMineKindId() {
        return 0;
    }

    @Override
    protected boolean shouldTriggerFor(LivingEntity entity) {
        AABB bb = entity.getBoundingBox();
        double volume = bb.getXsize() * bb.getYsize() * bb.getZsize();
        if (volume > VOLUME_THRESHOLD) {
            return true;
        }
        // 小于等于 4.5 体积的生物：在地雷上跳跃时 25% 概率触发（单次跳跃防重复判定）
        if (entity.getDeltaMovement().y > 0.24D) {
            long now = level().getGameTime();
            Long prev = lastJumpRollTick.get(entity.getUUID());
            if (prev == null || now - prev >= 12L) {
                lastJumpRollTick.put(entity.getUUID(), now);
                return level().getRandom().nextFloat() < JUMP_TRIGGER_CHANCE;
            }
        }
        return false;
    }

    @Override
    protected void onDetonate(ServerLevel level) {
        Vec3 origin = this.position().add(0.0, 0.15, 0.0);
        RandomSource rand = level.getRandom();

        // 1. 爆炸直径约 12 格（威力 6.0F）
        level.explode(this, origin.x, origin.y, origin.z, 6.0F, Level.ExplosionInteraction.TNT);

        // 2. 泥土/草方块转为沙土/泥土/缠根泥土/灰化土
        scorchDirtCrater(level, this.blockPosition(), 7);

        // 3. 30°–150° 倒圆锥（仰角 30°–90°）破片齐射
        spawnConeShrapnel(level, origin, 24, 30.0D, 90.0D, 1.35D, 1.95D);

        // 4. 70°–110° 倒圆锥（仰角 70°–90°，即距竖直轴 <= 20°）聚能金属射流
        applyMetalJet(level, origin, rand);
    }

    private void applyMetalJet(ServerLevel level, Vec3 origin, RandomSource rand) {
        double jetHeight = 14.0D;
        double maxTan = Math.tan(Math.toRadians(20.0D)); // 70°–110° 对应竖直半角 20°
        AABB jetBox = new AABB(
                origin.x - 5.5D, origin.y - 0.5D, origin.z - 5.5D,
                origin.x + 5.5D, origin.y + jetHeight, origin.z + 5.5D);

        List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, jetBox, e -> {
            if (!e.isAlive()) return false;
            Vec3 center = e.getBoundingBox().getCenter();
            double dy = center.y - origin.y;
            if (dy < -0.5D || dy > jetHeight) return false;
            double horiz = Math.hypot(center.x - origin.x, center.z - origin.z);
            double allowedR = Math.max(0.95D, Math.max(0.0D, dy) * maxTan + e.getBbWidth() * 0.5D);
            return horiz <= allowedR;
        });

        float totalJetDamage = 200.0F + rand.nextFloat() * 100.0F;
        if (!victims.isEmpty()) {
            float perTarget = totalJetDamage / victims.size();
            for (LivingEntity victim : victims) {
                // 几乎无视盔甲：sonicBoom 伤害源穿透盔甲与护盾
                victim.invulnerableTime = 0;
                victim.hurt(level.damageSources().sonicBoom(this), perTarget);
                victim.setSecondsOnFire(5);

                // 大幅削减被射流击中部位（底部向上的靴子/护腿/胸甲为主）的盔甲耐久
                EquipmentSlot[] jetSlots = new EquipmentSlot[]{
                        EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST
                };
                for (EquipmentSlot slot : jetSlots) {
                    ItemStack armor = victim.getItemBySlot(slot);
                    if (!armor.isEmpty() && armor.isDamageableItem()) {
                        int shred = Math.max(60, Math.round(armor.getMaxDamage() * (0.45F + rand.nextFloat() * 0.20F)));
                        armor.hurtAndBreak(shred, victim, e -> e.broadcastBreakEvent(slot));
                    }
                }
            }
        }

        // 炽白-橙红聚能射流柱视觉特效与爆裂音
        for (int i = 0; i < 28; i++) {
            double y = origin.y + i * 0.45D;
            double spread = 0.15D + i * 0.04D;
            level.sendParticles(ParticleTypes.FLAME, origin.x, y, origin.z, 5, spread, 0.12, spread, 0.04);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.LAVA, origin.x, y, origin.z, 2, spread, 0.1, spread, 0.08);
            }
            if (i % 3 == 0) {
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, origin.x, y, origin.z, 2, spread, 0.15, spread, 0.03);
            }
        }
        level.sendParticles(ParticleTypes.FLASH, origin.x, origin.y + 0.5, origin.z, 1, 0, 0, 0, 0);
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 2.2F, 1.35F);
    }
}
