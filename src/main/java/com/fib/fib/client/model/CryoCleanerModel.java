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
 * 清理者 3D 模型（村民体型比例 + 黄色防护服 + 防毒面具 + 背部双液氮罐 + 手持低温喷射器 + 腰间冰冻手雷）。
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

        // 头部（村民比例 8x10x8 + 防毒面具 + 双侧滤毒罐）
        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, CubeDeformation.NONE),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        head.addOrReplaceChild("respirator",
                CubeListBuilder.create()
                        .texOffs(32, 0).addBox(-2.0F, -4.0F, -6.5F, 4.0F, 4.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(48, 0).addBox(-4.2F, -3.5F, -5.8F, 2.0F, 3.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(48, 0).addBox(2.2F, -3.5F, -5.8F, 2.0F, 3.0F, 3.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 躯干 + 背部双液氮罐 + 顶部阀门 + 腰间冰冻手雷
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(0, 20).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F, CubeDeformation.NONE),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        body.addOrReplaceChild("cryo_tanks",
                CubeListBuilder.create()
                        .texOffs(32, 20).addBox(-3.5F, 1.0F, 3.0F, 3.0F, 10.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(32, 20).addBox(0.5F, 1.0F, 3.0F, 3.0F, 10.0F, 3.0F, CubeDeformation.NONE)
                        .texOffs(46, 20).addBox(-3.0F, -1.0F, 3.5F, 6.0F, 2.0F, 2.0F, CubeDeformation.NONE)
                        .texOffs(46, 26).addBox(2.5F, 8.5F, -3.8F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE)
                        .texOffs(46, 26).addBox(-4.5F, 8.5F, -3.8F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 右臂 + 手持工业低温喷射器
        PartDefinition rightArm = root.addOrReplaceChild("right_arm",
                CubeListBuilder.create()
                        .texOffs(0, 40).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(-5.0F, 2.0F, 0.0F));
        rightArm.addOrReplaceChild("cryo_thrower",
                CubeListBuilder.create()
                        .texOffs(40, 40).addBox(-2.5F, 6.5F, -7.5F, 4.0F, 5.0F, 8.0F, CubeDeformation.NONE)
                        .texOffs(66, 40).addBox(-2.0F, 7.2F, -14.0F, 3.0F, 3.0F, 7.0F, CubeDeformation.NONE)
                        .texOffs(66, 52).addBox(-1.5F, 11.2F, -6.0F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 左臂
        root.addOrReplaceChild("left_arm",
                CubeListBuilder.create()
                        .texOffs(0, 40).mirror().addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(5.0F, 2.0F, 0.0F));

        // 双腿
        root.addOrReplaceChild("right_leg",
                CubeListBuilder.create()
                        .texOffs(18, 40).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(-2.0F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg",
                CubeListBuilder.create()
                        .texOffs(18, 40).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(2.0F, 12.0F, 0.0F));

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(@NotNull CryoCleanerEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        this.head.yRot = netHeadYaw * ((float) Math.PI / 180.0F);
        this.head.xRot = headPitch * ((float) Math.PI / 180.0F);

        this.rightLeg.xRot = Mth.cos(limbSwing * 0.6662F) * 1.1F * limbSwingAmount;
        this.leftLeg.xRot = Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 1.1F * limbSwingAmount;

        boolean aiming = entity.isSpraying() || entity.isCleaning();
        if (aiming) {
            // 双手持枪平举瞄准，附带微弱喷射震动
            float shake = Mth.sin(ageInTicks * 1.6F) * 0.03F;
            this.rightArm.xRot = -1.25F + head.xRot * 0.6F + shake;
            this.rightArm.yRot = 0.15F;
            this.leftArm.xRot = -1.15F + head.xRot * 0.6F - shake;
            this.leftArm.yRot = -0.35F;
        } else {
            this.rightArm.xRot = -0.55F + Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 0.25F * limbSwingAmount;
            this.rightArm.yRot = 0.10F;
            this.leftArm.xRot = Mth.cos(limbSwing * 0.6662F) * 0.7F * limbSwingAmount;
            this.leftArm.yRot = 0.0F;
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
