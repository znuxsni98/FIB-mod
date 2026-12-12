package com.fib.fib.miscellaneous.turret;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * 寒冰火箭弹 Spore CDU 软依赖兼容层（参考 CDUBlockEntity#cleanInfection）。
 * <p>仅在检测到 {@code spore} 模组加载时执行菌染方块转化与菌类实体净化伤害；未安装时安全跳过。</p>
 */
public final class TurretSporeCompat {

    private static final TagKey<Block> REMOVABLE_FOLIAGE = TagKey.create(
            Registries.BLOCK, new ResourceLocation("spore", "removable_foliage"));

    private TurretSporeCompat() {
    }

    public static boolean isSporeLoaded() {
        return ModList.get().isLoaded("spore");
    }

    /**
     * 在寒冰火箭弹 1.5 倍爆炸半径内执行类 CDU 净化。
     */
    public static void applyCduEffect(ServerLevel level, Vec3 center, double radius) {
        if (!isSporeLoaded()) {
            return;
        }
        int r = (int) Math.ceil(radius);
        double r2 = radius * radius;
        BlockPos origin = BlockPos.containing(center);

        Block frozenRemains = getBlock("spore", "frozen_remains");
        Block frostBurnedBiomass = getBlock("spore", "frost_burned_biomass");
        Block remains = getBlock("spore", "remains");
        Block biomass = getBlock("spore", "biomass");
        Block membrane = getBlock("spore", "membrane_block");
        Block bile = getBlock("spore", "bile");

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    BlockPos pos = origin.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    Block b = state.getBlock();

                    if (state.is(REMOVABLE_FOLIAGE) || (bile != null && b == bile)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                    } else if (remains != null && b == remains && frozenRemains != null) {
                        level.setBlock(pos, frozenRemains.defaultBlockState(), 3);
                    } else if (((biomass != null && b == biomass) || (membrane != null && b == membrane))
                            && frostBurnedBiomass != null) {
                        level.setBlock(pos, frostBurnedBiomass.defaultBlockState(), 3);
                    }
                }
            }
        }

        // 对范围内的 Spore 菌类实体造成额外冻结净化伤害
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (e.position().distanceToSqr(center) > r2) continue;
            ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            if (key != null && "spore".equals(key.getNamespace())) {
                e.hurt(TurretDamageTypes.freeze(level), 18.0F);
                e.setTicksFrozen(Math.max(e.getTicksFrozen(), 200));
            }
        }
    }

    @Nullable
    private static Block getBlock(String ns, String path) {
        ResourceLocation id = new ResourceLocation(ns, path);
        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            return null;
        }
        return ForgeRegistries.BLOCKS.getValue(id);
    }
}
