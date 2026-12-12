package com.fib.fib.miscellaneous.turret;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * 弹药盒支持（对接 TACZ 的 {@code IAmmoBox}）。
 */
public final class TurretAmmoBox {

    /** TACZ 弹药盒的物品 id。 */
    public static final String AMMO_BOX_ID = "tacz:ammo_box";

    /** NBT：弹药类型（与 TACZ 一致）。 */
    public static final String TAG_AMMO_ID = "AmmoId";
    /** NBT：剩余发数（与 TACZ 一致）。 */
    public static final String TAG_AMMO_COUNT = "AmmoCount";
    /** NBT：无限盒（单一口径）。TACZ 原生字段。 */
    public static final String TAG_CREATIVE = "Creative";
    /** NBT：万能无限盒。TACZ 原生字段。 */
    public static final String TAG_ALL_TYPE_CREATIVE = "AllTypeCreative";

    /**
     * 煤球弹使用的 TACZ 口径 id。
     *
     * <p><b>2026-12-07 起改为读配置</b>（{@code config/fib_mod-turret.toml}
     * 的 {@code [ammo].coal_ball}），默认 {@code fib_mod:coal_ball}。
     * 用方法而不是静态常量，避免类初始化早于配置加载时读到空值。</p>
     */
    public static String coalBallAmmoId() {
        String id;
        try {
            id = TurretConfig.coalBallAmmoIdString();
        } catch (Throwable ignored) {
            id = "fib_mod:coal_ball";
        }
        return (id == null || id.isBlank()) ? "fib_mod:coal_ball" : id;
    }

    /**
     * 兼容旧常量名。
     *
     * @deprecated 配置可能变化，请改用 {@link #coalBallAmmoId()}。
     */
    @Deprecated
    public static final String COAL_BALL_AMMO_ID = "fib_mod:coal_ball";

    private TurretAmmoBox() {
    }

    /** 是否是弹药盒物品（不看里面装什么）。 */
    public static boolean isBox(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        var id = net.minecraftforge.registries.ForgeRegistries.ITEMS
                .getKey(stack.getItem());
        return id != null && AMMO_BOX_ID.equals(id.toString());
    }

    /** 是否是「无限盒」（单一口径）。 */
    public static boolean isCreative(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(TAG_CREATIVE);
    }

    /** 是否是「万能无限盒」（所有口径通用）。 */
    public static boolean isAllTypeCreative(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(TAG_ALL_TYPE_CREATIVE);
    }

    /** 是否是任何一种无限盒。 */
    public static boolean isInfinite(ItemStack stack) {
        return isCreative(stack) || isAllTypeCreative(stack);
    }

    /**
     * 弹药盒里是否确实还有可消耗的弹药（无限盒恒为 true，普通盒要求余量 &gt; 0）。
     *
     * <p>普通弹药盒耗尽后会以空盒形态留在槽位里；若不校验余量，
     * {@code hasAmmo()} / {@code hasCoalBall()} 会把空盒误判为有弹，
     * 导致炮塔持续进入 ENGAGE 空转甚至锁死煤球模式。</p>
     */
    public static boolean hasUsableAmmo(ItemStack stack) {
        if (!isBox(stack)) {
            return false;
        }
        return isInfinite(stack) || count(stack) > 0;
    }

    /**
     * 弹药盒里装的是不是「煤球弹」（且有可用余量）。
     *
     * <p>【关键修复】不再把所有 {@code AllTypeCreative}（万能无限盒）一律判成煤球盒：
     * 万能无限盒默认 {@code AmmoId = tacz:308}，旧实现返回 true 会导致放入万能无限盒后
     * 防空炮被强行锁入「煤球专用模式」，308 机炮与导弹全部失效。
     * 只有明确装填 {@link #coalBallAmmoId()} 的弹药盒（含对应单口径无限盒）才返回 true。</p>
     */
    public static boolean isCoalBallBox(ItemStack stack) {
        if (!hasUsableAmmo(stack)) {
            return false;
        }
        String id = ammoIdOf(stack);
        return coalBallAmmoId().equals(id);
    }

    /**
     * 这个物品栈是不是该武器可用的弹药盒。
     */
    public static boolean isBoxFor(ItemStack stack, TurretWeaponId weapon) {
        if (!isBox(stack)) {
            return false;
        }
        if (isAllTypeCreative(stack)) {
            return true;
        }
        if (isCoalBallBox(stack)) {
            return true;
        }
        var required = weapon.getTaczAmmoId();
        if (required == null) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_AMMO_ID)) {
            return true;
        }
        return required.toString().equals(tag.getString(TAG_AMMO_ID));
    }

    /** 剩余发数（无限盒返回一个大数）。 */
    public static int count(ItemStack stack) {
        if (isInfinite(stack)) {
            return Integer.MAX_VALUE;
        }
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Math.max(0, tag.getInt(TAG_AMMO_COUNT));
    }

    /**
     * 弹药盒里装的口径 id（如 {@code tacz:308}）。
     *
     * @return 未初始化 / 无 NBT 时返回 {@code null}
     */
    public static String ammoIdOf(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_AMMO_ID)) {
            return null;
        }
        String s = tag.getString(TAG_AMMO_ID);
        return s.isEmpty() ? null : s;
    }

    /**
     * 消耗一发。
     *
     * @return true = 成功消耗（无限盒永远返回 true）
     */
    public static boolean consumeOne(ServerLevel level, ItemStack stack) {
        if (!isBox(stack)) {
            return false;
        }
        if (isInfinite(stack)) {
            return true;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return false;
        }
        int cur = tag.getInt(TAG_AMMO_COUNT);
        if (cur <= 0) {
            return false;
        }
        tag.putInt(TAG_AMMO_COUNT, cur - 1);
        return true;
    }

    // ==================================================================
    // 给调试指令用：构造两种无限盒
    // ==================================================================

    public static ItemStack makeCreativeBox(String ammoId) {
        var item = net.minecraftforge.registries.ForgeRegistries.ITEMS
                .getValue(new ResourceLocation(AMMO_BOX_ID));
        if (item == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(TAG_AMMO_ID, ammoId);
        tag.putInt(TAG_AMMO_COUNT, 999);
        tag.putBoolean(TAG_CREATIVE, true);
        return stack;
    }

    public static ItemStack makeAllTypeCreativeBox() {
        var item = net.minecraftforge.registries.ForgeRegistries.ITEMS
                .getValue(new ResourceLocation(AMMO_BOX_ID));
        if (item == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(TAG_AMMO_ID, "tacz:308");
        tag.putInt(TAG_AMMO_COUNT, 999);
        tag.putBoolean(TAG_CREATIVE, true);
        tag.putBoolean(TAG_ALL_TYPE_CREATIVE, true);
        return stack;
    }
}
