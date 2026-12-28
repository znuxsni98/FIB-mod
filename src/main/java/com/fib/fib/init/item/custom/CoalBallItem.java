package com.fib.fib.init.item.custom;

import com.fib.fib.init.entity.custom.CoalBallEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 煤球弹（手持物品）。
 *
 * <h2>两个身份</h2>
 * <ol>
 *   <li><b>手掷投掷物</b>：右键扔出去，命中后 2×2 小片烟雾 + 范围伤害；</li>
 *   <li><b>TACZ 弹药</b>：实现 {@code IAmmo}，所以能放进 TACZ 的弹药盒与
 *       炮塔的弹药槽。</li>
 * </ol>
 *
 * <h2>为什么之前「放不进弹药盒 / 弹药槽」</h2>
 * <p>旧版本的类注释写着「本物品实现了 {@code IAmmo}」，
 * 但类声明只有 {@code extends Item} —— <b>从来没真正实现过</b>。
 * <ul>
 *   <li>TACZ 弹药盒靠 {@code IAmmo.getAmmoId()} 匹配内容物 → 拿不到 id，拒绝放入；</li>
 *   <li>炮塔的 {@code TurretItems.isAmmo()} 也调 {@code IAmmo.getIAmmoOrNull()}
 *       → 返回 null，判定失败。</li>
 * </ul>
 * <p>现在真正实现这个接口，两处就都通了。</p>
 *
 * <h2>{@code IAmmo} 需要的三个方法</h2>
 * <table border="1">
 *   <tr><th>方法</th><th>作用</th></tr>
 *   <tr><td>{@code getAmmoId(ItemStack)}</td><td>这发弹属于哪个口径，如 {@code tacz:12g}</td></tr>
 *   <tr><td>{@code setAmmoId(ItemStack, ResourceLocation)}</td><td>写入口径（弹药盒填装时用）</td></tr>
 *   <tr><td>{@code isAmmoOfGun(ItemStack, ItemStack)}</td><td>这发弹能不能给那把枪用</td></tr>
 * </table>
 *
 * <h2>口径选谁</h2>
 * <p>用 {@code tacz:12g}（12 号霰弹）—— 煤球弹是「一堆碎煤的散射」，
 * 弹道特性最接近霰弹；而且这个 id 在 TACZ 里必然存在，
 * 不会因为自定义 id 导致弹药盒认不出来。</p>
 */
public class CoalBallItem extends Item
        implements com.tacz.guns.api.item.IAmmo {

    /** 投掷初速度。比雪球略重（雪球是 1.5），飞得更实。 */
    public static final float SHOOT_POWER = 1.5F;

    /**
     * 本弹种对应的 TACZ 口径 id。
     *
     * <h3>为什么要给煤球弹注册独立的 TACZ 弹药类型</h3>
     * <p>作者反馈：「装煤球弹的弹药盒不应该显示煤球弹吗」。</p>
     *
     * <p>TACZ 弹药盒完全靠 {@code AmmoId} 字符串去
     * {@code CommonAmmoIndex} 里查名字来显示。之前为了让盒子能喂进加特林，
     * 我把口径写成了 {@code tacz:308} —— 盒子就老老实实显示成「308」。
     * 又试过 {@code tacz:12g}，结果显示「12」。两者都不对。</p>
     *
     * <p>正确解法：<b>注册一个真正的 TACZ 弹药类型</b>，配套两处数据文件：</p>
     * <ul>
     *   <li>{@code data/fib_mod/index/ammo/coal_ball.json} —— 定义名字与堆叠</li>
     *   <li>{@code assets/fib_mod/display/ammo/coal_ball_display.json} —— 定义外观</li>
     * </ul>
     * <p>这样弹药盒会按 index 里的 {@code name} 键显示「煤球弹」，
     * 既不是 308 也不是 12。</p>
     *
     * <h3>2026-12-07：改为从配置文件读取</h3>
     * <p>作者要求「各种炮对应的子弹 id 放在配置文件中」。
     * 现在默认值仍是 {@code fib_mod:coal_ball}，但可在
     * {@code config/fib_mod-turret.toml} 的 {@code [ammo].coal_ball} 改。</p>
     *
     * <p>注意这里从 {@code static final} 改成<b>方法</b> ——
     * 因为配置在类初始化之后才加载，静态常量会读到未初始化值。</p>
     */
    public static ResourceLocation ammoId() {
        String id;
        try {
            id = com.fib.fib.miscellaneous.turret.TurretConfig.coalBallAmmoIdString();
        } catch (Throwable e) {
            com.fib.fib.FIBMod.LOGGER.debug("Falling back to default coal ball ammo id: {}", e.getMessage());
            id = "fib_mod:coal_ball";
        }
        if (id == null || id.isBlank()) {
            id = "fib_mod:coal_ball";
        }
        return new ResourceLocation(id);
    }

    /**
     * 兼容旧调用的常量名。
     *
     * @deprecated 配置可能变化，请改用 {@link #ammoId()}。
     *             保留它只为不破坏已有引用点的编译。
     */
    @Deprecated
    public static final ResourceLocation AMMO_ID = new ResourceLocation("fib_mod", "coal_ball");

    /** NBT 键：记录单发弹药的口径（与 TACZ 的 AmmoId 字段对齐）。 */
    private static final String TAG_AMMO_ID = "AmmoId";

    public CoalBallItem(Properties properties) {
        super(properties);
    }

    // ==================================================================
    // IAmmo 实现
    // ==================================================================

    /**
     * 这发弹的口径。
     *
     * <p>优先读 NBT —— 弹药盒在填装时可能给单发写入不同的口径；
     * 没有 NBT 时回落到本物品的默认口径 {@link #AMMO_ID}。</p>
     */
    @Override
    public ResourceLocation getAmmoId(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_AMMO_ID)) {
            String s = tag.getString(TAG_AMMO_ID);
            if (!s.isEmpty()) {
                try {
                    return new ResourceLocation(s);
                } catch (Exception e) {
                    // NBT 被写坏时回落到默认，不让它变成空指针
                    com.fib.fib.FIBMod.LOGGER.debug("Invalid ammo id '{}' in CoalBallItem NBT: {}", s, e.getMessage());
                }
            }
        }
        return AMMO_ID;
    }

    /** 写入口径（TACZ 弹药盒填装时调用）。 */
    @Override
    public void setAmmoId(ItemStack stack, ResourceLocation ammoId) {
        stack.getOrCreateTag().putString(TAG_AMMO_ID,
                ammoId == null ? AMMO_ID.toString() : ammoId.toString());
    }

    /**
     * 这发弹能不能给指定枪械使用。
     *
     * <p>{@code gunStack} 是那把枪的 ItemStack。这里采用宽松策略：
     * <b>只要对方是 TACZ 的枪械就放行</b>，具体弹种匹配交给 TACZ 自己判断 ——
     * 硬性比对 id 会让「煤球弹塞进任何枪都无效」，
     * 这不符合它作为通用小口径弹的定位。</p>
     */
    @Override
    public boolean isAmmoOfGun(ItemStack ammoStack, ItemStack gunStack) {
        if (gunStack == null || gunStack.isEmpty()) {
            return false;
        }
        try {
            return com.tacz.guns.api.item.IGun.getIGunOrNull(gunStack) != null;
        } catch (Throwable e) {
            // TACZ 未加载 / API 变更：保守返回 false，不影响手掷功能
            com.fib.fib.FIBMod.LOGGER.debug("TACZ gun compatibility check failed for CoalBallItem: {}", e.getMessage());
            return false;
        }
    }

    // ==================================================================
    // 手掷
    // ==================================================================

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.5F,
                0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));

        // 实体只在服务端生成，客户端靠同步包还原（与 IceBallItem 同一约定）
        if (!level.isClientSide) {
            CoalBallEntity ball = new CoalBallEntity(level, player);
            ball.setItem(stack);
            ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F,
                    SHOOT_POWER, 1.0F);
            level.addFreshEntity(ball);
        }

        player.awardStat(Stats.ITEM_USED.get(this));
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
