package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.CryoCleanerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

/**
 * 清理者 3D 模型（重制版：还原黄色生化防护服、立体护目镜框+透明面罩、双侧滤毒罐、
 * 背部双液氮罐+顶阀+侧软管、腰间发光冰冻手雷、立体护膝与双手平举低温喷射器）。
 */
public class CryoCleanerModel extends EntityModel<CryoCleanerEntity> {

    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(FIBMod.MOD_ID, "cryo_cleaner"), "main");

    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;

    public CryoCleanerModel(ModelPart root) {
        this.head = root.getChild("head");
        this.body = root.getChild("body");
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.rightLeg = root.getChild("right_leg");
        this.leftLeg = root.getChild("left_leg");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // 头部（村民比例 8x10x8 + 立体护目镜框 + 防毒面具主鼻 + 双侧滤毒罐）
        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, CubeDeformation.NONE),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        head.addOrReplaceChild("visor_frame",
                CubeListBuilder.create()
                        .texOffs(32, 0).addBox(-4.0F, -7.2F, -5.2F, 8.0F, 4.0F, 2.0F, new CubeDeformation(0.25F)),
                PartPose.ZERO);
        head.addOrReplaceChild("respirator",
                CubeListBuilder.create()
                        .texOffs(56, 0).addBox(-2.0F, -4.0F, -6.6F, 4.0F, 4.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(72, 0).addBox(-4.2F, -3.5F, -5.8F, 2.0F, 3.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(72, 0).mirror().addBox(2.2F, -3.5F, -5.8F, 2.0F, 3.0F, 3.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 躯干 + 背部双液氮罐 + 顶部阀门 + 侧导气管 + 腰间双发光冰冻手雷
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(0, 20).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F, CubeDeformation.NONE),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        body.addOrReplaceChild("cryo_tanks",
                CubeListBuilder.create()
                        .texOffs(32, 20).addBox(-3.6F, 0.8F, 3.0F, 3.0F, 10.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(32, 20).addBox(0.6F, 0.8F, 3.0F, 3.0F, 10.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(48, 20).addBox(-3.0F, -1.2F, 3.5F, 6.0F, 2.0F, 2.0F, CubeDeformation.NONE)
                        .texOffs(48, 28).addBox(-4.8F, 7.5F, 2.0F, 2.0F, 4.0F, 2.0F, CubeDeformation.NONE)
                        .texOffs(48, 28).mirror().addBox(2.8F, 7.5F, 2.0F, 2.0F, 4.0F, 2.0F, CubeDeformation.NONE),
                PartPose.ZERO);
        body.addOrReplaceChild("belt_grenades",
                CubeListBuilder.create()
                        .texOffs(66, 20).addBox(1.8F, 8.8F, -4.4F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE)
                        .texOffs(66, 20).addBox(-3.8F, 8.8F, -4.4F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 右臂 + 工业低温喷射器（主体黄壳 + 提手 + 结霜方口枪管 + 副管 + 下握把）
        PartDefinition rightArm = root.addOrReplaceChild("right_arm",
                CubeListBuilder.create()
                        .texOffs(0, 40).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(-5.0F, 2.0F, 0.0F));
        rightArm.addOrReplaceChild("cryo_thrower",
                CubeListBuilder.create()
                        .texOffs(40, 56).addBox(-2.0F, -2.0F, -5.5F, 4.0F, 4.0F, 6.0F, CubeDeformation.NONE)
                        .texOffs(64, 56).addBox(-1.0F, -3.8F, -4.5F, 2.0F, 2.0F, 4.0F, CubeDeformation.NONE)
                        .texOffs(40, 72).addBox(-1.5F, -1.5F, -10.5F, 3.0F, 3.0F, 5.0F, CubeDeformation.NONE)
                        .texOffs(60, 72).addBox(-1.0F, 1.5F, -9.2F, 2.0F, 2.0F, 4.0F, CubeDeformation.NONE)
                        .texOffs(76, 72).addBox(-1.0F, 2.0F, -4.2F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE),
                PartPose.offsetAndRotation(-1.0F, 9.5F, -1.5F, 0.95F, 0.0F, 0.0F));

        // 左臂
        root.addOrReplaceChild("left_arm",
                CubeListBuilder.create()
                        .texOffs(0, 40).mirror().addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(5.0F, 2.0F, 0.0F));

        // 双腿 + 立体护膝
        PartDefinition rightLeg = root.addOrReplaceChild("right_leg",
                CubeListBuilder.create()
                        .texOffs(18, 40).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(-2.0F, 12.0F, 0.0F));
        rightLeg.addOrReplaceChild("right_kneepad",
                CubeListBuilder.create()
                        .texOffs(36, 40).addBox(-2.0F, 3.8F, -2.8F, 4.0F, 3.0F, 1.0F, new CubeDeformation(0.15F)),
                PartPose.ZERO);

        PartDefinition leftLeg = root.addOrReplaceChild("left_leg",
                CubeListBuilder.create()
                        .texOffs(18, 40).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(2.0F, 12.0F, 0.0F));
        leftLeg.addOrReplaceChild("left_kneepad",
                CubeListBuilder.create()
                        .texOffs(36, 40).mirror().addBox(-2.0F, 3.8F, -2.8F, 4.0F, 3.0F, 1.0F, new CubeDeformation(0.15F)),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(@NotNull CryoCleanerEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        this.head.yRot = netHeadYaw * ((float) Math.PI / 180.0F);
        this.head.xRot = headPitch * ((float) Math.PI / 180.0F);

        this.rightLeg.xRot = Mth.cos(limbSwing * 0.6662F) * 1.05F * limbSwingAmount;
        this.leftLeg.xRot = Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 1.05F * limbSwingAmount;

        boolean aiming = entity.isSpraying() || entity.isCleaning();
        if (aiming) {
            // 双手持枪平举瞄准，附带喷射震动
            float shake = Mth.sin(ageInTicks * 1.6F) * 0.03F;
            this.rightArm.xRot = -1.35F + head.xRot * 0.55F + shake;
            this.rightArm.yRot = 0.12F;
            this.leftArm.xRot = -1.20F + head.xRot * 0.55F - shake;
            this.leftArm.yRot = -0.38F;
        } else {
            // 待机/行进时保持双手托枪戒备姿态（不再垂向地面）
            float bob = Mth.cos(limbSwing * 0.6662F) * 0.14F * limbSwingAmount;
            this.rightArm.xRot = -0.95F + bob;
            this.rightArm.yRot = 0.14F;
            this.leftArm.xRot = -0.82F - bob;
            this.leftArm.yRot = -0.36F;
        }

        int throwTicks = entity.getThrowTicks();
        if (throwTicks > 0) {
            float progress = 1.0F - (throwTicks / 12.0F);
            this.leftArm.xRot = -2.2F + progress * 1.6F;
            this.leftArm.yRot = 0.0F;
        }
    }

    @Override
    public void renderToBuffer(@NotNull PoseStack poseStack, @NotNull VertexConsumer buffer,
                               int packedLight, int packedOverlay, float r, float g, float b, float a) {
        this.head.render(poseStack, buffer, packedLight, packedOverlay, r, g, b, a);
        this.body.render(poseStack, buffer, packedLight, packedOverlay, r, g, b, a);
        this.rightArm.render(poseStack, buffer, packedLight, packedOverlay, r, g, b, a);
        this.leftArm.render(poseStack, buffer, packedLight, packedOverlay, r, g, b, a);
        this.rightLeg.render(poseStack, buffer, packedLight, packedOverlay, r, g, b, a);
        this.leftLeg.render(poseStack, buffer, packedLight, packedOverlay, r, g, b, a);
    }
}
