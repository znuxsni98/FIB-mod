package com.fib.fib.client.render.entity;

import com.fib.fib.client.model.NukeModel;
import com.fib.fib.init.entity.custom.NukeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * 核弹实体渲染器。
 *
 * <h2>为什么之前「怎么调都躺着」</h2>
 * <p>有三个互不相干的旋转变换叠在同一个模型上，旧代码只处理了其中一个：</p>
 * <ol>
 *   <li><b>GeckoLib 内建</b>：{@code GeoEntityRenderer#applyRotations} 对每个实体执行
 *       {@code mulPose(Axis.YP, 180f - rotationYaw)}（已反汇编确认）；</li>
 *   <li><b>导出动画自带</b>：{@code nuke.animation.json} 的 {@code 整体} 骨架恒有
 *       {@code rotation.z = 90}，外加 {@code position.x = -5.5}；</li>
 *   <li><b>旧 preRender</b>：{@code Ry(180)} + {@code Rz(-90)}。</li>
 * </ol>
 * <p>yaw = 0 时三者相乘的净结果是 <b>{@code Rz(180)}</b>，把弹头
 * （模型 <b>+X</b> 端）从「朝下」转成了「朝 -X」—— 就是截图里那种横躺的样子。
 * 问题不在某个角度写错，而在于没人把这三笔账算平。</p>
 *
 * <h2>现在：把 GeckoLib 那一层整个接管掉</h2>
 * <p>{@link #applyRotations} 被完全重写、<b>不调用 super</b>。于是
 * {@code Ry(180 - yaw)} 这一项直接消失，只剩我们自己的一层，账目就干净了，
 * 而且与 yaw 解耦（核弹是轴对称旋转体，绕竖轴转多少度看起来都一样）。</p>
 *
 * <h2>矩阵顺序（最容易错的一步）</h2>
 * <p>GeckoLib 的调用顺序是 {@code preRender} → {@code applyRotations} → 骨骼递归，
 * 而 {@code PoseStack} 是<b>后乘</b>（{@code M = M · X}）：</p>
 * <pre>
 *   M = T_高度 · S · T_居中 · Rz(FLIP_Z) · M_骨骼
 * </pre>
 * <p>对顶点作用时是<b>从右往左</b>：先 {@code Rz(FLIP_Z)}，再 {@code T_居中}，
 * 再 {@code S}，最后抬高度。设 {@code C} 为动画之后的包围盒中心，
 * 希望的结果是</p>
 * <pre>
 *   final = s · Rz(P − C) + (0, H, 0)
 *         = s · (Rz(P) + t_居中) + (0, H, 0)
 *   ⟹ t_居中 = −Rz(C)
 * </pre>
 * <p>{@code FLIP_Z = 0} 时 {@code t_居中 = −C}；翻转 180° 时 {@code Rz(C) = (−Cx, −Cy, Cz)}，
 * 于是 X/Y 反号、Z 不变。这段判断已经写在代码里，</p>
 * <p><b>不要</b>再按直觉一律写成 {@code −C/16} 或一律写成 {@code +C/16}.</p>
 *
 * <h2>动画之后的包围盒</h2>
 * <p>{@code 整体} 施加的是绕 pivot {@code (5.66667, 8, 0)} 的 {@code Rz(+90)}，
 * 加上 {@code position.x = -5.5}。注意 GeckoLib 的
 * {@code RenderUtils#translateMatrixToBone} 对 X 取负（{@code fneg}），
 * 所以 {@code -5.5} 的实际位移是 <b>{@code +5.5}</b>。原始包围盒
 * {@code X[-30.5,39] Y[0,20.95] Z[-26.47,9.59]} 过一遍即得：</p>
 * <pre>
 *   x' = −y + 19.1667          → X' ∈ [−1.78, 19.17]   中心  8.6928
 *   y' =  x +  2.3333          → Y' ∈ [−28.17, 41.33]  中心  6.5833  ← 长轴
 *   z' =  z                    → Z' ∈ [−26.47,  9.59]  中心 −8.4372
 * </pre>
 * <p><b>动画跑起来之后弹头朝 +Y'、弹体沿 Y' 躺平</b>。
 * 而 {@code 整体} 的 {@code Rz(+90)} 本身已经把这个 {@code +X} 端转到了 {@code −Y}
 * （见 {@link #FLIP_Z} 的说明），所以<b>默认不需要再翻转</b>。
 * 这三个中心值是「动画之后」的，不是 geo 文件里的原始中心；改动画或改 geo 必须重算。</p>
 *
 * <h2>自转从哪来</h2>
 * <p><b>动画自己就带自转，渲染器不要再加一层。</b>
 * {@code nuke.animation.json} 的 {@code 扇叶} 骨架在 2.44 秒内从 {@code 0°} 转到
 * {@code -620°}（绕模型长轴），这就是弹体翻滚的来源。
 * 之前这里额外加过一层 {@code Ry(自转)}，与动画叠加成两倍转速，已删除。</p>
 *
 * <h2>尺寸</h2>
 * <p>竖直后高 {@code 69.5/16 × 0.84 ≈ 3.65} 格、宽 {@code 36.06/16 × 0.84 ≈ 1.89} 格，
 * 与碰撞箱（1.5 × 3）基本吻合。中心抬到 1.85 格，落地不会插进地里。</p>
 */
public class NukeRenderer extends GeoEntityRenderer<NukeEntity> {

    /** 基础缩放。 */
    private static final float BASE_SCALE = 0.70F;
    /** 用户要求的额外放大。 */
    private static final float EXTRA_SCALE = 1.2F;
    private static final float SCALE = BASE_SCALE * EXTRA_SCALE;

    /** 动画之后包围盒中心（模型单位），推导见类注释。 */
    private static final float CENTER_X = 8.6928F;
    private static final float CENTER_Y = 6.5833F;
    private static final float CENTER_Z = -8.4372F;

    /**
     * 模型中心相对实体脚底的高度（格）。
     *
     * <p>竖直后总高约 {@code 69.5/16 × 0.84 ≈ 3.65} 格，中心抬到 1.85 格时
     * 上下各约 1.8 格，落地不会有一半插进地里。</p>
     */
    private static final float CENTER_HEIGHT = 1.85F;

    /**
     * 额外绕 Z 的翻转角。
     *
     * <p><b>0 = 用动画的原始姿态</b>（弹头朝下）。</p>
     *
     * <p>{@code 整体} 骨架的 {@code Rz(+90)} 绕 pivot 旋转后，模型 <b>+X</b> 端（弹头）
     * 落到 <b>−Y</b>，也就是游戏里的「朝下」——这本来就是想要的方向。
     * 之前误加 {@code 180}，结果把弹头翻到了 {@code +Y}（朝上），
     * 成了「头朝上、尾翼朝下」的倒插姿态。</p>
     *
     * <p>需要临时反转时改这个值即可，不要动 {@code CENTER_*} 之外的东西。
     * <b>注意</b>：改它会改变「动画之后包围盒」在屏幕上的上下关系，
     * 若设成 180 需把 {@link #CENTER_Y} 同时取负才不跑偏。</p>
     */
    private static final float FLIP_Z = 0.0F;

    public NukeRenderer(EntityRendererProvider.Context context) {
        super(context, new NukeModel());
        this.shadowRadius = 1.4F;
        // 缩放放在 preRender 里与平移一起控制，这里保持 1
    }

    /**
     * 完全接管实体旋转。
     *
     * <p><b>不调用 super</b>：父类会乘 {@code Ry(180 - rotationYaw)}，
     * 那正是「方向不可控」的来源。</p>
     */
    @Override
    protected void applyRotations(NukeEntity animatable, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw, float partialTick) {
        if (Math.abs(FLIP_Z) > 0.01F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(FLIP_Z));
        }
    }

    @Override
    public void preRender(PoseStack poseStack, NukeEntity animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);

        // 1) 抬到碰撞箱中心（最外层，单位就是格）
        poseStack.translate(0.0F, CENTER_HEIGHT, 0.0F);

        // 2) 缩放（模型单位 → 格）
        poseStack.scale(SCALE, SCALE, SCALE);

        // 3) 居中。
        //    翻转角为 0 时就是 -C；翻转 180° 时 Z 不变、X/Y 反号。
        //    平移会被第 2 步的 scale 缩放，所以先除 16 换算成格。
        boolean flipped = Math.abs(FLIP_Z % 360.0F) > 0.5F;
        float sx = flipped ? 1.0F : -1.0F;
        poseStack.translate(
                 sx * CENTER_X / 16.0F,
                 sx * CENTER_Y / 16.0F,
                    -CENTER_Z / 16.0F);
    }
}
