package com.fib.fib.client.render.entity;

import com.fib.fib.init.entity.custom.TurretTracerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 炮塔曳光弹渲染器 —— 参考 TACZ 的 {@code EntityBulletRenderer.renderTracerAmmo}。
 *
 * <h2>TACZ 的曳光弹是怎么画的</h2>
 * <p>读 TACZ {@code ammo/308_display.json} 得到：</p>
 * <pre>
 *   "tracer_color": "#FF9999"        // 淡红曳光
 *   "tracer_size"                    // 可通过 TRACER_SIZE_OVERRIDER_KEY 覆盖
 * </pre>
 * <p>它<b>不是用粒子</b>，而是把子弹实体渲染成一段<b>沿飞行方向拉伸的发光条</b>
 * （{@code renderTracerAmmo} 里用 {@code PoseStack} 旋转对齐速度向量再画四边形）。</p>
 *
 * <h2>本实现</h2>
 * <p>同样的思路，但更省：</p>
 * <ul>
 *   <li>沿速度方向画一个<b>细长的双面四边形</b>（不是完整 3D 模型，
 *       因为 20 发/秒 × 多塔 = 上百个实体，完整模型会掉帧）；</li>
 *   <li>用 {@link RenderType#lightning()} —— 它自带<b>发光</b>且不写深度，
 *       正是曳光弹需要的"亮线"效果；</li>
 *   <li>长度按速度缩放，慢速时短、快速时长，视觉上符合"流线"直觉；</li>
 *   <li>颜色用 TACZ 的 {@code #FF9999} 同色系（暖白偏红）。</li>
 * </ul>
 */
public class TurretTracerRenderer extends EntityRenderer<TurretTracerEntity> {

    /**
     * 火箭弹独立走 Geo 渲染器（见 {@link HellfireRocketRenderer}）。
     *
     * <p>两者共用一个实体类型（{@code TURRET_TRACER}），
     * 由 {@link TurretTracerEntity#isRocket()} 这个同步字段分流 ——
     * 旧实现没有这个同步字段，客户端根本不知道哪一发是火箭弹，
     * 于是 {@code hellfire_rocket.geo.json} 永远渲染不出来。</p>
     */
    private HellfireRocketRenderer rocketRenderer;

    /** TACZ 308 弹的曳光色 {@code #FF9999}，这里略提亮到暖白黄更像机枪弹。 */
    private static final float TRACER_R = 1.00F;
    private static final float TRACER_G = 0.85F;
    private static final float TRACER_B = 0.55F;

    /** 曳光条基础宽度（格）。 */
    private static final float WIDTH = 0.055F;

    /** 曳光条长度（格），会按速度方向拉伸。 */
    private static final float LENGTH = 2.2F;

    @SuppressWarnings("deprecation")
    private static final ResourceLocation TEXTURE = TextureAtlas.LOCATION_BLOCKS;

    public TurretTracerRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
        this.rocketRenderer = new HellfireRocketRenderer(context);
    }

    @Override
    public void render(TurretTracerEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        // ---------- 火箭弹分支：交给 Geo 渲染器 ----------
        if (entity.isRocket()) {
            if (this.rocketRenderer != null) {
                this.rocketRenderer.render(entity, entityYaw, partialTick,
                        poseStack, buffer, packedLight);
            }
            return;
        }

        Vec3 vel = entity.getDeltaMovement();
        double speed = vel.length();
        if (speed < 1.0E-4D) {
            return;
        }
        Vec3 dir = vel.normalize();

        // ---------- 构造与飞行方向对齐的局部坐标系 ----------
        // up 取一个与 dir 不平行的向量做叉积，避免退化
        Vec3 up = Math.abs(dir.y) > 0.99D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(up).normalize();
        Vec3 realUp = right.cross(dir).normalize();

        poseStack.pushPose();
        // 移到实体位置（相对相机）
        poseStack.translate(0.0D, entity.getBbHeight() * 0.5D, 0.0D);

        Matrix4f m = poseStack.last().pose();
        VertexConsumer vc = buffer.getBuffer(RenderType.lightning());

        // ---------- 曳光条几何 ----------
        //
        // 【两个修正】
        // 1) 光柱必须从 -dir*len 画到 0（尾部拖在身后），
        //    旧实现从 0 画到 +dir*len，整条 2.2 格光柱<b>向前突出</b>，
        //    弹头直接插进墙壁与怪物身体里；
        // 2) 第二片四边形必须是 <b>90° 正交</b>的另一组截面，
        //    旧实现只沿 realUp 平移 0.012 格、与第一片平行，
        //    从侧面看就退化成一张纸片、近乎消失。
        //
        // 现在用 ±right 与 ±realUp 各构成一片，形成 X 形十字截面：
        // 无论从哪个角度看都至少有一片是侧对相机的。
        float len = (float) Math.min(LENGTH, 0.9D + speed * 0.10D);
        float halfW = WIDTH * 0.5F;

        // 头部在原点（弹头处），尾部在 -dir*len
        // 高亮弹（每 3 发 1 发）整体提亮并加长，形成肉眼可辨的火链节奏
        float boost = entity.isAccent() ? 1.35F : 1.0F;
        addQuad(vc, m, dir, right, halfW * boost, len, 1.00F * boost);
        addQuad(vc, m, dir, realUp, halfW * boost, len, 0.85F * boost);

        poseStack.popPose();

        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    /**
     * 沿飞行方向画一片矩形（以 dir 为轴，side 为横向）。
     *
     * <p>四个顶点：头部 +side、头部 −side、尾部 −side、尾部 +side。
     * 头部全亮、尾部渐暗，形成拖尾。</p>
     */
    private static void addQuad(VertexConsumer vc, Matrix4f m, Vec3 dir, Vec3 side,
                                float halfW, float len, float brightness) {
        float dx = (float) dir.x, dy = (float) dir.y, dz = (float) dir.z;
        float sx = (float) side.x * halfW, sy = (float) side.y * halfW, sz = (float) side.z * halfW;
        // 尾部
        float tx = -dx * len, ty = -dy * len, tz = -dz * len;

        // 头部两点（全亮）
        vertex(vc, m, sx, sy, sz,
                TRACER_R * brightness, TRACER_G * brightness, TRACER_B * brightness, 1.0F);
        vertex(vc, m, -sx, -sy, -sz,
                TRACER_R * brightness, TRACER_G * brightness, TRACER_B * brightness, 1.0F);
        // 尾部两点（渐隐）
        vertex(vc, m, tx - sx, ty - sy, tz - sz,
                TRACER_R * brightness * 0.35F, TRACER_G * brightness * 0.30F,
                TRACER_B * brightness * 0.15F, 0.0F);
        vertex(vc, m, tx + sx, ty + sy, tz + sz,
                TRACER_R * brightness * 0.35F, TRACER_G * brightness * 0.30F,
                TRACER_B * brightness * 0.15F, 0.0F);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m,
                               float x, float y, float z,
                               float r, float g, float b, float a) {
        vc.vertex(m, x, y, z)
                .color(r, g, b, a)
                .uv(0.0F, 0.0F)
                .overlayCoords(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(TurretTracerEntity entity) {
        return TEXTURE;
    }

    /** 曳光弹始终渲染（不因视锥剔除而闪断）。 */
    @Override
    public boolean shouldRender(TurretTracerEntity entity,
                                net.minecraft.client.renderer.culling.Frustum frustum,
                                double x, double y, double z) {
        return frustum.isVisible(entity.getBoundingBox().inflate(LENGTH));
    }
}
