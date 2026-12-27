package com.fib.fib.client.render.custom.turret;

import com.fib.fib.FIBMod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 隔墙方框定位高亮渲染器（v3）。
 *
 * <p>功能对应草图「* 定位」：用青色方框包裹目标炮塔或实体，可隔方块透视；
 * 当玩家距离目标小于 {@link #AUTO_CLEAR_DISTANCE}（6 格）时自动取消，再次点击定位图标也可手动关闭。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TurretLocatorRenderer {

    private static final double AUTO_CLEAR_DISTANCE = 6.0D;

    public record LocatorEntry(UUID id, BlockPos fallbackPos, int entityId, boolean isEntity) {}

    private static final Map<UUID, LocatorEntry> TARGETS = new ConcurrentHashMap<>();

    private TurretLocatorRenderer() {
    }

    public static void toggleTurret(UUID turretId, BlockPos pos, int entityId) {
        if (TARGETS.remove(turretId) == null) {
            TARGETS.put(turretId, new LocatorEntry(turretId, pos, entityId, entityId > 0));
        }
    }

    public static void toggleEntity(UUID entityUuid, BlockPos pos, int entityId) {
        if (TARGETS.remove(entityUuid) == null) {
            TARGETS.put(entityUuid, new LocatorEntry(entityUuid, pos, entityId, true));
        }
    }

    public static boolean isTracked(UUID id) {
        return TARGETS.containsKey(id);
    }

    public static void clearAll() {
        TARGETS.clear();
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || TARGETS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f mat = pose.last().pose();

        Iterator<Map.Entry<UUID, LocatorEntry>> it = TARGETS.entrySet().iterator();
        while (it.hasNext()) {
            LocatorEntry entry = it.next().getValue();
            AABB box;
            Vec3 center;
            if (entry.isEntity() && entry.entityId() > 0) {
                Entity e = mc.level.getEntity(entry.entityId());
                if (e != null && e.isAlive()) {
                    box = e.getBoundingBox().inflate(0.15D);
                    center = box.getCenter();
                } else {
                    BlockPos p = entry.fallbackPos();
                    box = new AABB(p).inflate(0.15D);
                    center = Vec3.atCenterOf(p);
                }
            } else {
                BlockPos p = entry.fallbackPos();
                box = new AABB(p).inflate(0.15D);
                center = Vec3.atCenterOf(p);
            }

            // 玩家走近至 6 格内自动取消定位方框
            if (mc.player.position().distanceTo(center) < AUTO_CLEAR_DISTANCE) {
                it.remove();
                continue;
            }

            float r = 0.13f, g = 0.83f, b = 0.93f, a = 0.95f; // #22d3ee 战术青
            drawBoxLines(buf, mat, box, r, g, b, a);
        }

        tess.end();
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        pose.popPose();
    }

    private static void drawBoxLines(BufferBuilder buf, Matrix4f mat, AABB b,
                                     float r, float g, float bl, float a) {
        float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ;
        float x1 = (float) b.maxX, y1 = (float) b.maxY, z1 = (float) b.maxZ;
        // 底面 4 边
        line(buf, mat, x0, y0, z0, x1, y0, z0, r, g, bl, a);
        line(buf, mat, x1, y0, z0, x1, y0, z1, r, g, bl, a);
        line(buf, mat, x1, y0, z1, x0, y0, z1, r, g, bl, a);
        line(buf, mat, x0, y0, z1, x0, y0, z0, r, g, bl, a);
        // 顶面 4 边
        line(buf, mat, x0, y1, z0, x1, y1, z0, r, g, bl, a);
        line(buf, mat, x1, y1, z0, x1, y1, z1, r, g, bl, a);
        line(buf, mat, x1, y1, z1, x0, y1, z1, r, g, bl, a);
        line(buf, mat, x0, y1, z1, x0, y1, z0, r, g, bl, a);
        // 4 条竖边
        line(buf, mat, x0, y0, z0, x0, y1, z0, r, g, bl, a);
        line(buf, mat, x1, y0, z0, x1, y1, z0, r, g, bl, a);
        line(buf, mat, x1, y0, z1, x1, y1, z1, r, g, bl, a);
        line(buf, mat, x0, y0, z1, x0, y1, z1, r, g, bl, a);
    }

    private static void line(BufferBuilder buf, Matrix4f mat,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float r, float g, float b, float a) {
        buf.vertex(mat, x0, y0, z0).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, z1).color(r, g, b, a).endVertex();
    }
}
