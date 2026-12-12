package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.RawAnimation;

/**
 * 简易炮塔（模块化炮塔）。
 *
 * <h2>架构变更（2026-12-07）</h2>
 * <p>作者要求：「改成简易炮塔、防空炮共用同个库，而不是现在的防空炮继承简易炮塔；
 * 库里有火控代码、GUI 代码、共用代码等；为后续的防御体系做准备」。</p>
 *
 * <p>于是拆成三层：</p>
 * <pre>
 *   AbstractTurretEntity      ← 共用库：火控 / 弹药 / 热量 / 能源 / 网络 / 存档 / 交互
 *         ├── ModularTurretEntity   ← 简易炮塔（本类）：多武器槽 + 专属动画
 *         └── HellfireTurretEntity  ← 防空炮：双加特林 + 导弹巢 + 三阶段转速
 * </pre>
 *
 * <h3>为什么要拆</h3>
 * <p>旧结构是 {@code HellfireTurretEntity extends ModularTurretEntity} ——
 * 防空炮<b>继承</b>简易炮塔，意味着：</p>
 * <ul>
 *   <li>简易炮塔的任何改动都会影响防空炮（改了武器槽逻辑，防空炮跟着变）；</li>
 *   <li>防空炮为了绕开父类不合适的实现，覆写了 <b>42 个方法</b>，
 *       等于把继承链当补丁用；</li>
 *   <li>后续要加第三种防御塔（如激光塔）时，只能继续往这条链上堆。</li>
 * </ul>
 *
 * <h3>本类保留什么</h3>
 * <p>只保留「简易炮塔特有」的行为：</p>
 * <ul>
 *   <li>模块槽（散热 / 稳定器 / 智能芯片 / 装甲板）；</li>
 *   <li>GeckoLib 动画：加特林转管、大威力枪单发后坐；</li>
 *   <li>瞬时命中模型（{@code TurretBallistics.fire}，在基类 {@code tryFire} 里）。</li>
 * </ul>
 * <p>其余全部继承自 {@link AbstractTurretEntity}。</p>
 */
public class ModularTurretEntity extends AbstractTurretEntity implements GeoEntity {

    public ModularTurretEntity(EntityType<? extends ModularTurretEntity> type, Level level) {
        super(type, level);
    }

    public ModularTurretEntity(Level level, BlockPos pos, float baseYaw) {
        super(ModEntities.MODULAR_TURRET.get(), level, pos, baseYaw);
    }

    // ==================================================================
    // 型号档案
    // ==================================================================

    /**
     * 是否启用模块槽。
     *
     * <p>简易炮塔有模块槽；防空炮没有（性能由自身档案决定），
     * 所以那边覆写为 {@code false}。</p>
     */
    @Override
    public boolean isModuleSlotEnabled() {
        return true;
    }

    // ==================================================================
    // GeckoLib 动画（简易炮塔专属）
    // ==================================================================

    /**
     * 加特林转管动画：<b>只在攻击时循环播放</b>（作者要求）。
     *
     * <p>{@code thenLoop} 表示循环，攻击一停就 {@code STOP}，转管自然停住。</p>
     */
    private static final RawAnimation SPIN_ANIM =
            RawAnimation.begin().thenLoop("加特林-旋转");

    /**
     * 大威力枪：单发后坐动画，<b>播完才能打第二发</b>（作者要求）。
     *
     * <p>{@code thenPlay} 不循环；配合 {@link #HEAVY_ANIM_TICKS} 的开火门控，
     * 保证一个动画周期内只会响一枪。</p>
     */
    private static final RawAnimation HEAVY_ANIM =
            RawAnimation.begin().thenPlay("大威力枪");

    /**
     * 「大威力枪」动画时长（tick）。
     *
     * <p>动画文件 {@code animation_length = 0.56} 秒 → 11.2 tick，取整 12。
     * <b>改动画长度时这里必须同步改</b>，否则门控与观感会对不上。</p>
     */
    private static final int HEAVY_ANIM_TICKS = 12;

    /** 最近一次播放大威力枪动画的游戏刻。 */
    private int heavyAnimStartTick = -1000;

    /**
     * 大威力枪是否还在播动画（用于开火门控）。
     *
     * <p>覆写基类钩子。防空炮不覆写，永远返回 {@code false}。</p>
     */
    @Override
    protected boolean heavyAnimBusy() {
        return getWeaponId() == TurretWeaponId.HEAVY
                && this.tickCount - this.heavyAnimStartTick < HEAVY_ANIM_TICKS;
    }

    /**
     * 把「大威力枪」控制器强制回到第 0 帧。
     *
     * <p>{@code AnimatableManager#getAnimationControllers()} 返回的是原始类型 map
     * （泛型被擦除成 {@code AnimationController<GeoAnimatable>}），所以这里做一次
     * 受抑制的强转。取不到控制器时静默跳过 —— 门控本身由
     * {@link #heavyAnimBusy()} 保证，动画只是表现层。</p>
     */
    @Override
    @SuppressWarnings("unchecked")
    protected void forcePlayHeavy() {
        try {
            var manager = getAnimatableInstanceCache().getManagerForId(this.getId());
            if (manager == null) {
                return;
            }
            Object raw = manager.getAnimationControllers().get("heavy");
            if (raw instanceof AnimationController<?> controller) {
                ((AnimationController<AbstractTurretEntity>) controller).forceAnimationReset();
            }
        } catch (Throwable ignored) {
            // 动画重置失败不影响开火逻辑
        }
    }

    /**
     * 记录「大威力枪刚开火」，供 {@link #heavyAnimBusy()} 门控使用。
     *
     * <p>基类的 {@code tryFire} 在打出大威力枪时调用本方法。</p>
     */
    @Override
    protected void noteHeavyAnimStarted() {
        this.heavyAnimStartTick = this.tickCount;
    }

    // ==================================================================
    // 动画控制器
    // ==================================================================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 加特林：攻击时循环
        controllers.add(new AnimationController<>(this, "spin", 0, state -> {
            if (getState() == TurretState.ENGAGE && getWeaponId() == TurretWeaponId.GATLING) {
                return state.setAndContinue(SPIN_ANIM);
            }
            return software.bernie.geckolib.core.object.PlayState.STOP;
        }));

        // 大威力枪：每发重播一次单发动画
        controllers.add(new AnimationController<>(this, "heavy", 0, state -> {
            if (getState() == TurretState.ENGAGE && getWeaponId() == TurretWeaponId.HEAVY) {
                return state.setAndContinue(HEAVY_ANIM);
            }
            return software.bernie.geckolib.core.object.PlayState.STOP;
        }));
    }
}
