package com.fib.fib.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * 核爆烟雾粒子。
 *
 * <h2>参数只能靠速度向量传递</h2>
 * <p>MC 的 {@code ClientboundLevelParticlesPacket} 只带 6 个 double（xyz + vxyz），
 * 而一个粒子需要「位置 / 初速 / 尺寸 / 寿命 / 冷热」。于是约定把<b>速度</b>
 * 当成分类信号，{@link Provider} 再按 {@code vy} 反推尺寸与寿命：</p>
 * <table border="1">
 *   <caption>vy → 类别</caption>
 *   <tr><th>vy</th><th>类别</th><th>尺寸</th><th>寿命</th><th>摩擦</th></tr>
 *   <tr><td>&gt; 0.60</td><td>烟柱</td><td>最大</td><td>长</td><td>0.975</td></tr>
 *   <tr><td>0.15 ~ 0.60</td><td>云盖</td><td>大</td><td>长</td><td>0.975</td></tr>
 *   <tr><td>|vy| ≤ 0.05</td><td>地面尘盘</td><td>中</td><td>中</td><td>0.94</td></tr>
 *   <tr><td>&lt; 0</td><td>下落碎屑</td><td>小</td><td>短</td><td>0.90</td></tr>
 * </table>
 * <p>调用方（{@code MushroomCloud}）必须遵守这套约定，否则尺寸会对不上。</p>
 *
 * <h2>摩擦为什么是 0.975 而不是 HBM 的 0.90</h2>
 * <p>MC 每 tick 做 {@code v = (v - g) · f}，位移上界约 {@code v₀/(1-f)}。
 * HBM 的云只有几格尺度，{@code 0.90} 足够；而我们的烟柱要立到 96 格，
 * 用 0.90 时粒子飞不出 15 格就停了。{@code 0.975} 对应约 40 格的自然上升高度，
 * 与「位置驱动」的撒点配合起来正好有延续感。</p>
 */
public class NukeSmokeParticle extends TextureSheetParticle {

    private final SpriteSet sprites;

    /** 摩擦（区分不同运动类型）。 */
    private final float friction;

    /** 单颗最大不透明度。 */
    private final float maxAlpha;

    /** 「炽热」粒子：起手橙红，冷却到灰。 */
    private final boolean hot;

    private final float fromR, fromG, fromB;
    private final float toR, toG, toB;

    protected NukeSmokeParticle(ClientLevel level, double x, double y, double z,
                                double vx, double vy, double vz,
                                SpriteSet sprites, float size, int life, boolean hot,
                                float friction, float maxAlpha) {
        super(level, x, y, z, 0.0D, 0.0D, 0.0D);
        this.sprites = sprites;

        this.lifetime = life;
        this.quadSize = size;
        this.hot = hot;

        this.xd = vx;
        this.yd = vy;
        this.zd = vz;

        this.friction = friction;
        this.gravity = 0.004F;

        this.hasPhysics = false;
        this.roll = this.random.nextFloat() * 6.2831855F;

        if (hot) {
            // 炽热：亮黄 → 暖棕
            this.fromR = 1.00F; this.fromG = 0.93F; this.fromB = 0.68F;
            this.toR = 0.42F;   this.toG = 0.30F;   this.toB = 0.21F;
        } else {
            // 常温：暖灰 → 冷灰（不要纯灰，纯灰会显得很"塑料"）
            this.fromR = 0.80F; this.fromG = 0.76F; this.fromB = 0.70F;
            this.toR = 0.33F;   this.toG = 0.30F;   this.toB = 0.27F;
        }
        this.maxAlpha = maxAlpha;

        this.setColor(fromR, fromG, fromB);
        this.alpha = 0.0F;
        this.setSprite(this.sprites.get(this.random));
    }

    @Override
    public void tick() {
        super.tick();
        if (this.removed) {
            return;
        }

        float t = (float) this.age / this.lifetime;

        // 尺寸：极缓慢地鼓起来（HBM 是不膨胀的，但那样近看太"硬"）
        this.quadSize *= 1.0022F;

        // 颜色：炽热 → 冷却
        float c = Mth.clamp(t * 1.6F, 0.0F, 1.0F);
        this.setColor(
                Mth.lerp(c, this.fromR, this.toR),
                Mth.lerp(c, this.fromG, this.toG),
                Mth.lerp(c, this.fromB, this.toB));

        // 缓慢自转，让静态贴图看起来在翻滚
        this.oRoll = this.roll;
        this.roll += 0.010F * (this.random.nextFloat() * 0.4F + 0.8F);

        // 透明度：前 8% 淡入，后 40% 淡出，中间保持
        float a;
        if (t < 0.08F) {
            a = t / 0.08F;
        } else if (t > 0.60F) {
            a = 1.0F - (t - 0.60F) / 0.40F;
        } else {
            a = 1.0F;
        }
        this.alpha = Mth.clamp(a, 0.0F, 1.0F) * this.maxAlpha;
    }

    /**
     * 半透明混合 + 不写深度。
     *
     * <p>HBM 用 {@code glDepthMask(false)} 让所有粒子直接叠加而不互相遮挡，
     * 这是形成连续体积感的关键——粒子之间不会出现"前后遮挡"的硬边界。</p>
     */
    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        // 炽热粒子自发光；冷烟也要足够亮，否则夜里整团看不见
        return this.hot ? 0xF000F0 : 0xC000C0;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {

        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        /**
         * 按 {@code vy} 反推类别，与 {@code MushroomCloud} 的发射约定一一对应。
         */
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);

            float size;
            int life;
            boolean hot;
            float friction;
            float maxAlpha;

            if (vy > 0.60D) {
                // ---------- 烟柱：最大最久，缓慢上升 ----------
                size = 3.4F + (float) Math.min(1.2D, speed * 0.6D);
                life = 130 + (int) (speed * 22.0D);
                hot = true;
                friction = 0.975F;
                maxAlpha = 0.72F;
            } else if (vy > 0.15D) {
                // ---------- 云盖：大而蓬松，伞盖主体 ----------
                size = 3.7F + (float) Math.min(1.4D, speed * 0.8D);
                life = 150 + (int) (speed * 18.0D);
                hot = vy > 0.34D && Math.random() < 0.5D;
                friction = 0.975F;
                maxAlpha = 0.66F;
            } else if (Math.abs(vy) <= 0.05D) {
                // ---------- 地面尘盘：贴地铺开 ----------
                size = 2.9F + (float) Math.min(1.0D, speed * 0.7D);
                life = 110 + (int) (speed * 40.0D);
                hot = false;
                friction = 0.940F;
                maxAlpha = 0.58F;
            } else {
                // ---------- 下落碎屑 ----------
                size = 2.2F + (float) Math.min(0.8D, speed * 0.8D);
                life = 80;
                hot = false;
                friction = 0.900F;
                maxAlpha = 0.50F;
            }

            return new NukeSmokeParticle(level, x, y, z, vx, vy, vz,
                    this.sprites, size, life, hot, friction, maxAlpha);
        }
    }
}
