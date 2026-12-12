package com.fib.fib.miscellaneous.turret;

import net.minecraft.util.Mth;

/**
 * 炮塔的五种武器。
 *
 * <p>每个枚举值携带：</p>
 * <ul>
 *   <li>{@code mountBone} —— geo 里该武器分支的根骨骼名（方案 A 的显隐开关）</li>
 *   <li>探测参数（近感圈 / 远视锥 / 有效射程 / 最小射程）</li>
 *   <li>俯仰限位 —— 由作者按「模型不重叠」实测给出，见 {@link #pitchMin} / {@link #pitchMax}</li>
 *   <li>数据表 id —— {@code data/fib_mod/turret/weapons/<id>.json}</li>
 * </ul>
 *
 * <h2>俯仰角符号约定</h2>
 * <p>这里用 <b>MC 的 pitch 语义</b>：正数表示向下看。</p>
 * <p>作者给的数值是「第一位数是俯视，第二位是仰视」，所以：</p>
 * <pre>
 *   加特林 -45~34  →  pitch ∈ [-34, +45]
 * </pre>
 * <p>即 {@code pitchMin = -仰视角}、{@code pitchMax = 俯视角}。</p>
 */
public enum TurretWeaponId {

    /** 加特林：射速高、散布大、俯仰范围大。弹药 = TACZ 308（对应 minigun）。 */
    GATLING("gatling", "mt_gatling",
            20, 48, 30, 40, 0,
            34.0F, 45.0F,
            "tacz:minigun", "tacz:308"),

    /** 火箭筒：射程最远之一，有最小射程（太近打不到）。弹药 = TACZ 火箭弹。 */
    ROCKET("rocket", "mt_rocket",
            20, 64, 18, 56, 8,
            42.5F, 42.5F,
            "tacz:rpg7", "tacz:rpg_rocket"),

    /** 大威力枪：射程最远、视锥最窄、单发伤害最高。弹药 = TACZ .50 BMG（对应 m107）。 */
    HEAVY("heavy", "mt_heavy",
            20, 80, 12, 72, 0,
            42.5F, 55.0F,
            "tacz:m107", "tacz:50bmg"),

    /** 普通枪：最均衡，默认武器。弹药 = TACZ 5.56（对应 m4a1）。 */
    RIFLE("rifle", "mt_rifle",
            20, 56, 35, 48, 0,
            42.5F, 57.5F,
            "tacz:m4a1", "tacz:556x45"),

    /**
     * 火焰喷射器：射程极短、视锥宽，不需要精准瞄准。
     *
     * <p>TACZ 没有真正的喷火枪，这里借 <b>AA-12 霰弹枪</b>（{@code tacz:12g}）当弹药来源：
     * 射速高、近距离、弹丸多，观感上最接近。伤害仍由本模组手写数值控制，
     * 再额外附加点燃。</p>
     */
    FLAME("flame", "mt_flame",
            20, 16, 30, 12, 0,
            32.5F, 52.5F,
            "tacz:aa12", "tacz:12g");

    /** 数据表文件名（不含 .json）。 */
    private final String id;
    /** geo 中的分支根骨骼名。 */
    private final String mountBone;

    /** 对应的 TACZ 枪械 id（仅用于查弹药与参数，不会真的生成 TACZ 枪）。 */
    private final String taczGunId;
    /** 该武器吃的 TACZ 弹药 id（{@code null} = 不吃 TACZ 弹药）。 */
    private final String taczAmmoId;

    /** 近感圈半径（全向）。 */
    public final double detectRadius;
    /** 远视锥半径。 */
    public final double sectorRadius;
    /** 远视锥半角（度）。 */
    public final double sectorHalfAngleDeg;
    /** 有效杀伤射程：超过它只跟踪不开火。 */
    public final double damageRange;
    /** 最小射程：小于它打不到（火箭筒这类）。 */
    public final double minRange;

    /** 俯仰下限（pitch，负=仰视）。 */
    public final float pitchMin;
    /** 俯仰上限（pitch，正=俯视）。 */
    public final float pitchMax;

    TurretWeaponId(String id, String mountBone,
                   double detectRadius, double sectorRadius, double sectorHalfAngleDeg,
                   double damageRange, double minRange,
                   float upDeg, float downDeg,
                   String taczGunId, String taczAmmoId) {
        this.id = id;
        this.mountBone = mountBone;
        this.taczGunId = taczGunId;
        this.taczAmmoId = taczAmmoId;
        this.detectRadius = detectRadius;
        this.sectorRadius = sectorRadius;
        this.sectorHalfAngleDeg = sectorHalfAngleDeg;
        this.damageRange = damageRange;
        this.minRange = minRange;
        // 作者给的是「俯视 / 仰视」两个正值，转成 MC 的 pitch 区间
        this.pitchMin = -upDeg;
        this.pitchMax = downDeg;
    }

    public String getId() {
        return id;
    }

    public String getMountBone() {
        return mountBone;
    }

    /** 对应的 TACZ 枪械 id（用于查弹药与弹道参数）。 */
    public String getTaczGunId() {
        return taczGunId;
    }

    /**
     * 本武器吃的 TACZ 弹药 id。
     *
     * <h3>优先级：配置文件 &gt; 枚举默认值</h3>
     * <p>作者要求「各种炮对应的子弹 id 放在配置文件中」—— 换枪包时
     * 只需改 {@code config/fib_mod-turret.toml} 的 {@code [ammo]} 段，
     * 不用重新编译模组。</p>
     *
     * <p>枚举里的 {@link #taczAmmoId} 现在是<b>兜底默认值</b>：
     * 配置读取失败（未加载 / 出错）时回落到它，保证永远有一个可用值。</p>
     *
     * <p><b>注意</b>：改配置后需要重启游戏 —— 运行期热改会让
     * 已经装填在炮塔里的弹药突然「口径不匹配」。</p>
     *
     * @return {@code null} 表示不吃 TACZ 弹药（纯手写数值）
     */
    public net.minecraft.resources.ResourceLocation getTaczAmmoId() {
        // 配置优先；拿不到时用枚举里的默认字符串
        String id;
        try {
            id = TurretConfig.ammoIdString(this);
        } catch (Throwable ignored) {
            id = this.taczAmmoId;
        }
        if (id == null || id.isBlank()) {
            id = this.taczAmmoId;
        }
        return id == null ? null : new net.minecraft.resources.ResourceLocation(id);
    }

    /** 弹药显示名（给 tooltip / 调试指令用），跟随配置。 */
    public String getAmmoHint() {
        net.minecraft.resources.ResourceLocation id = getTaczAmmoId();
        return id == null ? "—" : id.toString();
    }

    /** 把任意 pitch 夹到本武器的机械限位内。 */
    public float clampPitch(float pitch) {
        return Mth.clamp(pitch, pitchMin, pitchMax);
    }

    // ------------------------------------------------------------------
    // 枪口插地判定
    // ------------------------------------------------------------------

    /**
     * 俯仰轴到地面的高度（格）。
     *
     * <p>实测：{@code 炮塔} 骨骼 pivot Y = 18.875，模型底面 Y = 0，
     * 也就是 <b>1.180 格</b>。炮塔放在方块顶面时，俯仰轴离地就是这个数。</p>
     */
    public static final double PITCH_AXIS_HEIGHT = 18.875D / 16.0D;

    /** 俯仰轴到枪口的最远力臂（格），取所有武器里最长的（枪管 1.455 格）。 */
    public static final double MAX_MUZZLE_ARM = 1.455D;

    /**
     * 「枪口不插地」允许的最大俯视角（度）。
     *
     * <p>枪口绕 X 轴下俯 θ 后，相对俯仰轴下沉 {@code arm · sin θ}。
     * 要求它不超过轴到地面的高度：</p>
     * <pre>
     *   arm · sin θ ≤ H  →  θ ≤ asin(H / arm)
     * </pre>
     * <p>代入实测值 {@code H=1.180, arm=1.455}：{@code asin(0.8109) ≈ 54.2°}。</p>
     *
     * <h3>为什么要这道限制</h3>
     * <p>作者给的俯仰限位是「<b>模型各部件互不重叠</b>」的机械极限，
     * 没考虑离地高度。实测：大威力枪 55°、普通枪 57.5°、火焰器 52.5°
     * 都会让枪口下探到 1.19~1.23 格，超过离地的 1.18 格 → <b>枪管插进地面</b>。</p>
     * <p>所以真正的可用俯角是 {@code min(机械限位, 本值)}。</p>
     */
    public static final float MAX_DOWN_PITCH_NO_CLIP = 54.0F;

    /**
     * 实际生效的俯视上限 = 机械限位与「不插地」取小。
     *
     * <p>注意这是<b>全局</b>的几何约束：枪口力臂是共用炮塔外壳决定的，
     * 不随武器变化（各武器枪管长度差异已由 {@link #MAX_MUZZLE_ARM} 取最长值覆盖）。</p>
     */
    public float effectivePitchMax() {
        return Math.min(this.pitchMax, MAX_DOWN_PITCH_NO_CLIP);
    }

    /** 实际生效的俯仰夹取（含防插地）。 */
    public float clampPitchSafe(float pitch) {
        return Mth.clamp(pitch, this.pitchMin, effectivePitchMax());
    }

    /** 按 ordinal 安全取值，越界回落到普通枪。 */
    public static TurretWeaponId byOrdinal(int ordinal) {
        TurretWeaponId[] all = values();
        if (ordinal < 0 || ordinal >= all.length) {
            return RIFLE;
        }
        return all[ordinal];
    }

    /** 按 id 取值，找不到回落到普通枪。 */
    public static TurretWeaponId byId(String id) {
        for (TurretWeaponId w : values()) {
            if (w.id.equals(id)) {
                return w;
            }
        }
        return RIFLE;
    }
}
