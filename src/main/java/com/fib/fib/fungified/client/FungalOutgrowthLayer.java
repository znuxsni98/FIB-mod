package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 精修版 Spore 风格身体菌造物渲染层（v9 精修几何 + DirectHook 直写渲染）：
 * - 右眼孢子花：严格收束至约 3.4px 贴脸尺寸（6 瓣浅粉外瓣 + 4 片暗粉内褶 + 8 根深褐红放射细蕊 + 珊瑚粉微光花芯），绝不遮挡左眼或头发
 * - 躯干去肉瘤化：移除胸口突兀大肉瘤，改为右肩与锁骨处极简贴身微孢囊
 * - 背部菌脊：沿脊柱中线自然收窄的 5 节弧形骨质脊刺 + 2 对后掠流线骨肋
 * - 右臂骨甲：紧贴右前臂外侧的 3 片叠瓦状几丁质骨板 + 肘部流线骨刺
 */
public class FungalOutgrowthLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth.png");
    private static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth_glow.png");
    private static final ResourceLocation SOUL_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth_soul.png");

    private static final float TEX_SIZE = 128.0F;
    private static final float TILE_PAD = 1.0F;
    private static final float TILE_SPAN = 30.0F;

    private static boolean loggedFirstRender = false;

    private record BoxDef(
            int uTile, int vTile,
            float bx, float by, float bz,
            float bw, float bh, float bd,
            float ox, float oy, float oz,
            float rx, float ry, float rz
    ) {}

    // 1. 右眼精细贴脸孢子花（27 盒体，1:1 原生像素比例，直径 ~3.4px）
    private static final BoxDef[] EYE_FLOWER_BOXES = new BoxDef[] {
            new BoxDef(0, 0, -1.0F, -1.0F, -0.35F, 2.0F, 2.0F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(64, 0, -0.58F, -1.15F, -0.22F, 1.16F, 1.15F, 0.34F, 0.628F, 0.168F, -0.18F, 0.24F, 0F, -1.309F),
            new BoxDef(64, 0, -0.44F, -0.68F, -0.18F, 0.88F, 0.68F, 0.28F, 1.43F, 0.383F, -0.44F, 0.44F, 0F, -1.309F),
            new BoxDef(64, 0, -0.58F, -1.15F, -0.22F, 1.16F, 1.15F, 0.34F, 0.168F, 0.628F, -0.18F, 0.24F, 0F, -0.262F),
            new BoxDef(64, 0, -0.44F, -0.68F, -0.18F, 0.88F, 0.68F, 0.28F, 0.383F, 1.43F, -0.44F, 0.44F, 0F, -0.262F),
            new BoxDef(64, 0, -0.58F, -1.15F, -0.22F, 1.16F, 1.15F, 0.34F, -0.46F, 0.46F, -0.18F, 0.24F, 0F, 0.785F),
            new BoxDef(64, 0, -0.44F, -0.68F, -0.18F, 0.88F, 0.68F, 0.28F, -1.047F, 1.047F, -0.44F, 0.44F, 0F, 0.785F),
            new BoxDef(64, 0, -0.58F, -1.15F, -0.22F, 1.16F, 1.15F, 0.34F, -0.628F, -0.168F, -0.18F, 0.24F, 0F, 1.833F),
            new BoxDef(64, 0, -0.44F, -0.68F, -0.18F, 0.88F, 0.68F, 0.28F, -1.43F, -0.383F, -0.44F, 0.44F, 0F, 1.833F),
            new BoxDef(64, 0, -0.58F, -1.15F, -0.22F, 1.16F, 1.15F, 0.34F, -0.168F, -0.628F, -0.18F, 0.24F, 0F, 2.88F),
            new BoxDef(64, 0, -0.44F, -0.68F, -0.18F, 0.88F, 0.68F, 0.28F, -0.383F, -1.43F, -0.44F, 0.44F, 0F, 2.88F),
            new BoxDef(64, 0, -0.58F, -1.15F, -0.22F, 1.16F, 1.15F, 0.34F, 0.46F, -0.46F, -0.18F, 0.24F, 0F, 3.927F),
            new BoxDef(64, 0, -0.44F, -0.68F, -0.18F, 0.88F, 0.68F, 0.28F, 1.047F, -1.047F, -0.44F, 0.44F, 0F, 3.927F),
            new BoxDef(96, 0, -0.38F, -0.82F, -0.16F, 0.76F, 0.82F, 0.26F, 0.297F, 0.297F, -0.36F, 0.32F, 0F, -0.785F),
            new BoxDef(96, 0, -0.38F, -0.82F, -0.16F, 0.76F, 0.82F, 0.26F, -0.297F, 0.297F, -0.36F, 0.32F, 0F, 0.785F),
            new BoxDef(96, 0, -0.38F, -0.82F, -0.16F, 0.76F, 0.82F, 0.26F, -0.297F, -0.297F, -0.36F, 0.32F, 0F, 2.356F),
            new BoxDef(96, 0, -0.38F, -0.82F, -0.16F, 0.76F, 0.82F, 0.26F, 0.297F, -0.297F, -0.36F, 0.32F, 0F, 3.927F),
            new BoxDef(0, 32, -0.14F, -1.12F, -0.14F, 0.28F, 1.12F, 0.26F, 0.295F, 0.052F, -0.58F, 0.18F, 0F, -1.396F),
            new BoxDef(0, 32, -0.14F, -0.9F, -0.14F, 0.28F, 0.9F, 0.26F, 0.172F, 0.246F, -0.58F, 0.18F, 0F, -0.611F),
            new BoxDef(0, 32, -0.14F, -1.12F, -0.14F, 0.28F, 1.12F, 0.26F, -0.052F, 0.295F, -0.58F, 0.18F, 0F, 0.175F),
            new BoxDef(0, 32, -0.14F, -0.9F, -0.14F, 0.28F, 0.9F, 0.26F, -0.246F, 0.172F, -0.58F, 0.18F, 0F, 0.96F),
            new BoxDef(0, 32, -0.14F, -1.12F, -0.14F, 0.28F, 1.12F, 0.26F, -0.295F, -0.052F, -0.58F, 0.18F, 0F, 1.745F),
            new BoxDef(0, 32, -0.14F, -0.9F, -0.14F, 0.28F, 0.9F, 0.26F, -0.172F, -0.246F, -0.58F, 0.18F, 0F, 2.531F),
            new BoxDef(0, 32, -0.14F, -1.12F, -0.14F, 0.28F, 1.12F, 0.26F, 0.052F, -0.295F, -0.58F, 0.18F, 0F, 3.316F),
            new BoxDef(0, 32, -0.14F, -0.9F, -0.14F, 0.28F, 0.9F, 0.26F, 0.246F, -0.172F, -0.58F, 0.18F, 0F, 4.102F),
            new BoxDef(64, 32, -0.52F, -0.52F, -0.78F, 1.04F, 1.04F, 0.56F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(64, 32, -0.34F, -0.34F, -0.96F, 0.68F, 0.68F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0.39F)
    };

    // 2. 右肩与锁骨贴身微孢囊（替代胸口大肉瘤，不挡服装主视觉）
    private static final BoxDef[] SHOULDER_NODULE_BOXES = new BoxDef[] {
            new BoxDef(32, 32, -0.9F, -0.5F, -0.8F, 1.8F, 0.9F, 1.8F, -3.3F, 0.35F, 0.2F, 0F, 0F, -0.18F),
            new BoxDef(96, 32, -0.55F, -0.45F, -0.55F, 1.1F, 0.85F, 1.1F, -3.55F, -0.05F, -0.35F, 0.12F, 0F, -0.22F),
            new BoxDef(96, 32, -0.42F, -0.38F, -0.42F, 0.84F, 0.72F, 0.84F, -2.55F, 0.65F, -1.75F, 0.18F, 0.15F, 0F),
            new BoxDef(32, 0,  -0.55F, -0.9F, -0.35F, 1.1F, 1.1F, 0.7F, -3.85F, 0.4F, 0.65F, -0.28F, 0.25F, -0.45F)
    };

    // 3. 背部流线型弧形菌脊与后掠骨肋（沿脊柱自上而下自然收尖，贴合背部轮廓）
    private static final BoxDef[] DORSAL_SPINES_BOXES = new BoxDef[] {
            // 脊柱中线 5 节弧形骨刺（颈后最大 -> 腰部渐细）
            new BoxDef(32, 32, -0.65F, -0.6F, 0.0F, 1.3F, 1.4F, 1.1F, 0F, 1.1F, 1.85F, 0.28F, 0F, 0F),
            new BoxDef(32, 0,  -0.42F, -0.5F, 0.6F, 0.84F, 0.95F, 2.0F, 0F, 1.1F, 1.85F, 0.42F, 0F, 0F),
            new BoxDef(32, 32, -0.58F, -0.55F, 0.0F, 1.16F, 1.3F, 1.0F, 0F, 3.1F, 1.9F, 0.20F, 0F, 0F),
            new BoxDef(32, 0,  -0.38F, -0.45F, 0.55F, 0.76F, 0.88F, 1.85F, 0F, 3.1F, 1.9F, 0.34F, 0F, 0F),
            new BoxDef(32, 32, -0.50F, -0.5F, 0.0F, 1.0F, 1.2F, 0.9F, 0F, 5.1F, 1.92F, 0.12F, 0F, 0F),
            new BoxDef(32, 0,  -0.34F, -0.4F, 0.5F, 0.68F, 0.78F, 1.55F, 0F, 5.1F, 1.92F, 0.24F, 0F, 0F),
            new BoxDef(32, 32, -0.42F, -0.45F, 0.0F, 0.84F, 1.05F, 0.8F, 0F, 7.0F, 1.92F, 0.05F, 0F, 0F),
            new BoxDef(32, 0,  -0.28F, -0.35F, 0.45F, 0.56F, 0.66F, 1.25F, 0F, 7.0F, 1.92F, 0.16F, 0F, 0F),
            new BoxDef(32, 0,  -0.24F, -0.3F, 0.0F, 0.48F, 0.6F, 0.95F, 0F, 8.7F, 1.92F, 0.08F, 0F, 0F),
            // 上背左右对称后掠流线骨肋（紧贴肩胛外扩）
            new BoxDef(32, 0,  -0.32F, -0.38F, 0.0F, 0.64F, 0.76F, 2.3F, -1.9F, 1.9F, 1.85F, 0.32F, -0.42F, -0.18F),
            new BoxDef(32, 0,  -0.32F, -0.38F, 0.0F, 0.64F, 0.76F, 2.3F,  1.9F, 1.9F, 1.85F, 0.32F,  0.42F,  0.18F),
            // 中背次级后掠短肋
            new BoxDef(32, 0,  -0.26F, -0.32F, 0.0F, 0.52F, 0.64F, 1.7F, -1.65F, 4.3F, 1.9F, 0.20F, -0.34F, -0.12F),
            new BoxDef(32, 0,  -0.26F, -0.32F, 0.0F, 0.52F, 0.64F, 1.7F,  1.65F, 4.3F, 1.9F, 0.20F,  0.34F,  0.12F),
            // 脊柱缝隙微光孢点（克制点缀，避免大块高亮）
            new BoxDef(96, 32, -0.28F, -0.28F, -0.2F, 0.56F, 0.56F, 0.5F, 0F, 2.1F, 2.15F, 0F, 0F, 0F),
            new BoxDef(96, 32, -0.24F, -0.24F, -0.2F, 0.48F, 0.48F, 0.45F, 0F, 4.1F, 2.15F, 0F, 0F, 0F)
    };

    // 4. 右前臂叠瓦状几丁质骨板 + 肘部流线骨刺
    private static final BoxDef[] ARM_CHITIN_BOXES = new BoxDef[] {
            new BoxDef(32, 32, -0.45F, -1.2F, -1.1F, 0.65F, 2.4F, 2.2F, -2.15F, 3.2F, 0.0F, 0F, 0F, -0.06F),
            new BoxDef(32, 0,  -0.42F, -1.3F, -1.0F, 0.58F, 2.5F, 2.0F, -2.35F, 5.2F, 0.05F, 0F, 0F, -0.10F),
            new BoxDef(32, 0,  -0.36F, -1.1F, -0.85F, 0.50F, 2.1F, 1.7F, -2.25F, 7.2F, 0.05F, 0F, 0F, -0.06F),
            // 肘部后掠流线骨刺
            new BoxDef(32, 0,  -0.30F, -0.35F, 0.0F, 0.60F, 0.70F, 1.85F, -1.95F, 4.6F, 1.55F, 0.25F, -0.24F, 0F),
            new BoxDef(96, 32, -0.26F, -0.26F, -0.26F, 0.52F, 0.52F, 0.52F, -2.42F, 4.2F, -0.2F, 0F, 0F, 0F)
    };

    public FungalOutgrowthLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        renderOutgrowths(this.getParentModel(), poseStack, buffer, packedLight, player, ageInTicks);
    }

    public static void renderOutgrowths(
            PlayerModel<AbstractClientPlayer> model,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float ageInTicks
    ) {
        if (player != net.minecraft.client.Minecraft.getInstance().player) return;
        if (player.isSpectator() || player.isInvisible()) return;
        int stage = ClientFungifiedState.getStage();
        if (stage <= 0) return;

        float stability = ClientFungifiedState.getStability();
        boolean feral = ClientFungifiedState.isFeral();
        boolean soulSurge = !feral && stability <= 35.0F;
        float instab = ClientFungifiedState.getInstabilityRatio();

        if (!loggedFirstRender) {
            loggedFirstRender = true;
            FIBMod.LOGGER.info(
                    "[FIBMod] FungalOutgrowthLayer(v9 Refined) first render: stage={}, stability={}, feral={}",
                    stage, stability, feral
            );
        }

        // 柔和自然的呼吸待机动画
        float freq = feral ? 0.28F : (0.095F + instab * 0.08F);
        float breath = Mth.sin(ageInTicks * freq);
        float breathLag = Mth.cos(ageInTicks * freq * 0.85F);
        float eyeScaleXY = (stage == 1 && !feral ? 0.84F : (0.94F + 0.08F * instab)) * (1.0F + (0.032F + 0.025F * instab) * breath);
        float eyeScaleZ = (stage == 1 && !feral ? 0.84F : (0.94F + 0.08F * instab)) * (1.0F + (0.055F + 0.040F * instab) * breath);
        float shoulderScale = Mth.clamp(0.85F + stage * 0.04F, 0.85F, 1.05F) * (1.0F + 0.035F * breath);
        float backScale = Mth.clamp(0.84F + stage * 0.045F, 0.84F, 1.06F) * (1.0F + 0.028F * breath);
        float armScale = 1.0F + 0.022F * breath;

        float dorsalXRot = -0.028F * breath;
        float dorsalZRot = 0.014F * breathLag;

        boolean showEye = stage >= 1 || feral;
        boolean showDorsal = stage >= 2 || feral || stability < 75.0F;
        boolean showArm = stage >= 3 || feral || stability < 55.0F;

        // Pass 1：实体主贴图
        VertexConsumer baseVc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        renderAllParts(
                model, poseStack, baseVc, packedLight, 1.0F, false,
                showEye, showDorsal, showArm,
                eyeScaleXY, eyeScaleZ, shoulderScale, backScale, armScale, dorsalXRot, dorsalZRot
        );

        // Pass 2：克制柔和的自发光/灵魂脉动（仅花芯与微光孢点发光）
        float glowAlpha = soulSurge
                ? (0.52F + 0.36F * (0.5F + 0.5F * Mth.sin(ageInTicks * 0.32F)))
                : (0.40F + 0.28F * (0.5F + 0.5F * breath));
        VertexConsumer glowVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(soulSurge ? SOUL_TEXTURE : GLOW_TEXTURE));
        renderAllParts(
                model, poseStack, glowVc, 0xF000F0, glowAlpha, true,
                showEye, showDorsal, showArm,
                eyeScaleXY, eyeScaleZ, shoulderScale, backScale, armScale, dorsalXRot, dorsalZRot
        );
    }

    private static void renderAllParts(
            PlayerModel<AbstractClientPlayer> model,
            PoseStack poseStack,
            VertexConsumer vc,
            int light,
            float alpha,
            boolean emissiveOnly,
            boolean showEye,
            boolean showDorsal,
            boolean showArm,
            float eyeXY,
            float eyeZ,
            float shoulderScale,
            float backScale,
            float armScale,
            float dorsalXRot,
            float dorsalZRot
    ) {
        if (showEye) {
            poseStack.pushPose();
            model.head.translateAndRotate(poseStack);
            // 精准贴合玩家右眼窝（不越过鼻梁、不糊左眼）
            poseStack.translate(-2.0F / 16.0F, -2.95F / 16.0F, -4.06F / 16.0F);
            poseStack.scale(eyeXY, eyeXY, eyeZ);
            renderBoxes(poseStack, vc, light, alpha, emissiveOnly, EYE_FLOWER_BOXES);
            poseStack.popPose();
        }

        poseStack.pushPose();
        model.body.translateAndRotate(poseStack);

        poseStack.pushPose();
        poseStack.scale(shoulderScale, shoulderScale, shoulderScale);
        renderBoxes(poseStack, vc, light, alpha, emissiveOnly, SHOULDER_NODULE_BOXES);
        poseStack.popPose();

        if (showDorsal) {
            poseStack.pushPose();
            poseStack.scale(backScale, backScale, backScale);
            if (dorsalZRot != 0.0F) poseStack.mulPose(Axis.ZP.rotation(dorsalZRot));
            if (dorsalXRot != 0.0F) poseStack.mulPose(Axis.XP.rotation(dorsalXRot));
            renderBoxes(poseStack, vc, light, alpha, emissiveOnly, DORSAL_SPINES_BOXES);
            poseStack.popPose();
        }
        poseStack.popPose();

        if (showArm) {
            poseStack.pushPose();
            model.rightArm.translateAndRotate(poseStack);
            poseStack.scale(armScale, armScale, armScale);
            renderBoxes(poseStack, vc, light, alpha, emissiveOnly, ARM_CHITIN_BOXES);
            poseStack.popPose();
        }
    }

    private static boolean hasEmissiveTile(int uTile, int vTile) {
        return vTile == 32 && (uTile == 32 || uTile == 64 || uTile == 96);
    }

    private static void renderBoxes(
            PoseStack poseStack,
            VertexConsumer vc,
            int light,
            float alpha,
            boolean emissiveOnly,
            BoxDef[] boxes
    ) {
        for (BoxDef box : boxes) {
            if (emissiveOnly && !hasEmissiveTile(box.uTile, box.vTile)) continue;

            poseStack.pushPose();
            if (box.ox != 0.0F || box.oy != 0.0F || box.oz != 0.0F) {
                poseStack.translate(box.ox / 16.0F, box.oy / 16.0F, box.oz / 16.0F);
            }
            if (box.rz != 0.0F) poseStack.mulPose(Axis.ZP.rotation(box.rz));
            if (box.ry != 0.0F) poseStack.mulPose(Axis.YP.rotation(box.ry));
            if (box.rx != 0.0F) poseStack.mulPose(Axis.XP.rotation(box.rx));

            emitBox(poseStack.last(), vc, box, light, alpha);
            poseStack.popPose();
        }
    }

    private static void emitBox(
            PoseStack.Pose last,
            VertexConsumer vc,
            BoxDef b,
            int light,
            float alpha
    ) {
        float x0 = b.bx / 16.0F;
        float y0 = b.by / 16.0F;
        float z0 = b.bz / 16.0F;
        float x1 = (b.bx + b.bw) / 16.0F;
        float y1 = (b.by + b.bh) / 16.0F;
        float z1 = (b.bz + b.bd) / 16.0F;

        float u0 = (b.uTile + TILE_PAD) / TEX_SIZE;
        float v0 = (b.vTile + TILE_PAD) / TEX_SIZE;
        float u1 = (b.uTile + TILE_PAD + TILE_SPAN) / TEX_SIZE;
        float v1 = (b.vTile + TILE_PAD + TILE_SPAN) / TEX_SIZE;

        Matrix4f pose = last.pose();
        Matrix3f norm = last.normal();

        // Front (-Z)
        emitQuad(pose, norm, vc, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, u0, v0, u1, v1, 0.0F, 0.0F, -1.0F, light, alpha);
        // Back (+Z)
        emitQuad(pose, norm, vc, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, u0, v0, u1, v1, 0.0F, 0.0F, 1.0F, light, alpha);
        // Right (-X)
        emitQuad(pose, norm, vc, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, u0, v0, u1, v1, -1.0F, 0.0F, 0.0F, light, alpha);
        // Left (+X)
        emitQuad(pose, norm, vc, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, u0, v0, u1, v1, 1.0F, 0.0F, 0.0F, light, alpha);
        // Top (-Y)
        emitQuad(pose, norm, vc, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, u0, v0, u1, v1, 0.0F, -1.0F, 0.0F, light, alpha);
        // Bottom (+Y)
        emitQuad(pose, norm, vc, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, 0.0F, 1.0F, 0.0F, light, alpha);
    }

    private static void emitQuad(
            Matrix4f pose, Matrix3f norm, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0, float v0, float u1, float v1,
            float nx, float ny, float nz,
            int light, float alpha
    ) {
        vc.vertex(pose, x0, y0, z0).color(1.0F, 1.0F, 1.0F, alpha).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
        vc.vertex(pose, x1, y1, z1).color(1.0F, 1.0F, 1.0F, alpha).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
        vc.vertex(pose, x2, y2, z2).color(1.0F, 1.0F, 1.0F, alpha).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
        vc.vertex(pose, x3, y3, z3).color(1.0F, 1.0F, 1.0F, alpha).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
    }
}
