package com.fib.fib.init.block.custom.corpse;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 尸体方块多皮肤（64x64 玩家皮肤格式）共享逻辑：
 * <ul>
 *   <li>支持 0..23 共 24 套皮肤；</li>
 *   <li>玩家放置时优先读取物品 NBT 中的 {@code BlockStateTag.skin} 或 {@code CorpseSkin}，无指定则随机抽取；</li>
 *   <li>结构生成、CityWorld 或 {@code /setblock} 放置的未指定皮肤尸体（默认 {@code skin=0} 且无 {@code SkinRolled} 标记），
 *       通过一次性 1-tick 调度自动随机抽取并持久化标记，无任何常驻 Ticker，零日常性能开销；</li>
 *   <li>挖掘掉落（配合 loot_table {@code copy_state}）与创造中键复制均自动保留 {@code BlockStateTag.skin}。</li>
 * </ul>
 */
public final class CorpseSkinHelper {
    public static final int SKIN_COUNT = 24;
    public static final IntegerProperty SKIN = IntegerProperty.create("skin", 0, SKIN_COUNT - 1);
    public static final String CUSTOM_SKIN_TAG = "CorpseSkin";
    public static final String SKIN_ROLLED_TAG = "SkinRolled";

    /** 仅同步客户端并跳过邻居连锁更新，避免批量结构生成时引发无谓的邻格更新风暴。 */
    private static final int FAST_SKIN_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private CorpseSkinHelper() {}

    /** 从物品栈中解析显式指定的皮肤编号；未指定或越界返回 null。 */
    @Nullable
    public static Integer readExplicitSkin(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return null;
        }
        // 1. 优先读取原版 BlockStateTag.skin（挖掘保留 / copy_state / /give BlockStateTag）
        if (tag.contains("BlockStateTag", Tag.TAG_COMPOUND)) {
            CompoundTag bst = tag.getCompound("BlockStateTag");
            if (bst.contains("skin", Tag.TAG_STRING)) {
                try {
                    int val = Integer.parseInt(bst.getString("skin"));
                    if (val >= 0 && val < SKIN_COUNT) return val;
                } catch (NumberFormatException ignored) {}
            } else if (bst.contains("skin", Tag.TAG_ANY_NUMERIC)) {
                int val = bst.getInt("skin");
                if (val >= 0 && val < SKIN_COUNT) return val;
            }
        }
        // 2. 兼容便捷自定义键 CorpseSkin（如 /give @p fib_mod:corpse_3{CorpseSkin:5}）
        if (tag.contains(CUSTOM_SKIN_TAG, Tag.TAG_ANY_NUMERIC)) {
            int val = tag.getInt(CUSTOM_SKIN_TAG);
            if (val >= 0 && val < SKIN_COUNT) return val;
        }
        return null;
    }

    /** 根据物品 NBT 决定放置皮肤：有指定则严格套用，无指定则随机抽取。 */
    public static int resolvePlacementSkin(ItemStack stack, RandomSource random) {
        Integer explicit = readExplicitSkin(stack);
        return explicit != null ? explicit : random.nextInt(SKIN_COUNT);
    }

    /** 将方块当前 skin 写入物品栈（供创造模式中键复制使用）。 */
    public static ItemStack applySkinToStack(ItemStack stack, BlockState state) {
        if (state.hasProperty(SKIN)) {
            int skin = state.getValue(SKIN);
            CompoundTag bst = stack.getOrCreateTagElement("BlockStateTag");
            bst.putString("skin", Integer.toString(skin));
        }
        return stack;
    }

    /** 物品提示栏显示当前锁定的皮肤编号（仅 F3+H 高级提示可见）。 */
    public static void appendSkinTooltip(ItemStack stack, List<Component> tooltip, boolean advanced) {
        if (!advanced) return;
        Integer explicit = readExplicitSkin(stack);
        if (explicit != null) {
            tooltip.add(Component.literal(String.format("皮肤样式: #%02d", explicit))
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.literal("皮肤样式: 放置时随机 (00-23)")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /**
     * 玩家手持物品放置完成后立即调用：标记该位置皮肤已确定，
     * 防止玩家故意放置 {@code skin=0} 物品时被后续 1-tick 自动随机覆盖。
     */
    public static void onCorpsePlacedByPlayer(Level level, BlockPos pos, BlockState state, ItemStack stack) {
        if (level.isClientSide || !state.hasProperty(SKIN)) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof ICorpseSkinCarrier carrier) {
            carrier.markCorpseSkinRolled(true);
        }
    }

    /**
     * 方块写入世界时（覆盖 {@code /setblock}、结构方块、CityWorld 与玩家放置）调用：
     * 仅在未确定皮肤时调度一次性 1-tick 检查，已显式指定非 0 皮肤则直接静默锁定。
     */
    public static void onCorpsePlaced(Level level, BlockPos pos, BlockState state, BlockState oldState) {
        if (level.isClientSide || oldState.is(state.getBlock()) || !state.hasProperty(SKIN)) {
            return;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof ICorpseSkinCarrier carrier) {
            scheduleAutoRollIfNeeded(level, pos, state, carrier);
        } else if (state.getValue(SKIN) == 0) {
            level.scheduleTick(pos, state.getBlock(), 1);
        }
    }

    /**
     * 供 {@link BlockEntity#onLoad()}（覆盖区块生成阶段绕过 onPlace 的情况）与 {@code onPlace} 复用：
     * <ul>
     *   <li>若已标记 {@code SkinRolled}，立即返回（O(1)，零调度）；</li>
     *   <li>若结构 NBT 已指定非 0 皮肤且无冲突，直接内存标记锁定（不脏区块、不调度）；</li>
     *   <li>仅当 {@code skin == 0} 或 BE 显式携带 {@code CorpseSkin} 与当前状态不一致时，调度一次性 1-tick 更新。</li>
     * </ul>
     */
    public static void scheduleAutoRollIfNeeded(Level level, BlockPos pos, BlockState state, ICorpseSkinCarrier carrier) {
        if (level.isClientSide || !state.hasProperty(SKIN) || carrier.isCorpseSkinRolled()) {
            return;
        }
        Integer explicit = carrier.getExplicitCorpseSkin();
        int current = state.getValue(SKIN);
        if (explicit != null) {
            if (current == explicit) {
                carrier.markCorpseSkinRolled(false);
                return;
            }
            level.scheduleTick(pos, state.getBlock(), 1);
            return;
        }
        if (current != 0) {
            // 结构文件已显式写入 skin=1..23，直接内存锁定，不脏区块、不触发任何更新
            carrier.markCorpseSkinRolled(false);
            return;
        }
        level.scheduleTick(pos, state.getBlock(), 1);
    }

    /** 一次性 1-tick 回调：为无皮肤 NBT 的结构/指令尸体随机抽取皮肤并锁定。 */
    public static void autoRollOnTick(ServerLevel level, BlockPos pos, BlockState state, RandomSource random) {
        if (!state.hasProperty(SKIN)) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof ICorpseSkinCarrier carrier) || carrier.isCorpseSkinRolled()) {
            return;
        }
        Integer explicit = carrier.getExplicitCorpseSkin();
        int targetSkin;
        if (explicit != null) {
            targetSkin = explicit;
        } else if (state.getValue(SKIN) != 0) {
            carrier.markCorpseSkinRolled(true);
            return;
        } else {
            targetSkin = random.nextInt(SKIN_COUNT);
        }
        carrier.markCorpseSkinRolled(true);
        if (state.getValue(SKIN) != targetSkin) {
            level.setBlock(pos, state.setValue(SKIN, targetSkin), FAST_SKIN_UPDATE_FLAGS);
        }
    }
}
