package com.fib.fib.miscellaneous.nuke;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

/**
 * 核爆的「方块分类规则」。
 *
 * <p>把散落在爆炸结算里的判断收拢成静态谓词，便于统一维护：
 * 哪种方块算树叶、算木头、算易碎、算不可破坏……</p>
 */
public final class NukeBlockRules {

    /** 强化深板岩的爆炸抗性（55），用作「爆轰范围外圈能否幸存」的阈值。 */
    public static final float BLAST_SURVIVE_RESISTANCE = 55.0F;

    private NukeBlockRules() {
    }

    /**
     * 是否可被核爆直接清除。
     * 用「挖掘硬度 &gt;= 0」判定：基岩、屏障、命令方块、末地传送门框等不可破坏方块会被跳过。
     */
    public static boolean isDestructible(BlockGetter level, BlockPos pos, BlockState state) {
        return state.getDestroySpeed(level, pos) >= 0.0F;
    }

    /** 树叶。 */
    public static boolean isLeaves(BlockState state) {
        return state.is(BlockTags.LEAVES);
    }

    /** 是否本模组自己的碳化方块（用于幂等排除）。 */
    private static boolean isOwnCarbonized(BlockState state) {
        Block block = state.getBlock();
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        if (!com.fib.fib.FIBMod.MOD_ID.equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath();
        return "carbonized_log".equals(path) || "carbonized_planks".equals(path);
    }

    /** 原木 / 菌柄 / 下界木。 */
    public static boolean isLog(BlockState state) {
        // 自家碳化方块显式排除，避免二次碳化（幂等）
        if (isOwnCarbonized(state)) {
            return false;
        }
        // LOGS 只含主世界/下界的原木，不含「去皮原木」和「菌柄」的部分变种。
        // 单独补齐，否则会出现「有些原木没被碳化」的情况。
        if (state.is(BlockTags.LOGS)) {
            return true;
        }
        // 兜底：按注册名判断（xxx_log / xxx_stem / xxx_wood / stripped_xxx）
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        return path.endsWith("_log") || path.endsWith("_wood")
                || path.endsWith("_stem") || path.endsWith("_hyphae")
                || path.startsWith("stripped_");
    }

    /** 木板。 */
    public static boolean isPlanks(BlockState state) {
        if (isOwnCarbonized(state)) {
            return false;
        }
        return state.is(BlockTags.PLANKS);
    }

    /** 树木类（原木 + 木板），热辐射会把它碳化。 */
    public static boolean isWood(BlockState state) {
        return isLog(state) || isPlanks(state)
                || isCarbonizableStairs(state) || isCarbonizableSlab(state);
    }

    /**
     * 木质楼梯（会被换成碳化楼梯并保留朝向）。
     *
     * <p>用「是否木制」判断而不是只看 {@code BlockTags.WOODEN_STAIRS}：
     * 模组楼梯常常没打 tag，但材质确实是木头。</p>
     */
    public static boolean isCarbonizableStairs(BlockState state) {
        if (!(state.getBlock() instanceof net.minecraft.world.level.block.StairBlock)) {
            return false;
        }
        if (isOwnCarbonized(state)) {
            return false;
        }
        // 打了木质 tag 的楼梯
        if (state.is(BlockTags.WOODEN_STAIRS)) {
            return true;
        }
        // 兜底：方块 id 里含木头关键词
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        return path.contains("planks") || path.contains("wood") || path.contains("log")
                || path.contains("_oak") || path.contains("_birch") || path.contains("_spruce")
                || path.contains("_jungle") || path.contains("_acacia") || path.contains("_dark_oak")
                || path.contains("_mangrove") || path.contains("_cherry") || path.contains("_bamboo")
                || path.contains("_crimson") || path.contains("_warped");
    }

    /**
     * 木质半砖（会被换成碳化半砖并保留上下半形态）。
     */
    public static boolean isCarbonizableSlab(BlockState state) {
        if (!(state.getBlock() instanceof net.minecraft.world.level.block.SlabBlock)) {
            return false;
        }
        if (isOwnCarbonized(state)) {
            return false;
        }
        if (state.is(BlockTags.WOODEN_SLABS)) {
            return true;
        }
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        return path.contains("planks") || path.contains("wood") || path.contains("log")
                || path.contains("_oak") || path.contains("_birch") || path.contains("_spruce")
                || path.contains("_jungle") || path.contains("_acacia") || path.contains("_dark_oak")
                || path.contains("_mangrove") || path.contains("_cherry") || path.contains("_bamboo")
                || path.contains("_crimson") || path.contains("_warped");
    }

    /**
     * 会烧成「碳化木堆」的其它木质结构：栅栏、门、活板门、告示牌、木台阶以外的木制品等。
     *
     * <p>排除原木/木板/楼梯/半砖——它们有各自的碳化变种。</p>
     */
    public static boolean isOtherWood(BlockState state) {
        if (isOwnCarbonized(state) || isLog(state) || isPlanks(state)) {
            return false;
        }
        if (state.getBlock() instanceof net.minecraft.world.level.block.StairBlock
                || state.getBlock() instanceof net.minecraft.world.level.block.SlabBlock) {
            return false;
        }
        return state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_TRAPDOORS)
                || state.is(BlockTags.WOODEN_FENCES) || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.WOODEN_BUTTONS) || state.is(BlockTags.WOODEN_PRESSURE_PLATES)
                || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.STANDING_SIGNS) || state.is(BlockTags.WALL_SIGNS)
                || state.is(BlockTags.CEILING_HANGING_SIGNS) || state.is(BlockTags.WALL_HANGING_SIGNS)
                || state.is(BlockTags.BANNERS) || state.is(BlockTags.CAMPFIRES)
                || state.is(BlockTags.FLOWER_POTS);
    }

    /** 下界木（菌柄 + 菌核 + 下界木板），用于「85 格外不碳化」的例外。 */
    public static boolean isNetherWood(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.CRIMSON_STEM || block == Blocks.WARPED_STEM
                || block == Blocks.CRIMSON_HYPHAE || block == Blocks.WARPED_HYPHAE
                || block == Blocks.CRIMSON_PLANKS || block == Blocks.WARPED_PLANKS;
    }

    /** 草、花、蕨等地面植被（热辐射会直接烧掉）。 */
    public static boolean isGroundVegetation(BlockState state) {
        if (state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS)) {
            return true;
        }
        Block block = state.getBlock();
        // 1.20.1 的官方映射里，矮草（grass）就叫 Blocks.GRASS，没有 SHORT_GRASS
        return block == Blocks.GRASS || block == Blocks.TALL_GRASS || block == Blocks.FERN
                || block == Blocks.LARGE_FERN || block == Blocks.DEAD_BUSH
                || block == Blocks.SWEET_BERRY_BUSH
                || block == Blocks.NETHER_SPROUTS || block == Blocks.CRIMSON_ROOTS
                || block == Blocks.WARPED_ROOTS || block == Blocks.BROWN_MUSHROOM
                || block == Blocks.RED_MUSHROOM || block == Blocks.SUGAR_CANE
                || block == Blocks.BAMBOO || block == Blocks.CACTUS || block == Blocks.LILY_PAD
                || block == Blocks.VINE || block == Blocks.GLOW_LICHEN;
    }

    /**
     * 会被烧成「枯萎土」的表层土壤。
     *
     * <p>只包括<b>表层</b>（有草皮的）：草方块、菌丝、灰化土、缠根泥土、土径、耕地。
     * 普通泥土 / 砂土不算——它们本来就是裸露的土，不需要再"烧死"，
     * 这样地下的大量泥土不会被无谓改写。</p>
     */
    public static boolean isSurfaceSoil(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.GRASS_BLOCK || block == Blocks.MYCELIUM
                || block == Blocks.PODZOL || block == Blocks.ROOTED_DIRT
                || block == Blocks.DIRT_PATH || block == Blocks.FARMLAND;
    }

    /** 冰类（热辐射直接气化）。 */
    public static boolean isIce(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.ICE || block == Blocks.BLUE_ICE || block == Blocks.PACKED_ICE
                || block == Blocks.FROSTED_ICE || block == Blocks.SNOW || block == Blocks.SNOW_BLOCK
                || block == Blocks.POWDER_SNOW;
    }

    /** 液体（水、岩浆，热辐射会让水消失）。 */
    public static boolean isWater(BlockState state) {
        // 不只看原版水方块：还要覆盖含水层、模组流体、以及 waterlogged 的方块
        if (state.getBlock() == Blocks.WATER || state.getBlock() == Blocks.BUBBLE_COLUMN) {
            return true;
        }
        var fluid = state.getFluidState();
        return !fluid.isEmpty() && fluid.is(net.minecraft.tags.FluidTags.WATER);
    }

    /**
     * 玻璃与玻璃板（第二冲击波会震碎）。
     *
     * <p>判定分三层，避免漏人：</p>
     * <ol>
     *   <li>Forge 的 {@code Tags.Blocks.GLASS} / {@code GLASS_PANES}——覆盖绝大多数模组玻璃；</li>
     *   <li>原版 {@code BlockTags.IMPERMEABLE}——无色玻璃／染色玻璃属于这里；</li>
     *   <li>兜底：类名里带 "Glass/Pane" 或方块 id 路径含 "glass/pane"——
     *       防止某些模组的玻璃没有打 tag。</li>
     * </ol>
     */
    public static boolean isFragileGlass(BlockState state) {
        if (state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES)
                || state.is(BlockTags.IMPERMEABLE)) {
            return true;
        }
        Block block = state.getBlock();
        if (block == Blocks.GLOWSTONE || block == Blocks.SEA_LANTERN) {
            return true;
        }
        // 兜底：按注册名判断
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        String path = id.getPath();
        return path.contains("glass") || path.contains("pane");
    }

    /** 是否可以「落地成灰」——灰尘层只铺在完整实心方块上。 */
    public static boolean canHoldDust(BlockState state) {
        return state.canOcclude();
    }

    /** 是否是空位（用于热辐射点火）。 */
    public static boolean isAirLike(BlockState state) {
        return state.isAir();
    }

    /** 黑曜石 / 哭泣黑曜石（爆轰范围会熔成岩浆）。 */
    public static boolean isObsidian(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN;
    }
}
