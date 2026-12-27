package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import com.fib.fib.init.particle.ModParticles;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 核爆蘑菇云（重制版：程序化 3D 体积网格 + 顶点色实时热冷却着色 + 近景热浪火星粒子）。
 *
 * <p>相比旧版纯粒子方案，3D 体积渲染不受 MC 粒子视距（32~64 格）与粒子上限限制，
 * 在 500+ 格视距内也能清晰呈现完整的四阶段核爆演化：</p>
 * <ol>
 *   <li><b>火球闪爆（0~2s）</b>：爆心剧烈膨胀白炽→橙红等离子火球与地面炽热光晕；</li>
 *   <li><b>茎柱拔升 + 威尔逊冷凝环（1.2~9s）</b>：粗壮旋转抽吸烟柱直冲 108 格高空，
 *       沿途形成双层白色半透明威尔逊冷凝环向外急剧扩散；</li>
 *   <li><b>双层翻卷伞盖成型（3.5~38s）</b>：顶部翻卷出宽达 120 格的厚重湍流蘑菇穹顶，
 *       伞盖底缘与内环包裹着持续翻滚的炽热余烬火环，地面伴随基浪尘环滚涌；</li>
 *   <li><b>宏大滞留与自然消散（38~55s）</b>：余烬逐步冷却为炭灰冷烟，整体平滑淡出。</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MushroomCloud {

    /** 总生命周期（tick）：1100 tick = 55 秒。 */
    private static final int TOTAL_TICKS = 1100;
    /** 淡出起始时刻（tick）。 */
    private static final int FADE_START_TICK = 820;
    /** 最远渲染距离（格）。 */
    private static final double MAX_RENDER_DIST_SQR = 640.0D * 640.0D;

    /** 最终烟柱高度（格）。 */
    private static final float STEM_FINAL_HEIGHT = 104.0F;
    /** 最终伞盖半径（格）。 */
    private static final float CAP_FINAL_RADIUS = 58.0F;

    private static final List<Instance> ACTIVE = new ArrayList<>();

    private MushroomCloud() {
    }

    private static final class Instance {
        final Vec3 center;
        int age;
        final float seed;
        final RandomSource random = RandomSource.create();

        Instance(Vec3 center) {
            this.center = center;
            this.seed = (float) (Math.random() * 100.0D);
        }
    }

    public static void spawn(Vec3 center) {
        ACTIVE.add(new Instance(center));
    }

    public static void reset() {
        ACTIVE.clear();
    }

    // ==================== Tick：生命周期与近景辅助粒子 ====================

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            reset();
            return;
        }
        if (ACTIVE.isEmpty()) return;

        Vec3 playerPos = mc.player == null ? Vec3.ZERO : mc.player.position();
        Iterator<Instance> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Instance inst = it.next();
            inst.age++;
            if (inst.age > TOTAL_TICKS) {
                it.remove();
                continue;
            }
            if (inst.center.distanceToSqr(playerPos) <= 260.0D * 260.0D && inst.age < FADE_START_TICK) {
                emitAccentParticles(level, inst);
            }
        }
    }

    /** 少量近景散逸碎烟与火星余烬，增强贴近观察时的细节层次。 */
    private static void emitAccentParticles(ClientLevel level, Instance inst) {
        RandomSource rnd = inst.random;
        Vec3 c = inst.center;
        float age = inst.age;
        float rise = 1.0F - (float) Math.exp(-age / 75.0D);
        float topY = STEM_FINAL_HEIGHT * rise;

        // 地面翻卷尘烟
        if (inst.age % 2 == 0) {
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            double r = 10.0D + rnd.nextDouble() * 30.0D * Math.min(1.0D, age / 140.0D);
            level.addParticle(ModParticles.NUKE_SMOKE.get(),
                    c.x + Math.cos(ang) * r, c.y + 1.0D + rnd.nextDouble() * 3.0D, c.z + Math.sin(ang) * r,
                    Math.cos(ang) * 0.28D, 0.02D, Math.sin(ang) * 0.28D);
        }

        // 前 18 秒释放炽热上升火星
        if (inst.age < 360) {
            for (int i = 0; i < 3; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2.0D;
                double r = rnd.nextDouble() * (14.0D + 22.0D * rise);
                double py = c.y + rnd.nextDouble() * Math.max(8.0F, topY);
                level.addParticle(ParticleTypes.FLAME,
                        c.x + Math.cos(ang) * r, py, c.z + Math.sin(ang) * r,
                        Math.cos(ang) * 0.08D, 0.22D + rnd.nextDouble() * 0.25D, Math.sin(ang) * 0.08D);
            }
        }
    }

    // ==================== 3D 体积网格渲染 ====================

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (ACTIVE.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camPos = event.getCamera().getPosition();
        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();

        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        for (Instance inst : ACTIVE) {
            if (inst.center.distanceToSqr(camPos) > MAX_RENDER_DIST_SQR) continue;
            renderInstance(poseStack, camPos, inst, partialTick);
        }

        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void renderInstance(PoseStack poseStack, Vec3 camPos, Instance inst, float partialTick) {
        float t = inst.age + partialTick;
        float globalAlpha = t <= FADE_START_TICK
                ? 1.0F
                : Mth.clamp(1.0F - (t - FADE_START_TICK) / (float) (TOTAL_TICKS - FADE_START_TICK), 0.0F, 1.0F);
        if (globalAlpha <= 0.005F) return;

        // 演化曲线
        float rise = 1.0F - (float) Math.exp(-t / 78.0D);
        float capGrow = Mth.clamp((t - 32.0F) / 145.0F, 0.0F, 1.0F);
        capGrow = 1.0F - (1.0F - capGrow) * (1.0F - capGrow); // ease-out
        // 热冷却曲线：前期炽热(1.0) -> 中期橙红(0.4) -> 后期暗灰(0.0)
        float heat = (float) Math.exp(-t / 240.0D);
        float topY = 12.0F + (STEM_FINAL_HEIGHT - 12.0F) * rise;
        float capRadius = 14.0F + (CAP_FINAL_RADIUS - 14.0F) * capGrow;

        poseStack.pushPose();
        poseStack.translate(inst.center.x - camPos.x, inst.center.y - camPos.y, inst.center.z - camPos.z);
        Matrix4f mat = poseStack.last().pose();

        // ---------- Pass 1: 厚重体积烟云外壳（常规半透明混合） ----------
        RenderSystem.defaultBlendFunc();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buf = tesselator.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        // 1.1 地面基浪尘环（Base Surge）
        float surgeProgress = Mth.clamp(t / 220.0F, 0.0F, 1.0F);
        float surgeR = 12.0F + 38.0F * (1.0F - (1.0F - surgeProgress) * (1.0F - surgeProgress));
        float surgeTube = 5.5F + 6.5F * surgeProgress;
        float surgeAlpha = globalAlpha * 0.72F * Mth.clamp(t / 14.0F, 0.0F, 1.0F);
        drawTurbulentTorus(buf, mat, 0.0F, surgeTube * 0.65F, 0.0F,
                surgeR, surgeTube, 24, 10, t * 0.035F, inst.seed,
                0.56F, 0.50F, 0.44F, 0.24F, 0.21F, 0.19F, surgeAlpha, heat * 0.45F);

        // 1.2 粗壮扭曲抽吸烟柱（Stem）
        if (t > 12.0F) {
            float stemAlpha = globalAlpha * 0.84F * Mth.clamp((t - 12.0F) / 28.0F, 0.0F, 1.0F);
            drawStem(buf, mat, topY, 15.5F, 8.8F, 12.5F, 22, 14, t, inst.seed, heat, stemAlpha);
        }

        // 1.3 主伞盖穹顶（Dome Cap）+ 下缘翻卷烟环（Cap Roll）
        if (t > 24.0F) {
            float capAlpha = globalAlpha * 0.88F * Mth.clamp((t - 24.0F) / 36.0F, 0.0F, 1.0F);
            float capThickness = 15.0F + 16.0F * capGrow;
            drawMushroomCap(buf, mat, topY + 2.0F, capRadius, capThickness, 26, 12, t, inst.seed, heat, capAlpha);

            // 伞盖下缘向内翻卷的厚重环云
            drawTurbulentTorus(buf, mat, 0.0F, topY - capThickness * 0.18F, 0.0F,
                    capRadius * 0.66F, capThickness * 0.48F, 24, 10, -t * 0.045F, inst.seed + 17.0F,
                    0.70F, 0.63F, 0.57F, 0.28F, 0.22F, 0.20F, capAlpha * 0.92F, heat * 0.85F);
        }

        // 1.4 双层白色威尔逊冷凝环（Wilson Condensation Rings）
        if (t > 28.0F && t < 300.0F) {
            float w1 = (t - 28.0F) / 230.0F;
            float w1Alpha = globalAlpha * (float) Math.sin(Mth.clamp(w1, 0.0F, 1.0F) * Math.PI) * 0.58F;
            if (w1Alpha > 0.01F) {
                float w1Y = Mth.lerp(rise, 18.0F, STEM_FINAL_HEIGHT * 0.52F);
                drawTurbulentTorus(buf, mat, 0.0F, w1Y, 0.0F,
                        16.0F + 32.0F * w1, 2.2F + 2.8F * (1.0F - w1), 24, 8, t * 0.02F, inst.seed + 41.0F,
                        0.96F, 0.97F, 1.0F, 0.82F, 0.86F, 0.92F, w1Alpha, 0.0F);
            }
        }
        if (t > 65.0F && t < 380.0F) {
            float w2 = (t - 65.0F) / 260.0F;
            float w2Alpha = globalAlpha * (float) Math.sin(Mth.clamp(w2, 0.0F, 1.0F) * Math.PI) * 0.48F;
            if (w2Alpha > 0.01F) {
                float w2Y = Mth.lerp(rise, 30.0F, STEM_FINAL_HEIGHT * 0.76F);
                drawTurbulentTorus(buf, mat, 0.0F, w2Y, 0.0F,
                        20.0F + 40.0F * w2, 2.6F + 2.6F * (1.0F - w2), 24, 8, -t * 0.02F, inst.seed + 73.0F,
                        0.96F, 0.97F, 1.0F, 0.80F, 0.85F, 0.92F, w2Alpha, 0.0F);
            }
        }

        tesselator.end();

        // ---------- Pass 2: 炽热等离子火球 & 内核余烬辉光（加法发光混合） ----------
        if (heat > 0.04F) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

            // 2.1 初期爆心白炽火球（随烟柱抬升并逐渐并入伞盖核）
            float fireballFade = Mth.clamp(1.0F - (t - 35.0F) / 140.0F, 0.0F, 1.0F);
            if (fireballFade > 0.01F) {
                float fbExpand = 1.0F - (float) Math.exp(-t / 14.0D);
                float fbR = 8.0F + 26.0F * fbExpand;
                float fbY = Math.min(topY * 0.72F, 4.0F + t * 0.55F);
                // 外层橙红火球
                drawGlowingSphere(buf, mat, 0.0F, fbY, 0.0F, fbR, 18, 12, t * 0.09F, inst.seed,
                        1.0F, 0.48F, 0.10F, fireballFade * 0.78F * globalAlpha);
                // 内层白炽核
                drawGlowingSphere(buf, mat, 0.0F, fbY, 0.0F, fbR * 0.66F, 14, 10, -t * 0.11F, inst.seed + 9.0F,
                        1.0F, 0.95F, 0.75F, fireballFade * 0.90F * globalAlpha);
            }

            // 2.2 伞盖内部持续翻滚的炽热余烬火环
            if (t > 24.0F) {
                float emberAlpha = globalAlpha * heat * 0.68F * Mth.clamp((t - 24.0F) / 30.0F, 0.0F, 1.0F);
                float emberR = capRadius * 0.55F;
                float emberTube = 7.0F + 7.0F * capGrow;
                drawTurbulentTorus(buf, mat, 0.0F, topY - 1.5F, 0.0F,
                        emberR, emberTube, 22, 8, -t * 0.06F, inst.seed + 31.0F,
                        1.0F, 0.62F * heat + 0.18F, 0.12F * heat,
                        0.95F, 0.24F, 0.03F, emberAlpha, 1.0F);
            }

            // 2.3 烟柱内核暗红高温芯
            if (t > 12.0F && heat > 0.10F) {
                float coreAlpha = globalAlpha * heat * 0.52F;
                drawStem(buf, mat, topY * 0.92F, 9.0F, 4.8F, 7.5F, 16, 10, t * 1.2F, inst.seed + 5.0F, 1.0F, coreAlpha);
            }

            tesselator.end();
        }

        poseStack.popPose();
    }

    // ==================== 程序化 3D 几何体绘制 ====================

    /** 绘制带螺旋湍流与上下渐变着色的粗壮烟柱。 */
    private static void drawStem(BufferBuilder buf, Matrix4f mat, float height,
                                 float baseRadius, float waistRadius, float topRadius,
                                 int segs, int rings, float time, float seed, float heat, float alpha) {
        if (height < 2.0F) return;
        float[][] vx = new float[rings + 1][segs + 1];
        float[][] vy = new float[rings + 1][segs + 1];
        float[][] vz = new float[rings + 1][segs + 1];
        float[][] cr = new float[rings + 1][segs + 1];
        float[][] cg = new float[rings + 1][segs + 1];
        float[][] cb = new float[rings + 1][segs + 1];

        for (int j = 0; j <= rings; j++) {
            float v = (float) j / rings; // 0=底, 1=顶
            float y = v * height;
            // 底部宽喇叭 -> 中段收束 -> 顶部略微展开衔接伞盖
            float profile = v < 0.35F
                    ? Mth.lerp(v / 0.35F, baseRadius, waistRadius)
                    : Mth.lerp((v - 0.35F) / 0.65F, waistRadius, topRadius);

            for (int i = 0; i <= segs; i++) {
                float u = (float) i / segs;
                float ang = u * Mth.TWO_PI;
                // 旋转上升的湍流褶皱
                float turb = 1.0F
                        + 0.14F * Mth.sin(ang * 5.0F + v * 7.0F - time * 0.08F + seed)
                        + 0.09F * Mth.cos(ang * 3.0F - v * 11.0F + time * 0.06F);
                float r = profile * turb;
                vx[j][i] = Mth.cos(ang) * r;
                vy[j][i] = y;
                vz[j][i] = Mth.sin(ang) * r;

                // 颜色：底部偏暗尘灰，越靠中心与越热越呈橙红辉光
                float glow = heat * (0.45F + 0.55F * v) * (0.65F + 0.35F * Mth.sin(ang * 4.0F - time * 0.07F + v * 5.0F));
                float shade = 0.72F + 0.28F * Mth.cos(ang - 0.7F);
                cr[j][i] = Mth.clamp(Mth.lerp(glow, 0.36F * shade, 1.00F), 0.0F, 1.0F);
                cg[j][i] = Mth.clamp(Mth.lerp(glow, 0.32F * shade, 0.44F), 0.0F, 1.0F);
                cb[j][i] = Mth.clamp(Mth.lerp(glow, 0.29F * shade, 0.10F), 0.0F, 1.0F);
            }
        }
        emitGrid(buf, mat, vx, vy, vz, cr, cg, cb, rings, segs, alpha);
    }

    /** 绘制标志性的蘑菇伞盖穹顶（扁平湍流半椭球 + 底部暖光映射）。 */
    private static void drawMushroomCap(BufferBuilder buf, Matrix4f mat, float centerY,
                                        float radius, float height, int segs, int rings,
                                        float time, float seed, float heat, float alpha) {
        float[][] vx = new float[rings + 1][segs + 1];
        float[][] vy = new float[rings + 1][segs + 1];
        float[][] vz = new float[rings + 1][segs + 1];
        float[][] cr = new float[rings + 1][segs + 1];
        float[][] cg = new float[rings + 1][segs + 1];
        float[][] cb = new float[rings + 1][segs + 1];

        for (int j = 0; j <= rings; j++) {
            float v = (float) j / rings; // 0=底缘内卷, 1=穹顶中心
            float phi = Mth.lerp(v, -0.35F, Mth.HALF_PI);
            float cosPhi = Mth.cos(phi);
            float sinPhi = Mth.sin(phi);

            for (int i = 0; i <= segs; i++) {
                float u = (float) i / segs;
                float theta = u * Mth.TWO_PI;
                // 3D 花椰菜状翻滚云团隆起
                float billow = 1.0F
                        + 0.11F * Mth.sin(theta * 6.0F + phi * 4.0F - time * 0.04F + seed)
                        + 0.08F * Mth.cos(theta * 9.0F - phi * 6.0F + time * 0.05F);

                float r = radius * cosPhi * billow;
                float y = centerY + height * sinPhi * (0.92F + 0.12F * billow);

                vx[j][i] = Mth.cos(theta) * r;
                vy[j][i] = y;
                vz[j][i] = Mth.sin(theta) * r;

                // 顶部受天光照亮呈暖白灰，腹部被下方火球映成炽热橙红
                float sun = 0.65F + 0.35F * Math.max(0.0F, sinPhi) + 0.15F * Mth.cos(theta - 0.8F);
                float underGlow = heat * Mth.clamp(1.0F - v * 1.45F, 0.0F, 1.0F);
                cr[j][i] = Mth.clamp(Mth.lerp(underGlow, 0.72F * sun, 1.00F), 0.0F, 1.0F);
                cg[j][i] = Mth.clamp(Mth.lerp(underGlow, 0.68F * sun, 0.42F), 0.0F, 1.0F);
                cb[j][i] = Mth.clamp(Mth.lerp(underGlow, 0.64F * sun, 0.10F), 0.0F, 1.0F);
            }
        }
        emitGrid(buf, mat, vx, vy, vz, cr, cg, cb, rings, segs, alpha);
    }

    /** 绘制带湍流滚动的圆环体（用于伞盖翻滚环、威尔逊冷凝环、地面基浪尘环）。 */
    private static void drawTurbulentTorus(BufferBuilder buf, Matrix4f mat,
                                           float cx, float cy, float cz,
                                           float majorR, float minorR, int segs, int tubeSegs,
                                           float rollPhase, float seed,
                                           float topR, float topG, float topB,
                                           float botR, float botG, float botB,
                                           float alpha, float heatMix) {
        float[][] vx = new float[tubeSegs + 1][segs + 1];
        float[][] vy = new float[tubeSegs + 1][segs + 1];
        float[][] vz = new float[tubeSegs + 1][segs + 1];
        float[][] cr = new float[tubeSegs + 1][segs + 1];
        float[][] cg = new float[tubeSegs + 1][segs + 1];
        float[][] cb = new float[tubeSegs + 1][segs + 1];

        for (int j = 0; j <= tubeSegs; j++) {
            float phi = ((float) j / tubeSegs) * Mth.TWO_PI;
            float cosPhi = Mth.cos(phi);
            float sinPhi = Mth.sin(phi);
            float upFactor = 0.5F + 0.5F * sinPhi;

            for (int i = 0; i <= segs; i++) {
                float theta = ((float) i / segs) * Mth.TWO_PI;
                float turb = 1.0F + 0.16F * Mth.sin(theta * 6.0F + phi * 3.0F + rollPhase + seed);
                float r = majorR + minorR * cosPhi * turb;
                vx[j][i] = cx + Mth.cos(theta) * r;
                vy[j][i] = cy + minorR * sinPhi * turb * 0.78F;
                vz[j][i] = cz + Mth.sin(theta) * r;

                float baseR = Mth.lerp(upFactor, botR, topR);
                float baseG = Mth.lerp(upFactor, botG, topG);
                float baseB = Mth.lerp(upFactor, botB, topB);
                float glow = heatMix * (1.0F - upFactor * 0.65F);
                cr[j][i] = Mth.clamp(Mth.lerp(glow, baseR, 1.00F), 0.0F, 1.0F);
                cg[j][i] = Mth.clamp(Mth.lerp(glow, baseG, 0.45F), 0.0F, 1.0F);
                cb[j][i] = Mth.clamp(Mth.lerp(glow, baseB, 0.08F), 0.0F, 1.0F);
            }
        }
        emitGrid(buf, mat, vx, vy, vz, cr, cg, cb, tubeSegs, segs, alpha);
    }

    /** 绘制初期爆心炽热发光球体。 */
    private static void drawGlowingSphere(BufferBuilder buf, Matrix4f mat,
                                          float cx, float cy, float cz, float radius,
                                          int segs, int rings, float phase, float seed,
                                          float rCol, float gCol, float bCol, float alpha) {
        float[][] vx = new float[rings + 1][segs + 1];
        float[][] vy = new float[rings + 1][segs + 1];
        float[][] vz = new float[rings + 1][segs + 1];
        float[][] cr = new float[rings + 1][segs + 1];
        float[][] cg = new float[rings + 1][segs + 1];
        float[][] cb = new float[rings + 1][segs + 1];

        for (int j = 0; j <= rings; j++) {
            float phi = -Mth.HALF_PI + ((float) j / rings) * Mth.PI;
            float cosPhi = Mth.cos(phi);
            float sinPhi = Mth.sin(phi);
            for (int i = 0; i <= segs; i++) {
                float theta = ((float) i / segs) * Mth.TWO_PI;
                float turb = 1.0F + 0.12F * Mth.sin(theta * 5.0F + phi * 4.0F + phase + seed);
                float rad = radius * turb;
                vx[j][i] = cx + Mth.cos(theta) * cosPhi * rad;
                vy[j][i] = cy + sinPhi * rad;
                vz[j][i] = cz + Mth.sin(theta) * cosPhi * rad;
                cr[j][i] = rCol;
                cg[j][i] = gCol;
                cb[j][i] = bCol;
            }
        }
        emitGrid(buf, mat, vx, vy, vz, cr, cg, cb, rings, segs, alpha);
    }

    private static void emitGrid(BufferBuilder buf, Matrix4f mat,
                                 float[][] vx, float[][] vy, float[][] vz,
                                 float[][] cr, float[][] cg, float[][] cb,
                                 int rings, int segs, float alpha) {
        for (int j = 0; j < rings; j++) {
            for (int i = 0; i < segs; i++) {
                int j1 = j + 1;
                int i1 = i + 1;
                // Triangle 1
                buf.vertex(mat, vx[j][i], vy[j][i], vz[j][i]).color(cr[j][i], cg[j][i], cb[j][i], alpha).endVertex();
                buf.vertex(mat, vx[j1][i], vy[j1][i], vz[j1][i]).color(cr[j1][i], cg[j1][i], cb[j1][i], alpha).endVertex();
                buf.vertex(mat, vx[j1][i1], vy[j1][i1], vz[j1][i1]).color(cr[j1][i1], cg[j1][i1], cb[j1][i1], alpha).endVertex();
                // Triangle 2
                buf.vertex(mat, vx[j][i], vy[j][i], vz[j][i]).color(cr[j][i], cg[j][i], cb[j][i], alpha).endVertex();
                buf.vertex(mat, vx[j1][i1], vy[j1][i1], vz[j1][i1]).color(cr[j1][i1], cg[j1][i1], cb[j1][i1], alpha).endVertex();
                buf.vertex(mat, vx[j][i1], vy[j][i1], vz[j][i1]).color(cr[j][i1], cg[j][i1], cb[j][i1], alpha).endVertex();
            }
        }
    }
}
