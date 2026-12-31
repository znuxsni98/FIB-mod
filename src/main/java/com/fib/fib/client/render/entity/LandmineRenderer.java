package com.fib.fib.client.render.entity;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractLandmineEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 四种实体地雷通用 3D 几何与平滑纹理渲染器（实体与物品共用同一套模型与贴图）。
 * <ul>
 *   <li>kind 0 = 反坦克地雷（双层八边形棱柱：下方重装军绿，上方战术红）</li>
 *   <li>kind 1 = 标准地雷（参考紧凑军绿底座 + 居中凹心暗红压盘 + 细微倒角与铆钉纹理）</li>
 *   <li>kind 2 = 跳雷（S-Mine 竖直橄榄绿罐体 + 刷丝钢环 + 暗灰八角压盖 + 三叉金属触发角）</li>
 *   <li>kind 3 = 冰冻地雷（双层八边形棱柱：下方深寒冻铁蓝，上方冰晶浅蓝）</li>
 * </ul>
 */
public class LandmineRenderer extends EntityRenderer<AbstractLandmineEntity> {

    private static final ResourceLocation TEX_ANTI_TANK =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/landmine/anti_tank_mine.png");
    private static final ResourceLocation TEX_STANDARD =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/landmine/standard_mine.png");
    private static final ResourceLocation TEX_BOUNCING =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/landmine/bouncing_mine.png");
    private static final ResourceLocation TEX_CRYO =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/landmine/cryo_mine.png");

    private static final float[] OCT_COS = new float[8];
    private static final float[] OCT_SIN = new float[8];

    static {
        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(22.5D + i * 45.0D);
            OCT_COS[i] = (float) Math.cos(angle);
            OCT_SIN[i] = (float) Math.sin(angle);
        }
    }

    public LandmineRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    public static ResourceLocation getTextureForKind(int kind) {
        return switch (kind) {
            case 0 -> TEX_ANTI_TANK;
            case 2 -> TEX_BOUNCING;
            case 3 -> TEX_CRYO;
            default -> TEX_STANDARD;
        };
    }

    @Override
    public void render(AbstractLandmineEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));

        int kind = entity.getMineKindId();
        boolean buried = entity.isBuried();

        if (buried) {
            float sink = switch (kind) {
                case 0 -> 0.125F;
                case 2 -> 0.255F;
                case 3 -> 0.110F;
                default -> 0.095F;
            };
            poseStack.translate(0.0F, -sink, 0.0F);
        }

        renderMineModel(kind, poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY);

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffer, packedLight);
    }

    /**
     * 供实体渲染器与物品渲染器（{@code LandmineItemRenderer}）共同调用的 3D 地雷绘制入口。
     */
    public static void renderMineModel(int kind, PoseStack poseStack, MultiBufferSource buffer,
                                       int packedLight, int packedOverlay) {
        ResourceLocation tex = getTextureForKind(kind);
        VertexConsumer vc = buffer.getBuffer(RenderType.entitySolid(tex));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        switch (kind) {
            case 0 -> renderAntiTankMine(vc, mat, norm, packedLight, packedOverlay);
            case 2 -> renderBouncingMine(vc, mat, norm, packedLight, packedOverlay);
            case 3 -> renderCryoMine(vc, mat, norm, packedLight, packedOverlay);
            default -> renderStandardMine(vc, mat, norm, packedLight, packedOverlay);
        }
    }

    /** 反坦克地雷：双层八边形 + 底部防滑护圈（下方军绿，上方战术红）。 */
    private static void renderAntiTankMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, int overlay) {
        // 下层防滑底座环
        drawOctagonPrismUV(vc, mat, norm, 0.365F, 0.0F, 0.032F, 0.0F, 0.5F, 0.5F, 1.0F, 210, 210, 210, light, overlay);
        // 主八边形弹体
        drawOctagonPrismUV(vc, mat, norm, 0.345F, 0.032F, 0.112F, 0.0F, 0.0F, 0.5F, 0.5F, 255, 255, 255, light, overlay);
        // 上方红色八边形压盘
        drawOctagonPrismUV(vc, mat, norm, 0.215F, 0.112F, 0.175F, 0.5F, 0.0F, 1.0F, 0.5F, 255, 255, 255, light, overlay);
    }

    /** 标准地雷（贴合参考图比例）：宽厚平滑军绿方底座 + 上层收口 + 居中暗红凹心压盘。 */
    private static void renderStandardMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, int overlay) {
        // 底层略微外扩的暗色金属护边
        drawTexturedBox(vc, mat, norm, -0.255F, 0.0F, -0.255F, 0.255F, 0.038F, 0.255F,
                0.0F, 0.5F, 0.5F, 1.0F, 0.0F, 0.5F, 0.5F, 1.0F, 220, 220, 220, light, overlay);
        // 主军绿壳体（带柔和倒角与四角铆钉纹理）
        drawTexturedBox(vc, mat, norm, -0.24F, 0.038F, -0.24F, 0.24F, 0.102F, 0.24F,
                0.0F, 0.0F, 0.5F, 0.5F, 0.0F, 0.5F, 0.5F, 1.0F, 255, 255, 255, light, overlay);
        // 居中暗红压盘（带凹心细节纹理）
        drawTexturedBox(vc, mat, norm, -0.108F, 0.102F, -0.108F, 0.108F, 0.156F, 0.108F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 255, 255, 255, light, overlay);
    }

    /** 跳雷（S-Mine）：竖直平滑橄榄绿罐体 + 上下刷丝钢环 + 暗灰八角压盖 + 三叉金属触角。 */
    private static void renderBouncingMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, int overlay) {
        // 底部暗钢底座
        drawTexturedBox(vc, mat, norm, -0.118F, 0.0F, -0.118F, 0.118F, 0.026F, 0.118F,
                0.5F, 0.5F, 1.0F, 1.0F, 0.5F, 0.5F, 1.0F, 1.0F, 150, 155, 160, light, overlay);
        // 下部刷丝钢环
        drawTexturedBox(vc, mat, norm, -0.124F, 0.026F, -0.124F, 0.124F, 0.062F, 0.124F,
                0.5F, 0.5F, 1.0F, 1.0F, 0.5F, 0.5F, 1.0F, 1.0F, 235, 240, 245, light, overlay);
        // 主体深橄榄绿弹体
        drawTexturedBox(vc, mat, norm, -0.118F, 0.062F, -0.118F, 0.118F, 0.228F, 0.118F,
                0.0F, 0.0F, 0.5F, 0.5F, 0.0F, 0.5F, 0.5F, 1.0F, 255, 255, 255, light, overlay);
        // 上部刷丝钢环
        drawTexturedBox(vc, mat, norm, -0.124F, 0.228F, -0.124F, 0.124F, 0.268F, 0.124F,
                0.5F, 0.5F, 1.0F, 1.0F, 0.5F, 0.5F, 1.0F, 1.0F, 245, 248, 255, light, overlay);
        // 顶部暗灰八角压盖
        drawOctagonPrismUV(vc, mat, norm, 0.146F, 0.268F, 0.304F, 0.5F, 0.0F, 1.0F, 0.5F, 240, 240, 245, light, overlay);
        // 中央引信杆
        drawTexturedBox(vc, mat, norm, -0.022F, 0.304F, -0.022F, 0.022F, 0.348F, 0.022F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 200, 205, 215, light, overlay);

        // 三叉金属触发角
        drawTexturedBox(vc, mat, norm, -0.070F, 0.336F, -0.018F, -0.022F, 0.386F, 0.018F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 225, 230, 238, light, overlay);
        drawTexturedBox(vc, mat, norm, -0.105F, 0.372F, -0.018F, -0.065F, 0.436F, 0.018F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 240, 244, 252, light, overlay);
        drawTexturedBox(vc, mat, norm, 0.022F, 0.336F, -0.018F, 0.070F, 0.386F, 0.018F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 225, 230, 238, light, overlay);
        drawTexturedBox(vc, mat, norm, 0.065F, 0.372F, -0.018F, 0.105F, 0.436F, 0.018F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 240, 244, 252, light, overlay);
        drawTexturedBox(vc, mat, norm, -0.018F, 0.336F, 0.022F, 0.018F, 0.386F, 0.070F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 225, 230, 238, light, overlay);
        drawTexturedBox(vc, mat, norm, -0.018F, 0.372F, 0.065F, 0.018F, 0.436F, 0.105F,
                0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.0F, 1.0F, 0.5F, 240, 244, 252, light, overlay);
    }

    /** 冰冻地雷：双层八边形（下方霜蚀深寒钢蓝，上方冰晶浅蓝压盘）。 */
    private static void renderCryoMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, int overlay) {
        drawOctagonPrismUV(vc, mat, norm, 0.275F, 0.0F, 0.03F, 0.0F, 0.5F, 0.5F, 1.0F, 215, 230, 245, light, overlay);
        drawOctagonPrismUV(vc, mat, norm, 0.26F, 0.03F, 0.098F, 0.0F, 0.0F, 0.5F, 0.5F, 255, 255, 255, light, overlay);
        drawOctagonPrismUV(vc, mat, norm, 0.168F, 0.098F, 0.156F, 0.5F, 0.0F, 1.0F, 0.5F, 255, 255, 255, light, overlay);
    }

    private static void drawOctagonPrismUV(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                           float radius, float y0, float y1,
                                           float u0, float v0, float u1, float v1,
                                           int r, int g, int b, int light, int overlay) {
        float su0 = u0, sv0 = 0.5F, su1 = u1, sv1 = 1.0F;
        for (int i = 0; i < 8; i++) {
            int next = (i + 1) & 7;
            float x0 = OCT_COS[i] * radius;
            float z0 = OCT_SIN[i] * radius;
            float x1 = OCT_COS[next] * radius;
            float z1 = OCT_SIN[next] * radius;

            float nx = (OCT_COS[i] + OCT_COS[next]) * 0.5F;
            float nz = (OCT_SIN[i] + OCT_SIN[next]) * 0.5F;
            float nLen = (float) Math.sqrt(nx * nx + nz * nz);
            if (nLen > 1e-4F) {
                nx /= nLen;
                nz /= nLen;
            }
            float shade = 0.84F + 0.14F * ((nx + nz) * 0.5F + 0.5F);
            int sr = (int) (r * shade);
            int sg = (int) (g * shade);
            int sb = (int) (b * shade);

            quadUV(vc, mat, norm,
                    x1, y1, z1, su0, sv0,
                    x1, y0, z1, su0, sv1,
                    x0, y0, z0, su1, sv1,
                    x0, y1, z0, su1, sv0,
                    nx, 0.0F, nz, sr, sg, sb, light, overlay);
        }

        float cu = (u0 + u1) * 0.5F;
        float cv = (v0 + v1) * 0.5F;
        float ur = (u1 - u0) * 0.46F;
        float vr = (v1 - v0) * 0.46F;
        int br = (int) (r * 0.72F);
        int bg = (int) (g * 0.72F);
        int bb = (int) (b * 0.72F);

        for (int i = 0; i < 8; i += 2) {
            int i1 = (i + 1) & 7;
            int i2 = (i + 2) & 7;
            quadUV(vc, mat, norm,
                    0.0F, y1, 0.0F, cu, cv,
                    OCT_COS[i2] * radius, y1, OCT_SIN[i2] * radius, cu + OCT_COS[i2] * ur, cv + OCT_SIN[i2] * vr,
                    OCT_COS[i1] * radius, y1, OCT_SIN[i1] * radius, cu + OCT_COS[i1] * ur, cv + OCT_SIN[i1] * vr,
                    OCT_COS[i] * radius, y1, OCT_SIN[i] * radius, cu + OCT_COS[i] * ur, cv + OCT_SIN[i] * vr,
                    0.0F, 1.0F, 0.0F, r, g, b, light, overlay);
            quadUV(vc, mat, norm,
                    0.0F, y0, 0.0F, cu, cv,
                    OCT_COS[i] * radius, y0, OCT_SIN[i] * radius, cu + OCT_COS[i] * ur, cv + OCT_SIN[i] * vr,
                    OCT_COS[i1] * radius, y0, OCT_SIN[i1] * radius, cu + OCT_COS[i1] * ur, cv + OCT_SIN[i1] * vr,
                    OCT_COS[i2] * radius, y0, OCT_SIN[i2] * radius, cu + OCT_COS[i2] * ur, cv + OCT_SIN[i2] * vr,
                    0.0F, -1.0F, 0.0F, br, bg, bb, light, overlay);
        }
    }

    private static void drawTexturedBox(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                        float x0, float y0, float z0, float x1, float y1, float z1,
                                        float tu0, float tv0, float tu1, float tv1,
                                        float su0, float sv0, float su1, float sv1,
                                        int r, int g, int b, int light, int overlay) {
        // Top
        quadUV(vc, mat, norm,
                x0, y1, z0, tu0, tv0,
                x0, y1, z1, tu0, tv1,
                x1, y1, z1, tu1, tv1,
                x1, y1, z0, tu1, tv0,
                0, 1, 0, r, g, b, light, overlay);
        // Bottom
        quadUV(vc, mat, norm,
                x0, y0, z1, tu0, tv0,
                x0, y0, z0, tu0, tv1,
                x1, y0, z0, tu1, tv1,
                x1, y0, z1, tu1, tv0,
                0, -1, 0, (int) (r * 0.7f), (int) (g * 0.7f), (int) (b * 0.7f), light, overlay);
        // North (-Z)
        quadUV(vc, mat, norm,
                x1, y1, z0, su0, sv0,
                x1, y0, z0, su0, sv1,
                x0, y0, z0, su1, sv1,
                x0, y1, z0, su1, sv0,
                0, 0, -1, (int) (r * 0.86f), (int) (g * 0.86f), (int) (b * 0.86f), light, overlay);
        // South (+Z)
        quadUV(vc, mat, norm,
                x0, y1, z1, su0, sv0,
                x0, y0, z1, su0, sv1,
                x1, y0, z1, su1, sv1,
                x1, y1, z1, su1, sv0,
                0, 0, 1, (int) (r * 0.92f), (int) (g * 0.92f), (int) (b * 0.92f), light, overlay);
        // West (-X)
        quadUV(vc, mat, norm,
                x0, y1, z0, su0, sv0,
                x0, y0, z0, su0, sv1,
                x0, y0, z1, su1, sv1,
                x0, y1, z1, su1, sv0,
                -1, 0, 0, (int) (r * 0.82f), (int) (g * 0.82f), (int) (b * 0.82f), light, overlay);
        // East (+X)
        quadUV(vc, mat, norm,
                x1, y1, z1, su0, sv0,
                x1, y0, z1, su0, sv1,
                x1, y0, z0, su1, sv1,
                x1, y1, z0, su1, sv0,
                1, 0, 0, (int) (r * 0.95f), (int) (g * 0.95f), (int) (b * 0.95f), light, overlay);
    }

    private static void quadUV(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                               float x0, float y0, float z0, float u0, float v0,
                               float x1, float y1, float z1, float u1, float v1,
                               float x2, float y2, float z2, float u2, float v2,
                               float x3, float y3, float z3, float u3, float v3,
                               float nx, float ny, float nz,
                               int r, int g, int b, int light, int overlay) {
        v(vc, mat, norm, x0, y0, z0, u0, v0, nx, ny, nz, r, g, b, light, overlay);
        v(vc, mat, norm, x1, y1, z1, u1, v1, nx, ny, nz, r, g, b, light, overlay);
        v(vc, mat, norm, x2, y2, z2, u2, v2, nx, ny, nz, r, g, b, light, overlay);
        v(vc, mat, norm, x3, y3, z3, u3, v3, nx, ny, nz, r, g, b, light, overlay);
    }

    private static void v(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                          float x, float y, float z, float u, float v,
                          float nx, float ny, float nz, int r, int g, int b, int light, int overlay) {
        vc.vertex(mat, x, y, z)
                .color(r, g, b, 255)
                .uv(u, v)
                .overlayCoords(overlay)
                .uv2(light)
                .normal(norm, nx, ny, nz)
                .endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(AbstractLandmineEntity entity) {
        return getTextureForKind(entity.getMineKindId());
    }
}
