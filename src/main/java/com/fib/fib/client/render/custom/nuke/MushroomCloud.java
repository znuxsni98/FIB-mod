package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import com.fib.fib.init.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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
 * 蘑菇云生成器。
 *
 * <h2>旧实现为什么长不出蘑菇</h2>
 * <p>它照抄了 HBM 的「靠初速度塑形」，但忽略了一个关键差别：
 * <b>HBM 的云只有 4 秒、整体尺度不到 10 格</b>，粒子靠初速完全够用；
 * 而这里把尺度放大到了近百格</p>
 * <ul>
 *   <li>烟柱粒子的初速 {@code vy = 0.5~1.5}，摩擦 {@code 0.90}、重力 {@code 0.004}；</li>
 *   <li>MC 的粒子是「每 tick {@code v = (v - g) * f}」的指数衰减，</li>
 *   <li>于是位移上界只有 {@code v₀/(1-f) ≈ 1.5/0.1 = 15} 格 —— 还要再扣掉重力项；</li>
 *   <li>可云盖被摆在 {@code c.y + STEM_HEIGHT*0.92 ≈ c.y + 83} 格。</li>
 * </ul>
 * <p><b>烟柱只能升到 15 格，云盖却在 83 格</b>，中间 68 格完全是空的。
 * 截图上「稀稀拉拉几团灰斑悬在天上、底下什么也没有」就是这件事的表现。</p>
 *
 * <h2>现在的做法：位置驱动，速度只做辅助</h2>
 * <ol>
 *   <li><b>柱顶随时间上升</b>：{@code topY = COLUMN_TOP · (1 - e^(-age/τ))}，
 *       粒子直接<b>撒在柱体内部</b>（越往上越密），不再指望初速把它们送上去；</li>
 *   <li><b>云盖随柱顶张开</b>：柱顶够高时才开始放盖，半径
 *       {@code capR ∝ 柱顶进度}，于是「先立柱、后翻盖」；</li>
 *   <li><b>厚度公式保留 HBM 那一条</b>：{@code (0.75 - r²)} 让盖中心厚、边缘薄，
 *       这是「像蘑菇」的核心；</li>
 *   <li><b>摩擦改为 0.975/0.97</b>：让上升粒子能飘几十格而不是十几格。</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MushroomCloud {

    /** 持续补发时长（tick）。900 tick = 45 s。 */
    private static final int EMIT_TICKS = 900;
    /** 停止补发后的残留时长。 */
    private static final int TAIL_TICKS = 300;

    /** 烟柱最终高度（格）。 */
    private static final double COLUMN_TOP = 96.0D;
    /** 云盖最终半径（格）。 */
    private static final double CAP_RADIUS = 62.0D;
    /** 烟柱半径（格）。 */
    private static final double COLUMN_RADIUS = 11.0D;
    /** 地面尘盘半径（格）。 */
    private static final double GROUND_RADIUS = 34.0D;

    /** 柱顶上升的时间常数（tick）。越小升得越快。 */
    private static final double RISE_TAU = 95.0D;
    /** 云盖在柱顶达到这个比例后开始形成。 */
    private static final double CAP_START = 0.45D;

    /** 每 tick 粒子预算（保护低配机器）。 */
    private static final int PARTICLES_PER_TICK = 30;

    private static final List<Instance> ACTIVE = new ArrayList<>();

    private MushroomCloud() {
    }

    private static final class Instance {
        final Vec3 center;
        int age;
        final RandomSource random = RandomSource.create();
        int budget = PARTICLES_PER_TICK;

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

        // 先复制快照再遍历：emit 期间不会再增删 ACTIVE，
        // 但统一写法可以避免以后有人顺手加东西踩到 ConcurrentModificationException
        for (Instance inst : new ArrayList<>(ACTIVE)) {
            inst.age++;
            if (inst.age > EMIT_TICKS + TAIL_TICKS) {
                ACTIVE.remove(inst);
                continue;
            }
            if (inst.center.distanceToSqr(playerPos) > 640.0D * 640.0D) {
                continue;
            }
            emit(level, inst);
        }
    }

    private static void emit(ClientLevel level, Instance inst) {
        inst.budget = PARTICLES_PER_TICK;
        int age = inst.age;

        // 发射强度：前 12% 快速拉升，之后缓慢衰减到 35%
        float ramp = Mth.clamp(age / (EMIT_TICKS * 0.12F), 0.0F, 1.0F);
        float decay = age < EMIT_TICKS
                ? 1.0F - 0.65F * (age / (float) EMIT_TICKS)
                : 0.0F;
        if (decay <= 0.0F) {
            return;
        }
        float power = ramp * decay;

        // 柱顶当前高度：指数上升，前快后慢
        double topY = COLUMN_TOP * (1.0D - Math.exp(-age / RISE_TAU));

        stem(level, inst, power, topY);
        ground(level, inst, power);
        cap(level, inst, power, topY, age);
    }

    /**
     * 烟柱：直接沿柱体高度撒粒子。
     *
     * <p>{@code t = rand^0.55} 让分布偏向顶部（幂小于 1 时上端更密），
     * 于是柱子看起来是「越往上越蓬」，而不是一根均匀的管子。</p>
     */
    private static void stem(ClientLevel level, Instance inst, float power, double topY) {
        if (topY < 1.0D) {
            return;
        }
        Vec3 c = inst.center;
        RandomSource rnd = inst.random;
        int count = Math.max(1, Math.round(5.0F * power));

        for (int i = 0; i < count && inst.budget > 0; i++) {
            inst.budget--;

            double t = Math.pow(rnd.nextDouble(), 0.55D);
            double py = c.y + 1.0D + t * topY;

            // 柱体半径：底部窄、顶部略宽
            double rr = COLUMN_RADIUS * (0.42D + 0.58D * t) * Math.sqrt(rnd.nextDouble());
            double ang = rnd.nextDouble() * Math.PI * 2.0D;

            double px = c.x + Math.cos(ang) * rr;
            double pz = c.z + Math.sin(ang) * rr;

            // vy > 0.6 走「烟柱」分支：大尺寸 + 长寿命 + 高摩擦
            double vy = 0.65D + rnd.nextDouble() * 0.55D;
            double vx = Math.cos(ang) * 0.06D;
            double vz = Math.sin(ang) * 0.06D;

            spawn(level, px, py, pz, vx, vy, vz);
        }
    }

    /** 地面尘盘：贴地水平四散。 */
    private static void ground(ClientLevel level, Instance inst, float power) {
        Vec3 c = inst.center;
        RandomSource rnd = inst.random;
        int count = Math.max(1, Math.round(4.0F * power));

        for (int i = 0; i < count && inst.budget > 0; i++) {
            inst.budget--;

            // 面积均匀的圆盘取样
            double r = Math.sqrt(rnd.nextDouble()) * GROUND_RADIUS;
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            double px = c.x + Math.cos(ang) * r;
            double pz = c.z + Math.sin(ang) * r;
            double py = c.y + 0.4D + rnd.nextDouble() * 1.2D;

            // |vy| 很小 → 走「地面」分支：中等尺寸、低摩擦、水平铺开
            double speed = 0.35D + rnd.nextDouble() * 0.45D;
            double vx = Math.cos(ang) * speed;
            double vz = Math.sin(ang) * speed;
            double vy = 0.0D;

            spawn(level, px, py, pz, vx, vy, vz);
        }
    }

    /**
     * 云盖：柱顶够高后开始张开。
     *
     * <p>厚度用 HBM 的 {@code (0.75 - r²)}：中心厚、边缘薄，形成伞盖剖面。
     * 这是「像蘑菇」的关键——纯靠摆放圆形是摆不出弧顶的。</p>
     */
    private static void cap(ClientLevel level, Instance inst, float power,
                            double topY, int age) {
        double progress = topY / COLUMN_TOP;
        if (progress < CAP_START) {
            return;
        }
        // 盖子从 CAP_START 开始长，到 1.0 时长满
        double grow = Mth.clamp((progress - CAP_START) / (1.0D - CAP_START), 0.0D, 1.0D);
        double capR = CAP_RADIUS * (0.35D + 0.65D * grow);

        Vec3 c = inst.center;
        RandomSource rnd = inst.random;
        int count = Math.max(1, Math.round(13.0F * power * (float) grow));

        for (int i = 0; i < count && inst.budget > 0; i++) {
            inst.budget--;

            // 面积均匀的圆盘取样，r 归一化到 0..1
            double r = Math.sqrt(rnd.nextDouble());
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            double r2 = r * r;

            double px = c.x + Math.cos(ang) * r * capR;
            double pz = c.z + Math.sin(ang) * r * capR;

            // HBM 的厚度公式：中心厚、边缘薄
            double thick = (rnd.nextDouble() * 3.0D - 1.5D) * (0.75D - r2) * 0.5D;
            double py = c.y + topY + thick * 9.0D + 2.0D;

            // 0.15 < vy <= 0.6 → 走「云盖」分支：最大尺寸
            double vy = 0.18D + (1.0D - r2) * 0.22D + rnd.nextDouble() * 0.10D;
            // 向外扩张，边缘更快（伞盖继续翻滚变宽）
            double outward = 0.16D + 0.30D * r;
            double vx = Math.cos(ang) * outward;
            double vz = Math.sin(ang) * outward;

            spawn(level, px, py, pz, vx, vy, vz);
        }
    }

    private static void spawn(ClientLevel level, double x, double y, double z,
                              double vx, double vy, double vz) {
        level.addParticle(ModParticles.NUKE_SMOKE.get(), x, y, z, vx, vy, vz);
    }
}
