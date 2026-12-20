package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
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
 * 真菌邪教徒 3D 模型（重制版：立体厚兜帽帽檐 + 裂纹骨质半面具 + 村民长鼻 + 分叉破旧长袍下摆
 * + 双肩肉质菌丝与触须 + 腰间发光紫瓶 + 铁锈撬棍 + 镂空框架发光孢子诱饵提灯）。
 */
public class FungalCultistModel extends EntityModel<FungalCultistEntity> {

    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(FIBMod.MOD_ID, "fungal_cultist"), "main");

    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;

    public FungalCultistModel(ModelPart root) {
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

        // 头部（深红兜帽 + 立体前探帽檐 + 裂纹骨质半面具 + 村民长鼻）
        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F, CubeDeformation.NONE),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        head.addOrReplaceChild("hood_rim",
                CubeListBuilder.create()
                        .texOffs(32, 0).addBox(-4.2F, -10.3F, -5.0F, 8.0F, 4.0F, 2.0F, new CubeDeformation(0.25F)),
                PartPose.ZERO);
        head.addOrReplaceChild("bone_mask",
                CubeListBuilder.create()
                        .texOffs(54, 0).addBox(-3.5F, -7.2F, -4.6F, 7.0F, 5.0F, 1.0F, CubeDeformation.NONE),
                PartPose.ZERO);
        head.addOrReplaceChild("nose",
                CubeListBuilder.create()
                        .texOffs(72, 0).addBox(-1.0F, -3.5F, -6.0F, 2.0F, 4.0F, 2.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 躯干 + 分叉破旧下摆 + 双肩肉质菌丝 + 上翘触须 + 腰间紫瓶
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(0, 20).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F, CubeDeformation.NONE)
                        .texOffs(32, 20).addBox(-4.3F, 10.5F, -3.2F, 4.0F, 9.0F, 6.0F, new CubeDeformation(0.1F))
                        .texOffs(32, 20).mirror().addBox(0.3F, 10.5F, -3.2F, 4.0F, 9.0F, 6.0F, new CubeDeformation(0.1F))
                        .texOffs(56, 20).addBox(-6.0F, -0.8F, -2.5F, 3.0F, 4.0F, 5.0F, CubeDeformation.NONE)
                        .texOffs(56, 20).mirror().addBox(3.0F, -0.8F, -2.5F, 3.0F, 4.0F, 5.0F, CubeDeformation.NONE)
                        .texOffs(82, 20).addBox(2.2F, 7.5F, -3.8F, 2.0F, 3.0F, 2.0F, CubeDeformation.NONE),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        body.addOrReplaceChild("left_tendril",
                CubeListBuilder.create()
                        .texOffs(76, 20).addBox(4.8F, -3.4F, -0.5F, 1.0F, 3.0F, 1.0F, CubeDeformation.NONE),
                PartPose.rotation(0.0F, 0.0F, 0.25F));
        body.addOrReplaceChild("right_tendril",
                CubeListBuilder.create()
                        .texOffs(76, 20).addBox(-5.8F, -3.4F, -0.5F, 1.0F, 3.0F, 1.0F, CubeDeformation.NONE),
                PartPose.rotation(0.0F, 0.0F, -0.25F));

        // 右臂 + 铁锈撬棍
        PartDefinition rightArm = root.addOrReplaceChild("right_arm",
                CubeListBuilder.create()
                        .texOffs(0, 40).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(-5.0F, 2.0F, 0.0F));
        rightArm.addOrReplaceChild("crowbar",
                CubeListBuilder.create()
                        .texOffs(40, 56).addBox(-1.5F, 8.2F, -6.5F, 1.0F, 2.0F, 9.0F, CubeDeformation.NONE),
                PartPose.ZERO);

        // 左臂 + 镂空框孢子诱饵提灯（外框架 + 内置发光紫核）
        PartDefinition leftArm = root.addOrReplaceChild("left_arm",
                CubeListBuilder.create()
                        .texOffs(0, 40).mirror().addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, CubeDeformation.NONE),
                PartPose.offset(5.0F, 2.0F, 0.0F));
        leftArm.addOrReplaceChild("spore_lantern",
                CubeListBuilder.create()
                        .texOffs(40, 40).addBox(-1.5F, 10.0F, -3.8F, 5.0F, 6.0F, 5.0F, CubeDeformation.NONE)
                        .texOffs(62, 40).addBox(-0.5F, 11.0F, -2.8F, 3.0F, 4.0F, 3.0F, CubeDeformation.NONE),
                PartPose.ZERO);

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
    public void setupAnim(@NotNull FungalCultistEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        this.head.yRot = netHeadYaw * ((float) Math.PI / 180.0F);
        this.head.xRot = headPitch * ((float) Math.PI / 180.0F);

        this.rightLeg.xRot = Mth.cos(limbSwing * 0.6662F) * 0.95F * limbSwingAmount;
        this.leftLeg.xRot = Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 0.95F * limbSwingAmount;

        // 默认左手前抬提着孢子提灯，右手持撬棍自然微摆
        this.rightArm.xRot = Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 0.7F * limbSwingAmount;
        this.leftArm.xRot = -0.58F + Mth.cos(limbSwing * 0.6662F) * 0.22F * limbSwingAmount;

        // 破坏设施时右手高频挥动撬棍
        if (entity.getSabotageTicks() > 0) {
            this.rightArm.xRot = -1.4F + Mth.sin(ageInTicks * 0.9F) * 0.75F;
        }
        // 投放祭品时左手高举孢子诱饵提灯
        if (entity.getOfferingTicks() > 0) {
            this.leftArm.xRot = -2.1F + Mth.sin(ageInTicks * 0.5F) * 0.15F;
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
