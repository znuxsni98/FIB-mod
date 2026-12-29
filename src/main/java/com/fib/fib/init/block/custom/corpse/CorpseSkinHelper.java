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
import java.util.Locale;

/**
 * 尸体方块多皮肤（64x64 玩家皮肤格式）共享逻辑：
 * <ul>
 *   <li>支持 0..39 共 40 套皮肤（00-23 为经典废土皮肤，24-39 为 5 大阵营主题皮肤）；</li>
 *   <li>支持按阵营权重自动抽取（常规平民/幸存者与军警权重更高，防化/医疗次之，感染/教团作为稀有叙事点缀）；</li>
 *   <li>支持物品 NBT 显式指定 {@code BlockStateTag.skin}、{@code CorpseSkin} 或 {@code CorpseFaction}（如 {@code "military"}、{@code "hazmat"}、{@code "medical"}、{@code "survivor"}、{@code "infected"}）；</li>
 *   <li>结构生成、CityWorld 或 {@code /setblock} 放置的未指定皮肤尸体通过一次性 1-tick 调度自动抽取并锁定，零常驻性能开销。</li>
 * </ul>
 */
public final class CorpseSkinHelper {
    public static final int SKIN_COUNT = 40;
    public static final IntegerProperty SKIN = IntegerProperty.create("skin", 0, SKIN_COUNT - 1);
    public static final String CUSTOM_SKIN_TAG = "CorpseSkin";
    public static final String CUSTOM_FACTION_TAG = "CorpseFaction";
    public static final String SKIN_ROLLED_TAG = "SkinRolled";

    /** 仅同步客户端并跳过邻居连锁更新，避免批量结构生成时引发无谓的邻格更新风暴。 */
    private static final int FAST_SKIN_UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /**
     * 40 套皮肤的阵营抽取权重表（总权重动态求和，保持末世城市与巨构叙事密度自然分布）：
     * - 00..23: 经典平民/基础废土皮肤（权重 3）
     * - 24..26: 军警/特战（权重 4）
     * - 27..29: 核生化/洁净室科研（权重 3）
     * - 30..32: 医院/战地医疗（权重 3）
     * - 33..35: 拾荒者/避难所技师（权重 4）
     * - 36..39: 真菌侵蚀/诡厄教团/核爆碳化（权重 2，稀有叙事点缀）
     */
    private static final int[] SKIN_WEIGHTS = {
            3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3,
            3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3,
            4, 4, 4,
            3, 3, 3,
            3, 3, 3,
            4, 4, 4,
            2, 2, 2, 2
    };
    private static final int TOTAL_WEIGHT;

    static {
        int sum = 0;
        for (int w : SKIN_WEIGHTS) {
            sum += w;
        }
        TOTAL_WEIGHT = sum;
    }

    private CorpseSkinHelper() {}

    /** 按全池阵营权重随机抽取皮肤编号（0..39）。 */
    public static int rollWeightedSkin(RandomSource random) {
        int roll = random.nextInt(TOTAL_WEIGHT);
        int acc = 0;
        for (int i = 0; i < SKIN_WEIGHTS.length; i++) {
            acc += SKIN_WEIGHTS[i];
            if (roll < acc) {
                return i;
            }
        }
        return random.nextInt(SKIN_COUNT);
    }

    /** 按指定阵营名称随机抽取对应区间皮肤（供结构与指令使用）。 */
    public static int rollFactionSkin(String faction, RandomSource random) {
        return switch (faction.toLowerCase(Locale.ROOT)) {
            case "military", "swat", "soldier" -> 24 + random.nextInt(3);
            case "hazmat", "lab", "scientist" -> 27 + random.nextInt(3);
            case "medical", "hospital", "medic" -> 30 + random.nextInt(3);
            case "survivor", "scavenger", "worker" -> 33 + random.nextInt(3);
            case "infected", "cult", "fungal", "charred" -> 36 + random.nextInt(4);
            case "civilian", "classic" -> random.nextInt(24);
            default -> rollWeightedSkin(random);
        };
    }

    /** 返回皮肤所属阵营标签（用于 F3+H 高级物品提示）。 */
    public static String getSkinFactionLabel(int skin) {
        if (skin >= 24 && skin <= 26) return "军警特战";
        if (skin >= 27 && skin <= 29) return "核生化科研";
        if (skin >= 30 && skin <= 32) return "医院急救";
        if (skin >= 33 && skin <= 35) return "废土幸存者";
        if (skin >= 36 && skin <= 39) return "感染/异端";
        return "经典废土";
    }

    /** 从物品栈中解析显式指定的皮肤编号；未指定或越界返回 null。 */
    @Nullable
    public static Integer readExplicitSkin(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return null;
        }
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
        if (tag.contains(CUSTOM_SKIN_TAG, Tag.TAG_ANY_NUMERIC)) {
            int val = tag.getInt(CUSTOM_SKIN_TAG);
            if (val >= 0 && val < SKIN_COUNT) return val;
        }
        return null;
    }

    /** 根据物品 NBT 决定放置皮肤：优先精确编号，其次阵营限定，默认全池阵营权重抽取。 */
    public static int resolvePlacementSkin(ItemStack stack, RandomSource random) {
        Integer explicit = readExplicitSkin(stack);
        if (explicit != null) {
            return explicit;
        }
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(CUSTOM_FACTION_TAG, Tag.TAG_STRING)) {
            return rollFactionSkin(tag.getString(CUSTOM_FACTION_TAG), random);
        }
        return rollWeightedSkin(random);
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

    /** 物品提示栏显示当前锁定的皮肤编号与阵营（仅 F3+H 高级提示可见）。 */
    public static void appendSkinTooltip(ItemStack stack, List<Component> tooltip, boolean advanced) {
        if (!advanced) return;
        Integer explicit = readExplicitSkin(stack);
        if (explicit != null) {
            tooltip.add(Component.literal(String.format("皮肤样式: #%02d (%s)", explicit, getSkinFactionLabel(explicit)))
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.literal(String.format("皮肤样式: 放置时按阵营权重随机 (00-%02d)", SKIN_COUNT - 1))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static void onCorpsePlacedByPlayer(Level level, BlockPos pos, BlockState state, ItemStack stack) {
        if (level.isClientSide || !state.hasProperty(SKIN)) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof ICorpseSkinCarrier carrier) {
            carrier.markCorpseSkinRolled(true);
        }
    }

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
            carrier.markCorpseSkinRolled(false);
            return;
        }
        level.scheduleTick(pos, state.getBlock(), 1);
    }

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
            targetSkin = rollWeightedSkin(random);
        }
        carrier.markCorpseSkinRolled(true);
        if (state.getValue(SKIN) != targetSkin) {
            level.setBlock(pos, state.setValue(SKIN, targetSkin), FAST_SKIN_UPDATE_FLAGS);
        }
    }
}
