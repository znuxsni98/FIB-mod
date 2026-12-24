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
 *   <li>kind 0 = 反坦克地雷（宽大橄榄绿重型压盘 + 黄黑警示圈）</li>
 *   <li>kind 1 = 标准地雷（紧凑军绿地雷 + 暗灰压板 + 红引信点）</li>
 *   <li>kind 2 = 跳雷（S-Mine 圆柱罐 + 顶部三叉触发触角）</li>
 *   <li>kind 3 = 冰冻地雷（寒霜蓝白八角罐 + 发光冰蓝核心）</li>
 * </ul>
 * <p>埋土状态（{@code isBuried}）下整体下沉，仅露出顶部压盘/触角。</p>
 */
public class LandmineRenderer extends EntityRenderer<AbstractLandmineEntity> {

    private static final ResourceLocation WHITE_TEX =
            new ResourceLocation("minecraft", "textures/block/white_concrete.png");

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

        // 埋土时整体下沉，仅露出顶部一点点压盘或三叉触角
        if (buried) {
            float sink = switch (kind) {
                case 0 -> 0.135F;
                case 2 -> 0.175F;
                case 3 -> 0.115F;
                default -> 0.105F;
            };
            poseStack.translate(0.0F, -sink, 0.0F);
        }

        VertexConsumer vc = buffer.getBuffer(RenderType.entitySolid(WHITE_TEX));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        switch (kind) {
            case 0 -> renderAntiTankMine(vc, mat, norm, packedLight, entity.isArmed());
            case 2 -> renderBouncingMine(vc, mat, norm, packedLight, entity.isArmed());
            case 3 -> renderCryoMine(vc, mat, norm, packedLight, entity.isArmed());
            default -> renderStandardMine(vc, mat, norm, packedLight, entity.isArmed());
        }

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void renderAntiTankMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, boolean armed) {
        // 宽大橄榄绿底盘
        drawBox(vc, mat, norm, -0.34F, 0.0F, -0.34F, 0.34F, 0.12F, 0.34F, 72, 86, 56, light);
        // 上层加强环
        drawBox(vc, mat, norm, -0.26F, 0.12F, -0.26F, 0.26F, 0.155F, 0.26F, 56, 68, 44, light);
        // 黄色警示条
        drawBox(vc, mat, norm, -0.27F, 0.125F, -0.05F, 0.27F, 0.15F, 0.05F, 215, 178, 46, light);
        // 中央重型压盘（埋土后露出）
        drawBox(vc, mat, norm, -0.15F, 0.155F, -0.15F, 0.15F, 0.185F, 0.15F, 92, 102, 74, light);
        // 武装状态指示点
        int r = armed ? 230 : 60, g = armed ? 45 : 195, b = armed ? 45 : 70;
        drawBox(vc, mat, norm, -0.03F, 0.185F, -0.03F, 0.03F, 0.198F, 0.03F, r, g, b, 0x00F000F0);
    }

    private static void renderStandardMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, boolean armed) {
        drawBox(vc, mat, norm, -0.20F, 0.0F, -0.20F, 0.20F, 0.10F, 0.20F, 64, 78, 52, light);
        drawBox(vc, mat, norm, -0.13F, 0.10F, -0.13F, 0.13F, 0.135F, 0.13F, 48, 52, 46, light);
        int r = armed ? 225 : 65, g = armed ? 50 : 190, b = armed ? 45 : 70;
        drawBox(vc, mat, norm, -0.025F, 0.135F, -0.025F, 0.025F, 0.148F, 0.025F, r, g, b, 0x00F000F0);
    }

    private static void renderBouncingMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, boolean armed) {
        // S-Mine 圆柱体罐身
        drawBox(vc, mat, norm, -0.16F, 0.0F, -0.16F, 0.16F, 0.18F, 0.16F, 76, 84, 62, light);
        // 顶盖颈部
        drawBox(vc, mat, norm, -0.055F, 0.18F, -0.055F, 0.055F, 0.215F, 0.055F, 95, 100, 90, light);
        // 标志性三叉金属触角（埋土后露出地面）
        drawBox(vc, mat, norm, -0.015F, 0.215F, -0.015F, 0.015F, 0.265F, 0.015F, 145, 150, 145, light);
        drawBox(vc, mat, norm, -0.075F, 0.215F, -0.012F, -0.045F, 0.255F, 0.012F, 138, 142, 138, light);
        drawBox(vc, mat, norm, 0.045F, 0.215F, -0.012F, 0.075F, 0.255F, 0.012F, 138, 142, 138, light);
        drawBox(vc, mat, norm, -0.012F, 0.215F, 0.045F, 0.012F, 0.255F, 0.075F, 138, 142, 138, light);
    }

    private static void renderCryoMine(VertexConsumer vc, Matrix4f mat, Matrix3f norm, int light, boolean armed) {
        // 寒霜钢壳
        drawBox(vc, mat, norm, -0.22F, 0.0F, -0.22F, 0.22F, 0.11F, 0.22F, 48, 88, 128, light);
        drawBox(vc, mat, norm, -0.16F, 0.11F, -0.16F, 0.16F, 0.145F, 0.16F, 185, 224, 245, light);
        // 发光极寒核心
        int glow = 0x00F000F0;
        drawBox(vc, mat, norm, -0.08F, 0.145F, -0.08F, 0.08F, 0.168F, 0.08F,
                armed ? 90 : 120, armed ? 235 : 210, 255, glow);
    }

    private static void drawBox(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                int r, int g, int b, int light) {
        // Top
        quad(vc, mat, norm, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, r, g, b, light);
        // Bottom
        quad(vc, mat, norm, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, (int)(r*0.65f), (int)(g*0.65f), (int)(b*0.65f), light);
        // North (-Z)
        quad(vc, mat, norm, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, 0, 0, -1, (int)(r*0.82f), (int)(g*0.82f), (int)(b*0.82f), light);
        // South (+Z)
        quad(vc, mat, norm, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, 0, 0, 1, (int)(r*0.88f), (int)(g*0.88f), (int)(b*0.88f), light);
        // West (-X)
        quad(vc, mat, norm, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, -1, 0, 0, (int)(r*0.76f), (int)(g*0.76f), (int)(b*0.76f), light);
        // East (+X)
        quad(vc, mat, norm, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, 1, 0, 0, (int)(r*0.92f), (int)(g*0.92f), (int)(b*0.92f), light);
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
