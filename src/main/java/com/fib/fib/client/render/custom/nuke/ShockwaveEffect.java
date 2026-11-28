package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 冲击波。
 *
 * <p>核爆最直观的杀伤表现：一圈从爆心向外扩散的<b>白色气浪墙</b>，
 * 贴地推进、把地表尘土卷起来。</p>
 *
 * <p>扩散速度参照 {@code NukeExplosion.RADIUS_SHOCKWAVE_2}（约 192 格），
 * 在约 2.5 秒内扫过全程，之后留一圈扬尘缓慢消散。</p>
 *
 * <p>与 {@link MushroomCloud} 一样是纯客户端实现，服务端只触发一次 {@link #spawn}。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShockwaveEffect {

    /** 扩散总时长（tick）。192 格 / 48 tick ≈ 4 格每 tick。 */
    private static final int EXPAND_TICKS = 48;
    /** 扬尘残留时长。 */
    private static final int LINGER_TICKS = 80;

    /** 冲击波最大半径（格）。 */
    private static final double MAX_RADIUS = 192.0D;

    private static final List<Instance> ACTIVE = new ArrayList<>();

    private ShockwaveEffect() {
    }

    private static final class Instance {
        final Vec3 center;
        int age;
        final RandomSource random = RandomSource.create();

        Instance(Vec3 center) {
            this.center = center;
        }
    }

    public static void spawn(Vec3 center) {
        ACTIVE.add(new Instance(center));
    }

    public static void reset() {
        ACTIVE.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            reset();
            return;
        }
        if (ACTIVE.isEmpty()) {
            return;
        }

        Vec3 playerPos = mc.player == null ? Vec3.ZERO : mc.player.position();

        Iterator<Instance> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Instance inst = it.next();
            inst.age++;
            if (inst.age > EXPAND_TICKS + LINGER_TICKS) {
                it.remove();
                continue;
            }
            if (inst.center.distanceToSqr(playerPos) > 640.0D * 640.0D) {
                continue;
            }
            emit(level, inst);
        }
    }

    private static void emit(ClientLevel level, Instance inst) {
        RandomSource rnd = inst.random;
        Vec3 c = inst.center;

        if (inst.age <= EXPAND_TICKS) {
            // ---------- 扩散阶段 ----------
            float t = (float) inst.age / EXPAND_TICKS;
            // 前沿半径：先快后慢（真实冲击波在空气中是减速的）
            double front = MAX_RADIUS * (1.0D - Math.pow(1.0D - t, 2.2D));
            // 气浪墙的厚度随时间变宽
            double thickness = 2.0D + 8.0D * t;

            // 圆周上的采样点数随半径增长（保证密度恒定）
            int samples = (int) Mth.clamp(front * 1.2D, 24, 260);

            for (int i = 0; i < samples; i++) {
                double theta = Math.PI * 2.0D * i / samples;
                // 在厚度范围内随机取一点
                double r = front - rnd.nextDouble() * thickness;
                if (r <= 0.0D) {
                    continue;
                }
                double px = c.x + Math.cos(theta) * r;
                double pz = c.z + Math.sin(theta) * r;

                // 找这一列的贴地高度：从爆心高度往上找一点
                double py = findSurfaceY(level, px, c.y, pz);

                // 白色气浪：向外推 + 向上翻
                level.addParticle(ParticleTypes.CLOUD, px, py + 0.6D, pz,
                        Math.cos(theta) * 0.55D,
                        0.12D + rnd.nextDouble() * 0.18D,
                        Math.sin(theta) * 0.55D);

                // 每隔几个点加一条尘柱
                if (i % 3 == 0) {
                    level.addParticle(ParticleTypes.LARGE_SMOKE, px, py + 0.3D, pz,
                            Math.cos(theta) * 0.30D,
                            0.16D + rnd.nextDouble() * 0.22D,
                            Math.sin(theta) * 0.30D);
                }
                // 少量火星
                if (i % 11 == 0 && t < 0.5F) {
                    level.addParticle(ParticleTypes.FLAME, px, py + 1.0D, pz,
                            0.0D, 0.05D, 0.0D);
                }
            }
            return;
        }

        // ---------- 残留扬尘 ----------
        float lt = (float) (inst.age - EXPAND_TICKS) / LINGER_TICKS;
        int count = (int) (60 * (1.0F - lt)) + 6;
        for (int i = 0; i < count; i++) {
            double theta = rnd.nextDouble() * Math.PI * 2.0D;
            double r = MAX_RADIUS * (0.85D + rnd.nextDouble() * 0.15D);
            double px = c.x + Math.cos(theta) * r;
            double pz = c.z + Math.sin(theta) * r;
            double py = findSurfaceY(level, px, c.y, pz);
            level.addParticle(ParticleTypes.CLOUD, px, py + 1.5D, pz,
                    0.0D, 0.02D, 0.0D);
        }
    }

    /**
     * 找到某一列的地表高度。
     *
     * <p>从爆心高度 +8 往下扫，最多扫 32 格，找不到就用爆心高度。
     * 只用于粒子落点，精度要求不高。</p>
     */
    private static double findSurfaceY(ClientLevel level, double x, double baseY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(baseY) + 8;
        for (int y = startY; y > startY - 32; y--) {
            if (y <= level.getMinBuildHeight()) {
                break;
            }
            if (!level.getBlockState(new net.minecraft.core.BlockPos(bx, y, bz)).isAir()) {
                return y + 1.0D;
            }
        }
        return baseY;
    }
}
