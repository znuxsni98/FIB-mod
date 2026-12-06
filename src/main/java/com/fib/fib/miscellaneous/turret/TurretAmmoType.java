package com.fib.fib.miscellaneous.turret;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 炮塔弹种 —— <b>直接复用 TACZ 的子弹改造附件物品</b>。
 *
 * <h2>为什么不自建物品</h2>
 * <p>TACZ 的这四个附件本身就有图标、有本地化、玩家也认识。自建一套等于
 * 重复造轮子，还得另做贴图。所以炮塔只做<b>识别 + 应用数值</b>，
 * 物品本体仍由 TACZ 提供。</p>
 *
 * <h2>数值来源</h2>
 * <p>全部照抄 TACZ {@code ammo_mod_*} 的 data json（已读 jar 内文件），
 * 保证炮塔和玩家手里的枪是同一套手感：</p>
 *
 * <table border="1">
 *   <caption>TACZ 原始效果</caption>
 *   <tr><th>弹种</th><th>附件 id</th><th>伤害</th><th>穿透</th><th>破甲</th><th>弹速</th><th>特殊</th></tr>
 *   <tr><td>全金属披甲 FMJ</td><td>{@code tacz:ammo_mod_fmj}</td><td>×0.9</td><td>+2</td><td>×1.5~1.75</td><td>×1.1</td><td>—</td></tr>
 *   <tr><td>空尖 HP</td><td>{@code tacz:ammo_mod_hp}</td><td>×1.3</td><td>=0</td><td>×0.5</td><td>×0.9</td><td>无穿透</td></tr>
 *   <tr><td>高爆 HE</td><td>{@code tacz:ammo_mod_he}</td><td>—</td><td>=1</td><td>×0.5</td><td>—</td><td>爆炸、射速 ×0.85</td></tr>
 *   <tr><td>燃烧 I</td><td>{@code tacz:ammo_mod_i}</td><td>×1.1</td><td>—</td><td>×0.8</td><td>×1.0</td><td>点燃</td></tr>
 * </table>
 *
 * <h2>谁能用（作者指定）</h2>
 * <ul>
 *   <li><b>火焰喷射器 / 火箭筒不用</b> —— 它们本身已有专属机制</li>
 *   <li>加特林 / 普通枪 / 大威力枪 → FMJ、HP、燃烧</li>
 *   <li><b>大威力枪额外可用高爆</b></li>
 * </ul>
 *
 * <h2>装在哪里</h2>
 * <p>复用现有容器的一个空槽（不扩建容器、不新建物品）。
 * 见 {@code ModularTurretEntity.SLOT_AMMO_MOD}。</p>
 */
public enum TurretAmmoType {

    /** 标准弹：未安装任何改造附件。 */
    STANDARD("standard", "标准弹", null,
            1.00F, 0, 1.00F, 1.00F, false, false),

    /** 全金属披甲：穿透与破甲强，伤害略低。 */
    FMJ("fmj", "全金属披甲弹", "tacz:ammo_mod_fmj",
            0.90F, 2, 1.75F, 1.10F, false, false),

    /** 空尖：伤害高、无穿透、破甲差。 */
    HOLLOW_POINT("hp", "空尖弹", "tacz:ammo_mod_hp",
            1.30F, -1, 0.50F, 0.90F, false, false),

    /** 燃烧：伤害略增 + 点燃实体。 */
    INCENDIARY("incendiary", "燃烧弹", "tacz:ammo_mod_i",
            1.10F, 0, 0.80F, 1.00F, false, true),

    /** 高爆：命中产生爆炸，射速下降。 */
    HIGH_EXPLOSIVE("he", "高爆弹", "tacz:ammo_mod_he",
            1.00F, 0, 0.50F, 1.00F, true, false);

    private final String id;
    private final String displayName;
    /** 对应 TACZ 附件 id；{@code null} = 标准弹（不需要物品）。 */
    private final String taczId;

    /** 伤害倍率。 */
    public final float damageMultiplier;
    /**
     * 穿透修正。
     *
     * <p>{@code >0}：加 N；{@code 0}：不变；{@code -1}：归零（空尖打不穿）。</p>
     */
    public final int pierceModifier;
    /** 破甲倍率（越高越无视护甲）。 */
    public final float armorIgnoreMultiplier;
    /** 弹速倍率（影响提前量估算）。 */
    public final float speedMultiplier;
    /** 是否产生爆炸。 */
    public final boolean explosive;
    /** 是否点燃目标。 */
    public final boolean incendiary;

    TurretAmmoType(String id, String displayName, String taczId,
                   float damageMultiplier, int pierceModifier, float armorIgnoreMultiplier,
                   float speedMultiplier, boolean explosive, boolean incendiary) {
        this.id = id;
        this.displayName = displayName;
        this.taczId = taczId;
        this.damageMultiplier = damageMultiplier;
        this.pierceModifier = pierceModifier;
        this.armorIgnoreMultiplier = armorIgnoreMultiplier;
        this.speedMultiplier = speedMultiplier;
        this.explosive = explosive;
        this.incendiary = incendiary;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getTaczId() {
        return taczId;
    }

    /** 是否需要物品承载（标准弹不需要）。 */
    public boolean isItemBacked() {
        return taczId != null;
    }

    /**
     * 这把武器能不能用这个弹种。
     *
     * <h3>作者指定的兼容矩阵（2026-12-06 扩充）</h3>
     * <table border="1">
     *   <tr><th>武器</th><th>标准</th><th>FMJ</th><th>HP</th><th>燃烧</th><th>高爆</th></tr>
     *   <tr><td>加特林 / 普通枪</td><td>✓</td><td>✓</td><td>✓</td><td>✓</td><td>—</td></tr>
     *   <tr><td>大威力枪</td><td>✓</td><td>✓</td><td>✓</td><td>✓</td><td>✓</td></tr>
     *   <tr><td><b>盖特地狱火（内置机炮）</b></td><td>✓</td><td><b>✓</b></td><td><b>✓</b></td><td><b>✓</b></td><td>—</td></tr>
     *   <tr><td>火箭筒 / 火焰喷射器</td><td>✓</td><td>—</td><td>—</td><td>—</td><td>—</td></tr>
     * </table>
     *
     * <p>地狱火走的是 {@link TurretWeaponId#GATLING} 口径，
     * 所以只要 GATLING 放行就自动生效 —— 它和加特林共用同一条判定，
     * 不需要为它单独写特例。</p>
     */
    public boolean isAllowedFor(TurretWeaponId weapon) {
        if (this == STANDARD) {
            return true;
        }
        // 火箭筒 / 火焰喷射器本身已有专属机制，不吃弹种改造
        if (weapon == TurretWeaponId.FLAME || weapon == TurretWeaponId.ROCKET) {
            return false;
        }
        // 高爆弹仅大威力枪可用（TACZ 里 ammo_mod_he 也是给大口径的）
        if (this == HIGH_EXPLOSIVE) {
            return weapon == TurretWeaponId.HEAVY;
        }
        return true;
    }

    /**
     * 从 TACZ 附件物品栈识别弹种。
     *
     * <p>用 {@code IAttachment.getAttachmentId()} 读，而不是比对物品注册名：
     * 这样任何枪包只要复用了这四个附件 id 也能被识别。</p>
     *
     * @return 识别不出则返回 {@link #STANDARD}
     */
    public static TurretAmmoType fromStack(ItemStack stack) {
        if (stack.isEmpty()) {
            return STANDARD;
        }
        try {
            com.tacz.guns.api.item.IAttachment att =
                    com.tacz.guns.api.item.IAttachment.getIAttachmentOrNull(stack);
            if (att == null) {
                return STANDARD;
            }
            ResourceLocation id = att.getAttachmentId(stack);
            if (id == null) {
                return STANDARD;
            }
            String s = id.toString();
            for (TurretAmmoType t : values()) {
                if (t.taczId != null && t.taczId.equals(s)) {
                    return t;
                }
            }
        } catch (Throwable ignored) {
            // TACZ 未加载 / API 变更：当作标准弹，不影响开火
        }
        return STANDARD;
    }

    public static TurretAmmoType byId(String id) {
        for (TurretAmmoType t : values()) {
            if (t.id.equals(id)) {
                return t;
            }
        }
        return STANDARD;
    }
}
