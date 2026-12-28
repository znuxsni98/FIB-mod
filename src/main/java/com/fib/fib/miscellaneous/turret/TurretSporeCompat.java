package com.fib.fib.miscellaneous.turret;

import com.fib.fib.init.damage.ModDamageTypes;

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
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 寒冰火箭弹与清理者共用的 Spore CDU 软依赖兼容层（参考 CDUBlockEntity#cleanInfection）。
 * <p>仅在检测到 {@code spore} 模组加载时执行菌染方块转化与菌类实体净化伤害；未安装时安全跳过。</p>
 */
public final class TurretSporeCompat {

    private static final TagKey<Block> REMOVABLE_FOLIAGE = TagKey.create(
            Registries.BLOCK, new ResourceLocation("spore", "removable_foliage"));

    /** 不应被寒冰火箭弹或清理者误破坏的 Spore 功能型机器/容器/已冻结方块。 */
    private static final Set<String> PROTECTED_SPORE_BLOCKS = Set.of(
            "cdu", "zoaholic", "surgery_table", "incubator", "container",
            "cabinet", "outpost_watcher", "lab_block", "lab_block1", "lab_block2", "lab_block3",
            "lab_slab", "lab_slab1", "lab_slab2", "lab_slab3", "lab_stair", "laboratory_bed",
            "halogen_light", "halogen_light_on", "broken_halogen_light", "broken_halogen_light_on",
            "iron_ladder", "vent_door", "vent_plate", "rusted_vent_plate", "rusted_reinforced_door",
            "frozen_remains", "freeze_burned_biomass", "frost_burned_biomass", "frost_burried_remains",
            "iced_biomass", "frozen_biomass", "frozen_reinforced_door", "crusted_bile"
    );

    /** 应直接清除为空气的菌丝/孢子/附着物/流体路径关键字。 */
    private static final Set<String> CLEAR_TO_AIR_KEYWORDS = Set.of(
            "vein", "root", "growth", "bloom", "fung", "sprout",
            "tendril", "foliage", "spore_blossom", "mycelium_veins", "stem", "sapling",
            "lump", "rotten_branch", "rotten_bush", "rotten_crops", "rotten_fern", "rotten_grass"
    );

    private static final boolean SPORE_LOADED = ModList.get().isLoaded("spore");
    private static volatile boolean cduMapInit = false;
    private static Map<Block, Block> cachedCduMap = Map.of();
    private static final java.util.concurrent.ConcurrentHashMap<Block, Boolean> PURIFIABLE_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private TurretSporeCompat() {
    }

    public static boolean isSporeLoaded() {
        return SPORE_LOADED;
    }

    /**
     * 判断指定位置的方块是否为可被类 CDU 净化的 Spore 污染方块。
     */
    public static boolean isPurifiableSporeBlock(ServerLevel level, BlockPos pos) {
        if (!SPORE_LOADED || !level.isLoaded(pos)) {
            return false;
        }
        return isPurifiableSporeState(level.getBlockState(pos));
    }

    /**
     * 快速判断方块状态是否可净化（跳过位置加载检查，适合扫描循环复用）。
     */
    public static boolean isPurifiableSporeState(BlockState state) {
        if (!SPORE_LOADED || state.isAir()) {
            return false;
        }
        Block b = state.getBlock();
        Boolean cached = PURIFIABLE_CACHE.get(b);
        if (cached != null) {
            return cached;
        }
        boolean result = computeIsPurifiable(state, b);
        PURIFIABLE_CACHE.put(b, result);
        return result;
    }

    private static boolean computeIsPurifiable(BlockState state, Block b) {
        if (getCduBlockMap().containsKey(b)) {
            return true;
        }
        if (state.is(REMOVABLE_FOLIAGE)) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
        if (id == null || !"spore".equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath();
        return !PROTECTED_SPORE_BLOCKS.contains(path)
                && !path.startsWith("frozen_")
                && !path.startsWith("frost_")
                && !path.startsWith("iced_");
    }

    /**
     * 仅在指定球形半径内执行类 CDU 的真菌方块冻结/净化（不对实体造成炮塔级伤害）。
     *
     * @return 实际净化/转化的方块数量
     */
    public static int purifyBlocksOnly(ServerLevel level, Vec3 center, double radius) {
        if (!isSporeLoaded()) {
            return 0;
        }
        int r = (int) Math.ceil(radius);
        double r2 = radius * radius;
        BlockPos origin = BlockPos.containing(center);

        Block frozenRemains = firstExistingBlock("spore", "frozen_remains", "frost_burried_remains");
        Block frostBurnedBiomass = firstExistingBlock("spore", "freeze_burned_biomass", "frost_burned_biomass", "iced_biomass", "frozen_biomass");
        Block crustedBile = getBlock("spore", "crusted_bile");
        Block frozenDoor = getBlock("spore", "frozen_reinforced_door");
        Map<Block, Block> cduMap = getCduBlockMap();

        int cleaned = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!level.isLoaded(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    Block b = state.getBlock();

                    // 1. 优先命中 Spore CDU 原生映射表
                    Block mapped = cduMap.get(b);
                    if (mapped != null) {
                        level.setBlock(pos, mapped.defaultBlockState(), 3);
                        cleaned++;
                        continue;
                    }

                    // 2. 标签直接清除的真菌植被
                    if (state.is(REMOVABLE_FOLIAGE)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        cleaned++;
                        continue;
                    }

                    // 3. 识别 spore 命名空间下的所有真菌方块并分类转化
                    ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
                    if (id == null || !"spore".equals(id.getNamespace())) {
                        continue;
                    }
                    String path = id.getPath();
                    if (PROTECTED_SPORE_BLOCKS.contains(path)
                            || path.startsWith("frozen_")
                            || path.startsWith("frost_")
                            || path.startsWith("iced_")) {
                        continue;
                    }

                    Block purified = purifyInfestedBlock(path);
                    if (purified != null) {
                        level.setBlock(pos, purified.defaultBlockState(), 3);
                        cleaned++;
                    } else if ("bile".equals(path) && crustedBile != null) {
                        level.setBlock(pos, crustedBile.defaultBlockState(), 3);
                        cleaned++;
                    } else if ("reinforced_door".equals(path) && frozenDoor != null) {
                        level.setBlock(pos, frozenDoor.defaultBlockState(), 3);
                        cleaned++;
                    } else if (path.contains("remains") || path.contains("remnant") || path.contains("corpse")) {
                        if (frozenRemains != null) {
                            level.setBlock(pos, frozenRemains.defaultBlockState(), 3);
                        } else {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        }
                        cleaned++;
                    } else if (shouldClearToAir(path, state, level, pos)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        cleaned++;
                    } else if (frostBurnedBiomass != null) {
                        level.setBlock(pos, frostBurnedBiomass.defaultBlockState(), 3);
                        cleaned++;
                    } else if (frozenRemains != null) {
                        level.setBlock(pos, frozenRemains.defaultBlockState(), 3);
                        cleaned++;
                    }
                }
            }
        }
        return cleaned;
    }

    /**
     * 在寒冰火箭弹 1.5 倍爆炸半径内执行类 CDU 净化。
     */
    public static void applyCduEffect(ServerLevel level, Vec3 center, double radius) {
        if (!isSporeLoaded()) {
            return;
        }
        double r2 = radius * radius;
        purifyBlocksOnly(level, center, radius);

        // 对范围内的 Spore 菌类实体造成额外冻结净化伤害
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (e.position().distanceToSqr(center) > r2) continue;
            ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            if (key != null && "spore".equals(key.getNamespace())) {
                e.hurt(ModDamageTypes.freeze(level), 18.0F);
                e.setTicksFrozen(Math.max(e.getTicksFrozen(), 200));
                com.fib.fib.compat.sporecold.SporeColdManager.applyCryoRocketFrostbite(e);
            }
        }
    }

    @Nullable
    private static Block purifyInfestedBlock(String path) {
        if (!path.startsWith("infested_")) return null;
        String suffix = path.substring("infested_".length());
        if (suffix.startsWith("laboratory_block")) {
            String idx = suffix.substring("laboratory_block".length());
            return getBlock("spore", "lab_block" + idx);
        }
        return getBlock("minecraft", suffix);
    }

    private static boolean shouldClearToAir(String path, BlockState state, ServerLevel level, BlockPos pos) {
        for (String kw : CLEAR_TO_AIR_KEYWORDS) {
            if (path.contains(kw)) {
                return true;
            }
        }
        return !state.isCollisionShapeFullBlock(level, pos) && !path.contains("biomass") && !path.contains("membrane");
    }

    /** 尝试通过反射读取 Spore CDUBlockEntity 的原生方块转化表（兼容不同小版本）。 */
    @SuppressWarnings("unchecked")
    private static Map<Block, Block> getCduBlockMap() {
        if (cduMapInit) return cachedCduMap;
        cduMapInit = true;
        Map<Block, Block> result = new HashMap<>();
        try {
            Class<?> cls = Class.forName("com.Harbinger.Spore.SBlockEntities.CDUBlockEntity");
            for (var field : cls.getDeclaredFields()) {
                if (Map.class.isAssignableFrom(field.getType())
                        && java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    Object val = field.get(null);
                    if (val instanceof Map<?, ?> raw) {
                        for (var entry : raw.entrySet()) {
                            if (entry.getKey() instanceof Block k && entry.getValue() instanceof Block v) {
                                result.put(k, v);
                            } else if (entry.getKey() instanceof BlockState ks && entry.getValue() instanceof BlockState vs) {
                                result.put(ks.getBlock(), vs.getBlock());
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        cachedCduMap = result;
        return cachedCduMap;
    }

    @Nullable
    private static Block firstExistingBlock(String ns, String... paths) {
        for (String path : paths) {
            Block b = getBlock(ns, path);
            if (b != null) return b;
        }
        return null;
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
