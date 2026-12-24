package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 地雷破片投射物。
 * <p>单枚基础伤害 20–30，命中时按受击高度判定对应盔甲部位（头/胸/腿/脚）：
 * 若该部位穿戴盔甲则大幅减伤，同时弹射物保护附魔进一步减伤。</p>
 */
public class MineShrapnelEntity extends ThrowableProjectile {

    private float baseDamage = 25.0F;
    private static final int MAX_LIFETIME_TICKS = 55;

    public MineShrapnelEntity(EntityType<? extends MineShrapnelEntity> type, Level level) {
        super(type, level);
    }

    public MineShrapnelEntity(Level level, double x, double y, double z, float baseDamage) {
        super(ModEntities.MINE_SHRAPNEL.get(), x, y, z, level);
        this.baseDamage = baseDamage;
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected float getGravity() {
        return 0.04F;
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
                sl.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 1, 0.02, 0.02, 0.02, 0.0);
            }
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level().isClientSide) return;

        Entity target = result.getEntity();
        float finalDamage = this.baseDamage;

        if (target instanceof LivingEntity living) {
            // 按命中高度判定对应盔甲部位
            AABB bb = living.getBoundingBox();
            double h = Math.max(0.1D, bb.maxY - bb.minY);
            double relY = Mth.clamp((result.getLocation().y - bb.minY) / h, 0.0D, 1.0D);

            EquipmentSlot hitSlot;
            if (relY >= 0.75D) {
                hitSlot = EquipmentSlot.HEAD;
            } else if (relY >= 0.48D) {
                hitSlot = EquipmentSlot.CHEST;
            } else if (relY >= 0.22D) {
                hitSlot = EquipmentSlot.LEGS;
            } else {
                hitSlot = EquipmentSlot.FEET;
            }

            ItemStack armorPiece = living.getItemBySlot(hitSlot);
            if (!armorPiece.isEmpty()) {
                // 命中部位有盔甲：大幅降低破片伤害（保留约 24%）并小幅消耗耐久
                finalDamage *= 0.24F;
                armorPiece.hurtAndBreak(2, living, e -> e.broadcastBreakEvent(hitSlot));
            }

            // 弹射物保护附魔额外减伤
            int projProt = 0;
            for (ItemStack piece : living.getArmorSlots()) {
                if (!piece.isEmpty()) {
                    projProt += EnchantmentHelper.getItemEnchantmentLevel(Enchantments.PROJECTILE_PROTECTION, piece);
                }
            }
            if (projProt > 0) {
                float reduction = Math.min(0.75F, projProt * 0.08F);
                finalDamage *= (1.0F - reduction);
            }
        }

        // 清零瞬时无敌帧，防止被同 tick 爆炸无敌帧吞掉破片伤害
        target.invulnerableTime = 0;
        target.hurt(level().damageSources().thrown(this, getOwner()), Math.max(1.0F, finalDamage));

        if (level() instanceof ServerLevel sl) {
            Vec3 loc = result.getLocation();
            sl.sendParticles(ParticleTypes.CRIT, loc.x, loc.y, loc.z, 6, 0.15, 0.15, 0.15, 0.1);
            sl.playSound(null, loc.x, loc.y, loc.z,
                    SoundEvents.ARROW_HIT, SoundSource.HOSTILE, 0.65F, 1.35F);
        }
        this.discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!level().isClientSide && level() instanceof ServerLevel sl) {
            Vec3 loc = result.getLocation();
            sl.sendParticles(ParticleTypes.SMOKE, loc.x, loc.y, loc.z, 3, 0.08, 0.08, 0.08, 0.02);
        }
        this.discard();
    }
}
