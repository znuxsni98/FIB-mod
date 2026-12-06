package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * 煤球弹投射物。
 *
 * <h2>作者指定的数值</h2>
 * <table border="1">
 *   <tr><th>项</th><th>值</th><th>说明</th></tr>
 *   <tr><td>撞击伤害</td><td><b>6</b></td><td>直接命中的那个目标</td></tr>
 *   <tr><td>范围伤害</td><td><b>6</b></td><td>半径内其它目标</td></tr>
 *   <tr><td>爆炸半径</td><td><b>3 格</b></td><td>面积约为原来（1 格）的 9 倍</td></tr>
 *   <tr><td>视觉</td><td>一片烟雾</td><td>粒子数量按半径缩放</td></tr>
 * </table>
 *
 * <h2>为什么用「球形距离」而不是方块矩形</h2>
 * <p>用 {@code distanceTo} 做球形判定更自然，不会出现
 * 「正方形边缘卡人」的怪手感，也与炮塔火箭弹的
 * {@code TurretTracerEntity#detonate} 保持一致。</p>
 *
 * <h2>为什么范围伤害不伤自己</h2>
 * <p>{@link Level#explode} 会把半径内所有实体都算进去，包括投掷者。
 * 所以这里<b>不用官方 explode</b>，而是自己遍历实体并显式排除 owner ——
 * 与炮塔火箭弹（{@code TurretTracerEntity#detonate}）同一套做法。</p>
 *
 * <h2>为什么方块破坏也自己写</h2>
 * <p>煤球弹是「烟雾弹」定位，作者只要求烟雾与伤害，<b>没有要求拆方块</b>。
 * 所以这里完全不破坏方块，只做粒子与实体伤害。</p>
 */
public class CoalBallEntity extends ThrowableItemProjectile {

    /** 撞击伤害（作者指定 6）。 */
    public static final float IMPACT_DAMAGE = 6.0F;
    /**
     * 范围伤害。作者指定 <b>6</b>。
     *
     * <p>与撞击伤害同值 —— 煤球弹的定位是「打中一个、波及一圈」，
     * 边缘目标也吃满伤害，不靠距离衰减拉开差距（衰减仍保留，
     * 但最低保底 50%，见 {@code splashDamage()}）。</p>
     */
    public static final float SPLASH_DAMAGE = 6.0F;
    /**
     * 范围半径（格）。作者指定 <b>3</b>。
     *
     * <p>原来取 1.0（直径 2 格 = 2×2 一片）；作者后来改成 3 格半径，
     * 覆盖范围是原来的 9 倍 —— 煤球弹从「小范围」变成「一片一片」的
     * 面杀伤武器，更符合它作为炮塔弹药（而非手掷玩具）的定位。</p>
     *
     * <p><b>注意</b>：这是<b>范围</b>，不是伤害。范围伤害
     * {@link #SPLASH_DAMAGE} 仍是 3。</p>
     */
    public static final float SPLASH_RADIUS = 3.0F;

    /**
     * 飞行速度（格/tick）。
     *
     * <p>取 1.2 —— 与雪球同级（约 24 格/秒）。这个速度对炮塔来说偏慢，
     * 但煤球弹是"看得见的抛物线小球"，太快就失去观感了；
     * 而且它靠范围伤害，不靠精准命中。</p>
     */
    public static final double SHOOT_SPEED = 1.2D;

    /**
     * 设置发射者。
     *
     * <p>{@code Projectile#setOwner(Entity)} 是 public 方法，
     * 这里只是转一层同名包装，让调用方语义清楚：
     * <b>炮塔直接 new 出来的抛射物必须显式绑定 owner</b>，
     * 否则 {@code getOwner()} 为 null，范围伤害会把自己也算进目标。</p>
     */
    public void setOwner(Entity owner) {
        super.setOwner(owner);
    }

    public CoalBallEntity(EntityType<? extends CoalBallEntity> type, Level level) {
        super(type, level);
    }

    /**
     * 任意实体作为发射者（含炮塔）。
     *
     * <h3>⚠ 为什么不能直接用父类的 (EntityType, Entity, Level) 构造器</h3>
     * <p>{@code ThrowableItemProjectile} 的那条重载参数类型实际上要求
     * {@code LivingEntity}。炮塔继承 {@code Entity} 而<b>不是</b> LivingEntity，
     * 传进去编译不过（{@code Entity 无法转换为 LivingEntity}）。</p>
     *
     * <p>所以这里改用「先按坐标构造，再手动绑定 owner」的写法。
     * 效果等价：{@code getOwner()} 能正确返回发射者，
     * 范围伤害不会把自己算进目标。</p>
     */
    public CoalBallEntity(Level level, Entity shooter) {
        this(level, shooter.getX(), shooter.getEyeY() - 0.1D, shooter.getZ());
        this.setOwner(shooter);
    }

    public CoalBallEntity(Level level, double x, double y, double z) {
        super(ModEntities.COAL_BALL.get(), x, y, z, level);
    }

    /** 飞行与碎裂时用的贴图（煤球弹自己的图标）。 */
    @Override
    protected Item getDefaultItem() {
        return ModItems.COAL_BALL.get();
    }

    private ParticleOptions breakParticle() {
        ItemStack stack = getItemRaw();
        return stack.isEmpty()
                ? ParticleTypes.SMOKE
                : new ItemParticleOption(ParticleTypes.ITEM, stack);
    }

    /**
     * 客户端碎裂特效（原版投掷物约定：事件 id 3 = 撞击）。
     *
     * <p>除物品碎片外额外喷 <b>SMOKE</b>，形成一片烟雾 ——
     * 煤球打碎本来就该冒黑烟。</p>
     *
     * <p><b>粒子数量按半径缩放</b>：半径从 1 改到 3 之后，
     * 固定 8 个粒子会显得又稀又小、跟覆盖范围对不上。
     * 这里按 {@code 8 × 半径} 计算，半径 3 时是 24 个，
     * 扩散范围也同步放大到覆盖整个伤害圈。</p>
     */
    @Override
    public void handleEntityEvent(byte id) {
        if (id == 3) {
            ParticleOptions particle = breakParticle();
            // 数量随半径增长（旧半径 1 时是 8 个，与原来一致）
            int count = (int) Math.max(8, 8 * SPLASH_RADIUS);
            // 扩散幅度取半径的一半，让烟雾铺满伤害圈
            double spread = Math.max(0.4D, SPLASH_RADIUS * 0.5D);
            for (int i = 0; i < count; i++) {
                double dx = (this.random.nextDouble() - 0.5D) * spread;
                double dy = (this.random.nextDouble() - 0.5D) * spread * 0.6D;
                double dz = (this.random.nextDouble() - 0.5D) * spread;
                level().addParticle(particle, getX() + dx, getY() + dy, getZ() + dz,
                        0.0D, 0.0D, 0.0D);
                // 煤烟：更大、更慢
                level().addParticle(ParticleTypes.LARGE_SMOKE,
                        getX() + dx * 1.4D, getY() + dy * 1.4D, getZ() + dz * 1.4D,
                        0.0D, 0.02D, 0.0D);
            }
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        Entity target = result.getEntity();
        // 撞击伤害：直接打中谁就给谁 6 点
        target.hurt(damageSources().thrown(this, getOwner()), IMPACT_DAMAGE);
    }

    /**
     * 命中任何东西后的结算（方块或实体）。
     *
     * <p>顺序：先喷粒子 + 播音 → 再算范围伤害 → 最后 discard。
     * 范围伤害在 {@link #splashDamage()} 里显式排除投掷者。</p>
     */
    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!level().isClientSide) {
            // 粒子广播给周围客户端
            level().broadcastEntityEvent(this, (byte) 3);
            // 闷响：煤球砸开的低频声，而不是玻璃碎
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL,
                    0.35F, 1.8F);
            splashDamage();
            discard();
        }
    }

    /**
     * 范围伤害：半径 {@link #SPLASH_RADIUS} 内的所有生物，排除投掷者。
     *
     * <p>伤害按距离线性衰减，最小保留 50%，避免「边缘擦到只掉 0 点」。</p>
     */
    private void splashDamage() {
        AABB box = new AABB(this.position(), this.position())
                .inflate(SPLASH_RADIUS);
        Entity owner = getOwner();
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != owner)) {
            double d = e.position().distanceTo(this.position());
            if (d > SPLASH_RADIUS) {
                continue;
            }
            float falloff = (float) Math.max(0.5D, 1.0D - d / SPLASH_RADIUS * 0.5D);
            e.hurt(damageSources().thrown(this, owner), SPLASH_DAMAGE * falloff);
        }
    }
}
