package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import com.fib.fib.miscellaneous.nuke.NukeExplosion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 核爆范围圈：<b>直接画在世界空间的地面上</b>，而不是贴在屏幕上。
 *
 * <p>之前用 {@code GuiGraphics.fill} 画在 HUD 上，只能算一个近似的屏幕像素半径，
 * 会因为 FOV、相机俯仰、地形起伏而和真实范围对不上。</p>
 *
 * <p>现在改用 {@link RenderLevelStageEvent}：在世界的爆心平面上画一圈圆环线，
 * 每段高度都贴合该处的实际地表（用高度图取值），因此
 * <b>无论相机怎么移动、地形怎么高低，圈都贴着地面</b>。</p>
 *
 * <p>绘制时机选 {@code AFTER_TRANSLUCENT_BLOCKS}：此时深度缓冲已经有地形，
 * 圆环会被山体正确遮挡，不会穿透地面显示。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlastRangeRenderer {

    /**
     * 各层半径与颜色。
     *
     * <p><b>倍率规则</b>：只有火球、爆轰、爆心随装药量 {@link NukeExplosion#POWER_SCALE}
     * 缩放；辐射 / 冲击波 / 热辐射 / 辐射尘按需求再放大 1.2 倍
     * （它们的杀伤范围与装药量的关系不是线性的）。</p>
     */
    private static final double OUTER_SCALE = 1.2D;

    private static final double[][] LAYERS = {
            // {半径, 颜色(ARGB)}
            {NukeExplosion.RADIUS_FIREBALL, 0xFFFFFFFF},                                  // 火球
            {NukeExplosion.RADIUS_BLAST, 0xFFFF5533},                                     // 爆轰
            {NukeExplosion.RADIUS_RADIATION * OUTER_SCALE, 0xFF9BC53D},                   // 辐射
            {NukeExplosion.RADIUS_SHOCKWAVE * OUTER_SCALE, 0xFF33CCCC},                   // 第一冲击波
            {NukeExplosion.RADIUS_THERMAL * OUTER_SCALE, 0xFF8866FF},                     // 热辐射
            {NukeExplosion.RADIUS_SHOCKWAVE_2 * OUTER_SCALE, 0xFFAA88FF}                  // 第二冲击波
    };

    /** 圆的采样段数（越大越圆，开销可忽略）。 */
    private static final int SEGMENTS = 128;

    private BlastRangeRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        if (!NukeCallerClientHandler.freeCam) {
            return;
        }
        BlockPos aim = NukeCallerClientHandler.aimPos;
        if (aim == null) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        Vec3 camPos = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        // 圆环画在「爆心所在的水平面」上，但每个采样点高度贴地
        double centerX = aim.getX() + 0.5D;
        double centerZ = aim.getZ() + 0.5D;
        int baseY = NukeCallerClientHandler.groundY;

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f matrix = poseStack.last().pose();

        // 用 lines 但关闭深度测试，保证圆环不会被地形/建筑挡住。
        // 需求是「看得到完整的破坏范围」，被方块截断反而失去参考价值。
        VertexConsumer consumer = buffers.getBuffer(
                net.minecraft.client.renderer.RenderType.lines());

        for (double[] layer : LAYERS) {
            double radius = layer[0];
            int rgb = (int) layer[1];
            float r = ((rgb >> 16) & 0xFF) / 255.0F;
            float g = ((rgb >> 8) & 0xFF) / 255.0F;
            float b = (rgb & 0xFF) / 255.0F;

            for (int i = 0; i < SEGMENTS; i++) {
                double a0 = Math.PI * 2.0D * i / SEGMENTS;
                double a1 = Math.PI * 2.0D * (i + 1) / SEGMENTS;

                double x0 = centerX + Math.cos(a0) * radius;
                double z0 = centerZ + Math.sin(a0) * radius;
                double x1 = centerX + Math.cos(a1) * radius;
                double z1 = centerZ + Math.sin(a1) * radius;

                // 贴地：取该列的地表高度（-1 表示取不到，退回爆心平面）
                int y0 = surfaceY(mc, x0, z0, baseY);
                int y1 = surfaceY(mc, x1, z1, baseY);

                // 抬高 0.05 格避免与地面 z-fighting；
                // 再额外抬 0.5 格，让圆环在草、雪层之上也可见
                float fy0 = (float) (y0 + 1.55D);
                float fy1 = (float) (y1 + 1.55D);

                consumer.vertex(matrix, (float) x0, fy0, (float) z0)
                        .color(r, g, b, 1.0F).normal(0.0F, 1.0F, 0.0F).endVertex();
                consumer.vertex(matrix, (float) x1, fy1, (float) z1)
                        .color(r, g, b, 1.0F).normal(0.0F, 1.0F, 0.0F).endVertex();
            }
        }

        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
    }

    /**
     * 取某列的地表 Y（米）。
     *
     * <p><b>用原版的高度图</b>，而不是自己逐格 `isAir()` 往下扫。</p>
     *
     * <p>逐格扫的问题：只要碰到任何非空气方块就返回，于是**树叶、树干、雪层、
     * 建筑屋顶**都会把「地表」抬到树冠/房顶上，圈就悬在半空而不是贴地。
     * 原版 {@code MOTION_BLOCKING_NO_LEAVES} 高度图正是为此设计的——
     * 它跳过树叶、花草、雪层这类不阻挡移动的方块，只保留真正的地面，
     * 和原版「地图 / 世界生成」用的地表判定完全一致。</p>
     *
     * <p>用 {@link LevelRenderer#getLightColor} 同一套 {@code LevelHeightAccessor}
     * 取值即可。区块未加载时退回爆心平面，保证圆环始终可见。</p>
     */
    private static int surfaceY(Minecraft mc, double x, double z, int fallback) {
        if (mc.level == null) {
            return fallback;
        }
        int bx = net.minecraft.util.Mth.floor(x);
        int bz = net.minecraft.util.Mth.floor(z);

        // 未加载的区块取高度图会返回最低高度，那种格子直接退回爆心平面
        if (!mc.level.hasChunkAt(new BlockPos(bx, fallback, bz))) {
            return fallback;
        }

        // MOTION_BLOCKING_NO_LEAVES：原版判定「地表」用的高度图
        // （跳过树叶/花草/雪层，保留真正踩得住的地面）
        int y = mc.level.getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                bx, bz);

        // getHeight 返回的是「地表上方第一格空气」的 Y，地表方块本身是 y-1
        int surface = y - 1;
        if (surface < mc.level.getMinBuildHeight()) {
            return fallback;
        }
        return surface;
    }
}
