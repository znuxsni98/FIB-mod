package com.fib.fib.miscellaneous.turret;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * 弹药盒支持（对接 TACZ 的 {@code IAmmoBox}）。
 *
 * <h2>两种「无限弹药盒」（TACZ 原生字段）</h2>
 * <p>反汇编 {@code com.tacz.guns.api.item.nbt.AmmoBoxItemDataAccessor} 得到的真实 NBT 字段：</p>
 * <table border="1">
 *   <caption>TACZ 弹药盒 NBT</caption>
 *   <tr><th>字段</th><th>含义</th><th>行为</th></tr>
 *   <tr><td>{@code AmmoId}</td><td>装的弹药类型</td><td>如 {@code tacz:556x45}</td></tr>
 *   <tr><td>{@code AmmoCount}</td><td>剩余发数</td><td>消耗时递减</td></tr>
 *   <tr><td><b>{@code Creative}</b></td><td><b>无限盒（单一口径）</b></td>
 *       <td>消耗不减少，但只供 {@code AmmoId} 指定的那种弹药</td></tr>
 *   <tr><td><b>{@code AllTypeCreative}</b></td><td><b>万能无限盒</b></td>
 *       <td>消耗不减少，且<b>任何口径都能用</b></td></tr>
 *   <tr><td>{@code Level}</td><td>弹药盒等级</td><td>影响外观层级，不影响供弹</td></tr>
 * </table>
 *
 * <p>这两个字段是 TACZ 自带的，玩家用 {@code /give} 或 KubeJS 就能产出，
 * 我们<b>不需要新增物品</b>，只需要正确识别。</p>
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
     * 弹药盒里装的是不是「煤球弹」。
     *
     * <p>煤球弹的口径与加特林一致（{@code tacz:308}），
     * 所以装煤球弹的盒子对炮塔来说「就是 308 盒」——
     * 这样既不会显示成 12 号，也不用为煤球弹单独准备一种盒子。</p>
     *
     * <p>判定上它其实和普通 308 盒没区别，保留这个方法是为了
     * 让「煤球弹专用逻辑」有一个明确的入口，
     * 将来若改用独立口径只需改这一处与 {@code CoalBallItem.AMMO_ID}。</p>
     */
    public static boolean isCoalBallBox(ItemStack stack) {
        if (!isBox(stack)) {
            return false;
        }
        // 万能无限盒：什么都能喂，当然也能喂煤球弹
        if (isAllTypeCreative(stack)) {
            return true;
        }
        String id = ammoIdOf(stack);
        return id != null && id.equals(COAL_BALL_AMMO_ID);
    }

    /**
     * 煤球弹使用的 TACZ 口径 id。
     *
     * <p><b>必须与 {@code CoalBallItem.AMMO_ID} 保持一致</b>，
     * 否则「盒子能放但打不出来」。</p>
     *
     * <p>这是一个<b>注册过的独立弹药类型</b>（不是借用 308 / 12g），
     * 配套文件：</p>
     * <ul>
     *   <li>{@code data/fib_mod/index/ammo/coal_ball.json}</li>
     *   <li>{@code assets/fib_mod/display/ammo/coal_ball_display.json}</li>
     * </ul>
     * <p>这样 TACZ 弹药盒会显示成「煤球弹」，而不是 308 或 12。</p>
     */
    public static final String COAL_BALL_AMMO_ID = "fib_mod:coal_ball";

    /**
     * 这个物品栈是不是该武器可用的弹药盒。
     *
     * <p>判定顺序：</p>
     * <ol>
     *   <li>万能无限盒 → <b>直接放行</b>（任何口径）</li>
     *   <li><b>煤球弹盒</b> → 放行（作者要求「让弹药盒也能喂煤球弹」）</li>
     *   <li>无限盒 / 普通盒 → 检查 {@code AmmoId} 是否与武器口径匹配</li>
     * </ol>
     */
    public static boolean isBoxFor(ItemStack stack, TurretWeaponId weapon) {
        if (!isBox(stack)) {
            return false;
        }
        // 万能无限盒：无视口径
        if (isAllTypeCreative(stack)) {
            return true;
        }
        // 【煤球弹盒】它是独立口径（fib_mod:coal_ball），与加特林的
        // tacz:308 不相等。但煤球弹对所有武器都可用，
        // 所以这种盒子对任何武器都放行 —— 必须排在严格比对<b>之前</b>。
        if (isCoalBallBox(stack)) {
            return true;
        }
        var required = weapon.getTaczAmmoId();
        if (required == null) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_AMMO_ID)) {
            // 空盒 / 未初始化：放行交给 consumeOne 判断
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
     * <p>供 HUD 显示用 —— 玩家需要知道这个盒子喂的是什么弹。</p>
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
        // 两种无限盒都不消耗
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
        // 弹药盒用尽：保持空盒（TACZ 也是空盒保留，可再装填）
        return true;
    }

    // ==================================================================
    // 给调试指令用：构造两种无限盒
    // ==================================================================

    /**
     * 构造一个「单一口径」无限盒。
     *
     * @param ammoId 弹药类型，如 {@code tacz:308}
     */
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

    /**
     * 构造一个「万能」无限盒（任何口径通用）。
     */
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
