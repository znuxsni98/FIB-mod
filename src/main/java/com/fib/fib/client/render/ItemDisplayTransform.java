package com.fib.fib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Quaternionf;

/**
 * 把 Blockbench 导出的 {@code item_display_transforms} 应用到渲染。
 *
 * <h2>为什么需要这个</h2>
 * <p>Blockbench 的「Display」面板调出来的姿态保存在 geometry 的
 * {@code item_display_transforms} 里，但 <b>GeckoLib 不读这个字段</b>，
 * 所以模型永远显示默认姿态。</p>
 *
 * <h2>为什么不能直接套用数值（重要）</h2>
 * <p>早期版本按「先 scale、再 translate、Y 取反、逐轴 mulPose」实现，
 * 结果与 Blockbench 预览对不上。查过 Minecraft 的
 * {@code ItemTransform#apply} 源码后，真实顺序是：</p>
 * <pre>
 *   poseStack.translate(tx, ty, tz);
 *   poseStack.mulPose(new Quaternionf().rotationXYZ(rx, ry, rz));
 *   poseStack.scale(sx, sy, sz);
 * </pre>
 * <ul>
 *   <li><b>translate 在最前</b>，且 translation 在反序列化时已乘过 0.0625，
 *       这里不需要再除以 16</li>
 *   <li>旋转用<b>单个四元数</b> {@code rotationXYZ}（等价于 Rz·Ry·Rx 的合成），
 *       不是依次 mulPose 三个轴——两者结果不同</li>
 *   <li><b>Y 轴不取反</b>；只有左手上下文才翻转 y 分量</li>
 * </ul>
 *
 * <h2>关于 Java 模型格式</h2>
 * <p>另有一条路是把 Blockbench 转成 Java 版模型（{@code elements}+{@code display}）
 * 直接当原版模型用。但 1.20.1 的 Java 模型 <b>element 旋转只支持 22.5° 的整数倍</b>，
 * 实测该模型里 {@code -15°} 被吸附成 {@code -22.5°}、{@code -50°} 被吸附成 {@code -45°}，
 * 精度会丢。因此仍用 Bedrock + GeckoLib，只把 display 手工应用。</p>
 */
public final class ItemDisplayTransform {

    private ItemDisplayTransform() {
    }

    /**
     * 按 Minecraft 原生 {@code ItemTransform#apply} 的顺序应用变换。
     *
     * @param translationX/Y/Z 与模型 json 中相同的数值（单位 1/16 格，内部会乘 0.0625）
     * @param rotX/Y/Z         角度制
     * @param scale            统一缩放
     * @param leftHand         是否左手（左侧会翻转 Y 旋转与 X 位移）
     */
    public static void apply(PoseStack poseStack,
                             float translationX, float translationY, float translationZ,
                             float rotX, float rotY, float rotZ,
                             float scale, boolean leftHand) {
        int sign = leftHand ? -1 : 1;

        // 1) 平移（translation 内部按 0.0625 换算成格）
        poseStack.translate(sign * translationX * 0.0625F,
                translationY * 0.0625F,
                translationZ * 0.0625F);

        // 2) 旋转：单个四元数，rotationXYZ(rx, ry, rz)
        float ry = leftHand ? -rotY : rotY;
        poseStack.mulPose(new Quaternionf().rotationXYZ(
                rotX * ((float) Math.PI / 180.0F),
                ry * ((float) Math.PI / 180.0F),
                rotZ * ((float) Math.PI / 180.0F)));

        // 3) 缩放
        poseStack.scale(scale, scale, scale);
    }

    /** 兼容旧签名的重载（默认右手）。 */
    public static void apply(PoseStack poseStack,
                             float translationX, float translationY, float translationZ,
                             float rotX, float rotY, float rotZ,
                             float scale) {
        apply(poseStack, translationX, translationY, translationZ, rotX, rotY, rotZ, scale, false);
    }

    /**
     * 呼叫器的显示变换（数据来自 {@code strike_the_caller.geo.json}）。
     */
    /**
     * 呼叫器的显示变换（数据来自 {@code strike_the_caller.geo.json}）。
     *
     * <h2>为什么手持上下文要下调 7.5</h2>
     * <p>实测发现按 json 原始数值渲染时，手持与物品栏里模型整体偏高。
     * GeckoLib 的 {@code GeoItemRenderer#preRender} 会先做
     * {@code translate(0.5, 0.51, 0.5)} 把原点从「方块角」移到「方块中心」，
     * 而 Blockbench 的 display 数值是按「模型自身原点」算的，
     * 两者基准不同，于是产生固定偏移。</p>
     *
     * <p>这里对三类上下文统一 <b>Y -= 7.5</b> 补偿（7.5 单位 ≈ 0.47 格），
     * 物品栏 GUI 单独再微调。</p>
     */
    public static void applyCaller(PoseStack poseStack, ItemDisplayContext context) {
        // 统一的手持/展示 Y 补偿
        final float handY = 3.5F - 7.5F;
        final float thirdY = 1.75F - 7.5F;
        final float groundY = 6.25F - 7.5F;
        final float fixedY = 0.0F - 7.5F;

        switch (context) {
            case FIRST_PERSON_RIGHT_HAND ->
                    apply(poseStack, 1.25F, handY, 0.0F, 0.0F, -132.0F, 14.0F, 1.0F, false);
            case FIRST_PERSON_LEFT_HAND ->
                    apply(poseStack, 1.25F, handY, 0.0F, 0.0F, 35.0F, -14.0F, 1.0F, true);
            case THIRD_PERSON_RIGHT_HAND ->
                    apply(poseStack, 0.25F, thirdY, 0.5F, -141.5F, -75.0F, -166.0F, 0.6F, false);
            case THIRD_PERSON_LEFT_HAND ->
                    apply(poseStack, 0.25F, thirdY, 0.5F, -141.5F, 100.0F, 166.0F, 0.6F, true);
            // GUI：物品栏图标单独处理，向下与向左微调居中，避免偏右上角
            case GUI ->
                    apply(poseStack, -1.25F, -5.5F, 0.0F, -146.99F, -51.37F, -134.1F, 0.82F, false);
            case GROUND ->
                    apply(poseStack, 0.0F, groundY, 0.0F, 0.0F, 0.0F, 0.0F, 0.8F, false);
            case FIXED ->
                    apply(poseStack, -0.25F, fixedY, -1.5F, 0.0F, 90.0F, 0.0F, 1.0F, false);
            default -> {
                // 其它上下文不处理
            }
        }
    }

    /**
     * 碳化木堆的显示变换（数据来自两块 geometry 的 item_display_transforms）。
     *
     * @param large 是否大堆
     */
    public static void applyWoodPile(PoseStack poseStack, ItemDisplayContext context, boolean large) {
        if (large) {
            switch (context) {
                case GUI -> apply(poseStack, 0.0F, 1.0F, 0.0F, 22.5F, -20.0F, 0.0F, 0.7F, false);
                case FIRST_PERSON_RIGHT_HAND -> apply(poseStack, 0.0F, 4.0F, -0.25F, 0.0F, 75.0F, 0.0F, 0.6F, false);
                case FIRST_PERSON_LEFT_HAND -> apply(poseStack, 0.0F, 4.0F, -0.25F, 0.0F, 75.0F, 0.0F, 0.6F, true);
                case THIRD_PERSON_RIGHT_HAND -> apply(poseStack, 0.0F, 2.5F, -0.25F, 0.0F, 75.0F, 0.0F, 0.3F, false);
                case THIRD_PERSON_LEFT_HAND -> apply(poseStack, 0.0F, 2.5F, -0.25F, 0.0F, 75.0F, 0.0F, 0.3F, true);
                case GROUND -> apply(poseStack, 0.0F, 4.25F, 0.0F, 0.0F, 0.0F, 0.0F, 0.5F, false);
                case FIXED -> apply(poseStack, 0.0F, 3.25F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, false);
                default -> { }
            }
        } else {
            switch (context) {
                case GUI -> apply(poseStack, 0.0F, 1.75F, 0.0F, 22.5F, -75.0F, 0.0F, 0.8F, false);
                case FIRST_PERSON_RIGHT_HAND -> apply(poseStack, 0.0F, 3.75F, 0.0F, 0.0F, -180.0F, 0.0F, 0.6F, false);
                case FIRST_PERSON_LEFT_HAND -> apply(poseStack, 0.0F, 3.75F, 0.0F, 0.0F, -180.0F, 0.0F, 0.6F, true);
                case THIRD_PERSON_RIGHT_HAND -> apply(poseStack, 0.0F, 2.5F, 0.0F, 0.0F, -180.0F, 0.0F, 0.4F, false);
                case THIRD_PERSON_LEFT_HAND -> apply(poseStack, 0.0F, 2.5F, 0.0F, 0.0F, -180.0F, 0.0F, 0.4F, true);
                case GROUND -> apply(poseStack, 0.0F, 4.25F, 0.0F, 0.0F, 0.0F, 0.0F, 0.5F, false);
                case FIXED -> apply(poseStack, 0.0F, 3.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, false);
                default -> { }
            }
        }
    }
}