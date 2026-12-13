package com.fib.fib.init.block.custom.corpse;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 尸体方块多皮肤（64x64 玩家皮肤格式）共享逻辑：
 * <ul>
 *   <li>支持 0..23 共 24 套皮肤；</li>
 *   <li>放置时优先读取物品 NBT 中的 {@code BlockStateTag.skin} 或 {@code CorpseSkin}，无指定则随机抽取；</li>
 *   <li>挖掘掉落（配合 loot_table {@code copy_state}）与创造中键复制均自动保留 {@code BlockStateTag.skin}。</li>
 * </ul>
 */
public final class CorpseSkinHelper {
    public static final int SKIN_COUNT = 24;
    public static final IntegerProperty SKIN = IntegerProperty.create("skin", 0, SKIN_COUNT - 1);
    public static final String CUSTOM_SKIN_TAG = "CorpseSkin";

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

    /** 物品提示栏显示当前锁定的皮肤编号（未锁定则提示随机）。 */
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
}
