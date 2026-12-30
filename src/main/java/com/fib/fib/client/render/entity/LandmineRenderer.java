package com.fib.fib.client.render.entity;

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
 * 四种实体地雷通用 3D 几何渲染器。
 * <ul>
 *   <li>kind 0 = 反坦克地雷（双层八边形棱柱：上方红色，下方军绿色）</li>
 *   <li>kind 1 = 标准地雷（双层方块：上方暗红，下方军绿色）</li>
 *   <li>kind 2 = 跳雷（S-Mine 竖直橄榄绿罐体 + 上下灰钢环 + 暗灰顶盖 + 顶部三叉金属触发角）</li>
 *   <li>kind 3 = 冰冻地雷（双层八边形棱柱：上方冰蓝，下方深寒钢蓝）</li>
 * </ul>
 * <p>埋土状态（{@code isBuried}）下整体下沉，仅露出顶部压盘/触角。</p>
 */
public class LandmineRenderer extends EntityRenderer<AbstractLandmineEntity> {

    private static final ResourceLocation WHITE_TEX =
            new ResourceLocation("minecraft", "textures/block/white_concrete.png");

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

    @Override
    public void render(AbstractLandmineEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));

        int kind = entity.getMineKindId();
        boolean buried = entity.isBuried();

        // 埋土时整体下沉，仅露出顶部压盘或三叉触角
        if (buried) {
            float sink = switch (kind) {
                case 0 -> 0.125F;
                case 2 -> 0.255F;
                case 3 -> 0.110F;
                default -> 0.095F;
            };
            poseStack.translate(0.0F, -sink, 0.0F);
        }

        VertexConsumer vc = buffer.getBuffer(RenderType.entitySolid(WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        switch (kind) {
            case 0 -> renderAntiTankMine(vc, mat, norm, packedLight);
            case 2 -> renderBouncingMine(vc, mat, norm, packedLight);
            case 3 -> renderCryoMine(vc, mat, norm, packedLight);
            default -> renderStandardMine(vc, mat, norm, packedLight);
        }

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffer, packedLight);
    }

    /** 反坦克地雷：双层八边形（下方军绿，上方红）。 */
    private static void renderAntiTankMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light) {
        drawOctagonPrism(vc, mat, norm, 0.35F, 0.0F, 0.105F, 62, 84, 48, light);
        drawOctagonPrism(vc, mat, norm, 0.22F, 0.105F, 0.175F, 198, 42, 38, light);
    }

    /** 标准地雷：2 个叠加方块（下方军绿，上方暗红）。 */
    private static void renderStandardMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light) {
        drawBox(vc, mat, norm, -0.22F, 0.0F, -0.22F, 0.22F, 0.085F, 0.22F, 62, 82, 48, light);
        drawBox(vc, mat, norm, -0.14F, 0.085F, -0.14F, 0.14F, 0.145F, 0.14F, 134, 30, 30, light);
    }

    /** 跳雷（参考经典 S-Mine 造型）：竖直深橄榄绿罐体 + 上下灰钢环 + 暗灰顶盖 + 顶部三叉金属触发角。 */
    private static void renderBouncingMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light) {
        // 底部深灰底座
        drawBox(vc, mat, norm, -0.115F, 0.0F, -0.115F, 0.115F, 0.025F, 0.115F, 34, 38, 36, light);
        // 下部灰钢箍环
        drawBox(vc, mat, norm, -0.12F, 0.025F, -0.12F, 0.12F, 0.06F, 0.12F, 70, 76, 82, light);
        // 主体深橄榄绿弹体
        drawBox(vc, mat, norm, -0.12F, 0.06F, -0.12F, 0.12F, 0.225F, 0.12F, 48, 56, 36, light);
        // 上部灰钢箍环
        drawBox(vc, mat, norm, -0.12F, 0.225F, -0.12F, 0.12F, 0.265F, 0.12F, 88, 98, 106, light);
        // 顶部暗灰八角压盖
        drawOctagonPrism(vc, mat, norm, 0.145F, 0.265F, 0.30F, 54, 54, 62, light);
        // 中央引信杆
        drawBox(vc, mat, norm, -0.022F, 0.30F, -0.022F, 0.022F, 0.345F, 0.022F, 40, 40, 46, light);

        // 标志性阶梯状三叉金属触发角（3 方向外展上翘）
        // 左叉 (-X)
        drawBox(vc, mat, norm, -0.070F, 0.335F, -0.018F, -0.022F, 0.385F, 0.018F, 52, 52, 60, light);
        drawBox(vc, mat, norm, -0.105F, 0.370F, -0.018F, -0.065F, 0.435F, 0.018F, 58, 58, 66, light);
        // 右叉 (+X)
        drawBox(vc, mat, norm, 0.022F, 0.335F, -0.018F, 0.070F, 0.385F, 0.018F, 52, 52, 60, light);
        drawBox(vc, mat, norm, 0.065F, 0.370F, -0.018F, 0.105F, 0.435F, 0.018F, 58, 58, 66, light);
        // 后叉 (+Z)
        drawBox(vc, mat, norm, -0.018F, 0.335F, 0.022F, 0.018F, 0.385F, 0.070F, 52, 52, 60, light);
        drawBox(vc, mat, norm, -0.018F, 0.370F, 0.065F, 0.018F, 0.435F, 0.105F, 58, 58, 66, light);
    }

    /** 冰冻地雷：双层八边形（下方深寒钢蓝，上方冰晶浅蓝）。 */
    private static void renderCryoMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light) {
        drawOctagonPrism(vc, mat, norm, 0.25F, 0.0F, 0.095F, 46, 86, 128, light);
        drawOctagonPrism(vc, mat, norm, 0.165F, 0.095F, 0.155F, 146, 222, 248, light);
    }

    /**
     * 绘制标准八边形棱柱（8 个侧面 + 顶面 + 底面）。
     */
    private static void drawOctagonPrism(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                         float radius, float y0, float y1,
                                         int r, int g, int b, int light) {
        // 8 个侧面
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
            float shade = 0.78F + 0.14F * ((nx + nz) * 0.5F + 0.5F);
            int sr = (int) (r * shade);
            int sg = (int) (g * shade);
            int sb = (int) (b * shade);

            quad(vc, mat, norm,
                    x1, y1, z1,
                    x1, y0, z1,
                    x0, y0, z0,
                    x0, y1, z0,
                    nx, 0.0F, nz, sr, sg, sb, light);
        }

        // 顶面与底面（拆分为 4 个退化四边形扇片）
        int br = (int) (r * 0.65F);
        int bg = (int) (g * 0.65F);
        int bb = (int) (b * 0.65F);
        for (int i = 0; i < 8; i += 2) {
            int i1 = (i + 1) & 7;
            int i2 = (i + 2) & 7;
            // Top (+Y)
            quad(vc, mat, norm,
                    0.0F, y1, 0.0F,
                    OCT_COS[i2] * radius, y1, OCT_SIN[i2] * radius,
                    OCT_COS[i1] * radius, y1, OCT_SIN[i1] * radius,
                    OCT_COS[i] * radius, y1, OCT_SIN[i] * radius,
                    0.0F, 1.0F, 0.0F, r, g, b, light);
            // Bottom (-Y)
            quad(vc, mat, norm,
                    0.0F, y0, 0.0F,
                    OCT_COS[i] * radius, y0, OCT_SIN[i] * radius,
                    OCT_COS[i1] * radius, y0, OCT_SIN[i1] * radius,
                    OCT_COS[i2] * radius, y0, OCT_SIN[i2] * radius,
                    0.0F, -1.0F, 0.0F, br, bg, bb, light);
        }
    }

    private static void drawBox(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                int r, int g, int b, int light) {
        // Top
        quad(vc, mat, norm, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, r, g, b, light);
        // Bottom
        quad(vc, mat, norm, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, (int) (r * 0.65f), (int) (g * 0.65f), (int) (b * 0.65f), light);
        // North (-Z)
        quad(vc, mat, norm, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1, (int) (r * 0.82f), (int) (g * 0.82f), (int) (b * 0.82f), light);
        // South (+Z)
        quad(vc, mat, norm, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1, (int) (r * 0.88f), (int) (g * 0.88f), (int) (b * 0.88f), light);
        // West (-X)
        quad(vc, mat, norm, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0, (int) (r * 0.76f), (int) (g * 0.76f), (int) (b * 0.76f), light);
        // East (+X)
        quad(vc, mat, norm, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0, (int) (r * 0.92f), (int) (g * 0.92f), (int) (b * 0.92f), light);
    }

    private static void quad(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float nx, float ny, float nz,
                             int r, int g, int b, int light) {
        v(vc, mat, norm, x0, y0, z0, 0, 0, nx, ny, nz, r, g, b, light);
        v(vc, mat, norm, x1, y1, z1, 0, 1, nx, ny, nz, r, g, b, light);
        v(vc, mat, norm, x2, y2, z2, 1, 1, nx, ny, nz, r, g, b, light);
        v(vc, mat, norm, x3, y3, z3, 1, 0, nx, ny, nz, r, g, b, light);
    }

    private static void v(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                          float x, float y, float z, float u, float v,
                          float nx, float ny, float nz, int r, int g, int b, int light) {
        vc.vertex(mat, x, y, z)
                .color(r, g, b, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, nx, ny, nz)
                .endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(AbstractLandmineEntity entity) {
        return WHITE_TEX;
    }
}
