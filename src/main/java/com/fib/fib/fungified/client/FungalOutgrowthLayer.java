package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 细致版 Spore 风格多骨骼身体菌造物渲染层（98 精细雕塑方块 + 128x128 有机着色贴图 + 全组件呼吸待机动画）：
 * - 头部（head）：右眼 12 瓣双层绽放孢子花（6 外瓣双节卷曲 + 6 内瓣交错 + 8 根精细暗红菌丝须 + 血肉眼窝基底 + 脉动花芯）
 * - 躯干（body）：中线脊椎肉脊 + 4 对三段弧形外翻骨脊板 + 4 条三节弯曲菌须 + 肩肋呼吸肉瘤与肋带包裹呼吸囊
 * - 右臂（rightArm）：三层叠瓦几丁质前臂骨甲 + 双倒钩骨刺 + 缝隙琥珀脓泡
 */
public class FungalOutgrowthLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(FIBMod.MOD_ID, "fungal_outgrowth"), "main");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth.png");
    private static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth_glow.png");
    private static final ResourceLocation SOUL_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth_soul.png");

    private final ModelPart root;
    private final ModelPart eyeFlower;
    private final ModelPart dorsalSpines;
    private final ModelPart tumorSacs;
    private final ModelPart armChitin;

    public FungalOutgrowthLayer(
            RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
            EntityModelSet modelSet
    ) {
        super(parent);
        this.root = modelSet.bakeLayer(LAYER_LOCATION);
        this.eyeFlower = this.root.getChild("eye_flower");
        this.dorsalSpines = this.root.getChild("dorsal_spines");
        this.tumorSacs = this.root.getChild("tumor_sacs");
        this.armChitin = this.root.getChild("arm_chitin");
    }

    public static LayerDefinition createLayerDefinition() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // 1. 头部右眼精细双层孢子花（相对 head 骨骼原点 [0, 24, 0]）
        PartDefinition eye = root.addOrReplaceChild("eye_flower", CubeListBuilder.create(), PartPose.ZERO);
        eye.addOrReplaceChild("eye_socket_t", CubeListBuilder.create().texOffs(0, 0).addBox(-1.2F, -1.4F, -0.35F, 2.4F, 0.8F, 0.6F), PartPose.offsetAndRotation(-2.1F, -2.8F, -4.05F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_socket_b", CubeListBuilder.create().texOffs(0, 0).addBox(-1.2F, 0.6F, -0.35F, 2.4F, 0.8F, 0.6F), PartPose.offsetAndRotation(-2.1F, -2.8F, -4.05F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_socket_l", CubeListBuilder.create().texOffs(0, 0).addBox(0.6F, -0.9F, -0.35F, 0.7F, 1.8F, 0.6F), PartPose.offsetAndRotation(-2.1F, -2.8F, -4.05F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_socket_r", CubeListBuilder.create().texOffs(0, 0).addBox(-1.4F, -0.9F, -0.35F, 0.8F, 1.8F, 0.6F), PartPose.offsetAndRotation(-2.1F, -2.8F, -4.05F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_core_base", CubeListBuilder.create().texOffs(64, 32).addBox(-0.85F, -0.85F, -0.75F, 1.7F, 1.7F, 0.8F), PartPose.offsetAndRotation(-2.1F, -2.8F, -4.05F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_core_bud", CubeListBuilder.create().texOffs(64, 32).addBox(-0.55F, -0.55F, -1.0F, 1.1F, 1.1F, 0.5F), PartPose.offsetAndRotation(-2.1F, -2.8F, -4.05F, 0.0F, 0.0F, 0.3142F));
        eye.addOrReplaceChild("eye_outer_petal_0_base", CubeListBuilder.create().texOffs(64, 0).addBox(-0.72F, -1.55F, -0.3F, 1.44F, 1.55F, 0.5F), PartPose.offsetAndRotation(-1.376F, -2.994F, -4.3F, 0.384F, 0.0F, -1.309F));
        eye.addOrReplaceChild("eye_outer_petal_0_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-0.52F, -1.15F, -0.23F, 1.04F, 1.15F, 0.46F), PartPose.offsetAndRotation(-0.023F, -3.356F, -4.7F, 0.6632F, 0.0F, -1.309F));
        eye.addOrReplaceChild("eye_outer_petal_1_base", CubeListBuilder.create().texOffs(64, 0).addBox(-0.72F, -1.55F, -0.3F, 1.44F, 1.55F, 0.5F), PartPose.offsetAndRotation(-1.906F, -3.524F, -4.3F, 0.384F, 0.0F, -0.2618F));
        eye.addOrReplaceChild("eye_outer_petal_1_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-0.52F, -1.15F, -0.23F, 1.04F, 1.15F, 0.46F), PartPose.offsetAndRotation(-1.544F, -4.877F, -4.7F, 0.6632F, 0.0F, -0.2618F));
        eye.addOrReplaceChild("eye_outer_petal_2_base", CubeListBuilder.create().texOffs(64, 0).addBox(-0.72F, -1.55F, -0.3F, 1.44F, 1.55F, 0.5F), PartPose.offsetAndRotation(-2.63F, -3.33F, -4.3F, 0.384F, 0.0F, 0.7854F));
        eye.addOrReplaceChild("eye_outer_petal_2_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-0.52F, -1.15F, -0.23F, 1.04F, 1.15F, 0.46F), PartPose.offsetAndRotation(-3.62F, -4.32F, -4.7F, 0.6632F, 0.0F, 0.7854F));
        eye.addOrReplaceChild("eye_outer_petal_3_base", CubeListBuilder.create().texOffs(64, 0).addBox(-0.72F, -1.55F, -0.3F, 1.44F, 1.55F, 0.5F), PartPose.offsetAndRotation(-2.824F, -2.606F, -4.3F, 0.384F, 0.0F, 1.8326F));
        eye.addOrReplaceChild("eye_outer_petal_3_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-0.52F, -1.15F, -0.23F, 1.04F, 1.15F, 0.46F), PartPose.offsetAndRotation(-4.177F, -2.244F, -4.7F, 0.6632F, 0.0F, 1.8326F));
        eye.addOrReplaceChild("eye_outer_petal_4_base", CubeListBuilder.create().texOffs(64, 0).addBox(-0.72F, -1.55F, -0.3F, 1.44F, 1.55F, 0.5F), PartPose.offsetAndRotation(-2.294F, -2.076F, -4.3F, 0.384F, 0.0F, 2.8798F));
        eye.addOrReplaceChild("eye_outer_petal_4_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-0.52F, -1.15F, -0.23F, 1.04F, 1.15F, 0.46F), PartPose.offsetAndRotation(-2.656F, -0.723F, -4.7F, 0.6632F, 0.0F, 2.8798F));
        eye.addOrReplaceChild("eye_outer_petal_5_base", CubeListBuilder.create().texOffs(64, 0).addBox(-0.72F, -1.55F, -0.3F, 1.44F, 1.55F, 0.5F), PartPose.offsetAndRotation(-1.57F, -2.27F, -4.3F, 0.384F, 0.0F, 3.927F));
        eye.addOrReplaceChild("eye_outer_petal_5_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-0.52F, -1.15F, -0.23F, 1.04F, 1.15F, 0.46F), PartPose.offsetAndRotation(-0.58F, -1.28F, -4.7F, 0.6632F, 0.0F, 3.927F));
        eye.addOrReplaceChild("eye_inner_petal_0", CubeListBuilder.create().texOffs(96, 0).addBox(-0.54F, -1.45F, -0.22F, 1.08F, 1.45F, 0.42F), PartPose.offsetAndRotation(-1.69F, -3.21F, -4.55F, 0.5236F, 0.0F, -0.7854F));
        eye.addOrReplaceChild("eye_inner_petal_1", CubeListBuilder.create().texOffs(96, 0).addBox(-0.54F, -1.45F, -0.22F, 1.08F, 1.45F, 0.42F), PartPose.offsetAndRotation(-2.25F, -3.36F, -4.55F, 0.5236F, 0.0F, 0.2618F));
        eye.addOrReplaceChild("eye_inner_petal_2", CubeListBuilder.create().texOffs(96, 0).addBox(-0.54F, -1.45F, -0.22F, 1.08F, 1.45F, 0.42F), PartPose.offsetAndRotation(-2.66F, -2.95F, -4.55F, 0.5236F, 0.0F, 1.309F));
        eye.addOrReplaceChild("eye_inner_petal_3", CubeListBuilder.create().texOffs(96, 0).addBox(-0.54F, -1.45F, -0.22F, 1.08F, 1.45F, 0.42F), PartPose.offsetAndRotation(-2.51F, -2.39F, -4.55F, 0.5236F, 0.0F, 2.3562F));
        eye.addOrReplaceChild("eye_inner_petal_4", CubeListBuilder.create().texOffs(96, 0).addBox(-0.54F, -1.45F, -0.22F, 1.08F, 1.45F, 0.42F), PartPose.offsetAndRotation(-1.95F, -2.24F, -4.55F, 0.5236F, 0.0F, 3.4034F));
        eye.addOrReplaceChild("eye_inner_petal_5", CubeListBuilder.create().texOffs(96, 0).addBox(-0.54F, -1.45F, -0.22F, 1.08F, 1.45F, 0.42F), PartPose.offsetAndRotation(-1.54F, -2.65F, -4.55F, 0.5236F, 0.0F, 4.4506F));
        eye.addOrReplaceChild("eye_stamen_0", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.95F, -0.2F, 0.38F, 1.95F, 0.37F), PartPose.offsetAndRotation(-1.654F, -2.863F, -4.9F, 0.2793F, 0.0F, -1.4312F));
        eye.addOrReplaceChild("eye_stamen_1", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.55F, -0.2F, 0.38F, 1.55F, 0.37F), PartPose.offsetAndRotation(-1.829F, -3.159F, -4.9F, 0.2793F, 0.0F, -0.6458F));
        eye.addOrReplaceChild("eye_stamen_2", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.95F, -0.2F, 0.38F, 1.95F, 0.37F), PartPose.offsetAndRotation(-2.163F, -3.246F, -4.9F, 0.2793F, 0.0F, 0.1396F));
        eye.addOrReplaceChild("eye_stamen_3", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.55F, -0.2F, 0.38F, 1.55F, 0.37F), PartPose.offsetAndRotation(-2.459F, -3.071F, -4.9F, 0.2793F, 0.0F, 0.925F));
        eye.addOrReplaceChild("eye_stamen_4", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.95F, -0.2F, 0.38F, 1.95F, 0.37F), PartPose.offsetAndRotation(-2.546F, -2.737F, -4.9F, 0.2793F, 0.0F, 1.7104F));
        eye.addOrReplaceChild("eye_stamen_5", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.55F, -0.2F, 0.38F, 1.55F, 0.37F), PartPose.offsetAndRotation(-2.371F, -2.441F, -4.9F, 0.2793F, 0.0F, 2.4958F));
        eye.addOrReplaceChild("eye_stamen_6", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.95F, -0.2F, 0.38F, 1.95F, 0.37F), PartPose.offsetAndRotation(-2.037F, -2.354F, -4.9F, 0.2793F, 0.0F, 3.2812F));
        eye.addOrReplaceChild("eye_stamen_7", CubeListBuilder.create().texOffs(0, 32).addBox(-0.19F, -1.55F, -0.2F, 0.38F, 1.55F, 0.37F), PartPose.offsetAndRotation(-1.741F, -2.529F, -4.9F, 0.2793F, 0.0F, 4.0666F));

        // 2. 背部 4 对三段外翻骨脊板 + 4 条三节蠕动菌须（相对 body 骨骼原点 [0, 24, 0]）
        PartDefinition dorsal = root.addOrReplaceChild("dorsal_spines", CubeListBuilder.create(), PartPose.ZERO);
        dorsal.addOrReplaceChild("spine_ridge_u", CubeListBuilder.create().texOffs(0, 0).addBox(-0.8F, -1.6F, -0.5F, 1.6F, 3.1F, 1.3F), PartPose.offsetAndRotation(0F, 2.0F, 2.0F, 0.1396F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("spine_ridge_m", CubeListBuilder.create().texOffs(0, 0).addBox(-0.7F, -1.8F, -0.5F, 1.4F, 3.6F, 1.4F), PartPose.offsetAndRotation(0F, 5.2F, 2.0F, 0.0698F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("spine_ridge_l", CubeListBuilder.create().texOffs(0, 0).addBox(-0.6F, -1.9F, -0.5F, 1.2F, 3.7F, 1.2F), PartPose.offsetAndRotation(0F, 8.8F, 2.0F, -0.0698F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("spine_r1_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.92F, -2.03F, -0.4F, 1.84F, 2.53F, 2.54F), PartPose.offsetAndRotation(1.188F, 1.7F, 2.0F, 0.5934F, -0.3142F, -0.2443F));
        dorsal.addOrReplaceChild("spine_r1_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.69F, -3.22F, -0.4F, 1.38F, 3.45F, 1.6F), PartPose.offsetAndRotation(1.488F, 0.36F, 3.2F, 0.8727F, -0.4189F, -0.384F));
        dorsal.addOrReplaceChild("spine_r1_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.414F, -2.76F, -0.4F, 0.828F, 2.99F, 1.1F), PartPose.offsetAndRotation(1.887F, -2.17F, 4.4F, 1.0821F, -0.4887F, -0.4887F));
        dorsal.addOrReplaceChild("spine_r1_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.92F, -2.03F, -0.4F, 1.84F, 2.53F, 2.54F), PartPose.offsetAndRotation(-1.188F, 1.7F, 2.0F, 0.5934F, 0.3142F, 0.2443F));
        dorsal.addOrReplaceChild("spine_r1_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.69F, -3.22F, -0.4F, 1.38F, 3.45F, 1.6F), PartPose.offsetAndRotation(-1.488F, 0.36F, 3.2F, 0.8727F, 0.4189F, 0.384F));
        dorsal.addOrReplaceChild("spine_r1_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.414F, -2.76F, -0.4F, 0.828F, 2.99F, 1.1F), PartPose.offsetAndRotation(-1.887F, -2.17F, 4.4F, 1.0821F, 0.4887F, 0.4887F));
        dorsal.addOrReplaceChild("spine_r2_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.864F, -1.876F, -0.4F, 1.728F, 2.376F, 2.288F), PartPose.offsetAndRotation(1.17F, 4.3F, 2.0F, 0.733F, -0.384F, -0.2443F));
        dorsal.addOrReplaceChild("spine_r2_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.648F, -3.024F, -0.4F, 1.296F, 3.24F, 1.6F), PartPose.offsetAndRotation(1.47F, 3.072F, 3.2F, 1.0123F, -0.4887F, -0.384F));
        dorsal.addOrReplaceChild("spine_r2_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.389F, -2.592F, -0.4F, 0.778F, 2.808F, 1.1F), PartPose.offsetAndRotation(1.87F, 0.696F, 4.4F, 1.2217F, -0.5585F, -0.4887F));
        dorsal.addOrReplaceChild("spine_r2_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.864F, -1.876F, -0.4F, 1.728F, 2.376F, 2.288F), PartPose.offsetAndRotation(-1.17F, 4.3F, 2.0F, 0.733F, 0.384F, 0.2443F));
        dorsal.addOrReplaceChild("spine_r2_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.648F, -3.024F, -0.4F, 1.296F, 3.24F, 1.6F), PartPose.offsetAndRotation(-1.47F, 3.072F, 3.2F, 1.0123F, 0.4887F, 0.384F));
        dorsal.addOrReplaceChild("spine_r2_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.389F, -2.592F, -0.4F, 0.778F, 2.808F, 1.1F), PartPose.offsetAndRotation(-1.87F, 0.696F, 4.4F, 1.2217F, 0.5585F, 0.4887F));
        dorsal.addOrReplaceChild("spine_r3_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.768F, -1.612F, -0.4F, 1.536F, 2.112F, 1.856F), PartPose.offsetAndRotation(1.14F, 6.9F, 2.0F, 0.8727F, -0.3491F, -0.2443F));
        dorsal.addOrReplaceChild("spine_r3_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.576F, -2.688F, -0.4F, 1.152F, 2.88F, 1.6F), PartPose.offsetAndRotation(1.44F, 5.864F, 3.2F, 1.1519F, -0.4538F, -0.384F));
        dorsal.addOrReplaceChild("spine_r3_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.346F, -2.304F, -0.4F, 0.691F, 2.496F, 1.1F), PartPose.offsetAndRotation(1.84F, 3.752F, 4.4F, 1.3614F, -0.5236F, -0.4887F));
        dorsal.addOrReplaceChild("spine_r3_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.768F, -1.612F, -0.4F, 1.536F, 2.112F, 1.856F), PartPose.offsetAndRotation(-1.14F, 6.9F, 2.0F, 0.8727F, 0.3491F, 0.2443F));
        dorsal.addOrReplaceChild("spine_r3_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.576F, -2.688F, -0.4F, 1.152F, 2.88F, 1.6F), PartPose.offsetAndRotation(-1.44F, 5.864F, 3.2F, 1.1519F, 0.4538F, 0.384F));
        dorsal.addOrReplaceChild("spine_r3_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.346F, -2.304F, -0.4F, 0.691F, 2.496F, 1.1F), PartPose.offsetAndRotation(-1.84F, 3.752F, 4.4F, 1.3614F, 0.5236F, 0.4887F));
        dorsal.addOrReplaceChild("spine_r4_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.656F, -1.304F, -0.4F, 1.312F, 1.804F, 1.352F), PartPose.offsetAndRotation(1.105F, 9.4F, 2.0F, 0.9774F, -0.2443F, -0.2443F));
        dorsal.addOrReplaceChild("spine_r4_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.492F, -2.296F, -0.4F, 0.984F, 2.46F, 1.6F), PartPose.offsetAndRotation(1.405F, 8.588F, 3.2F, 1.2566F, -0.3491F, -0.384F));
        dorsal.addOrReplaceChild("spine_r4_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.295F, -1.968F, -0.4F, 0.59F, 2.132F, 1.1F), PartPose.offsetAndRotation(1.805F, 6.784F, 4.4F, 1.4661F, -0.4189F, -0.4887F));
        dorsal.addOrReplaceChild("spine_r4_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.656F, -1.304F, -0.4F, 1.312F, 1.804F, 1.352F), PartPose.offsetAndRotation(-1.105F, 9.4F, 2.0F, 0.9774F, 0.2443F, 0.2443F));
        dorsal.addOrReplaceChild("spine_r4_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.492F, -2.296F, -0.4F, 0.984F, 2.46F, 1.6F), PartPose.offsetAndRotation(-1.405F, 8.588F, 3.2F, 1.2566F, 0.3491F, 0.384F));
        dorsal.addOrReplaceChild("spine_r4_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.295F, -1.968F, -0.4F, 0.59F, 2.132F, 1.1F), PartPose.offsetAndRotation(-1.805F, 6.784F, 4.4F, 1.4661F, 0.4189F, 0.4887F));
        dorsal.addOrReplaceChild("tendril_ul_s1", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(3.0F, 2.0F, 2.1F, 0.3142F, 0.3491F, 0.4189F));
        dorsal.addOrReplaceChild("tendril_ul_s2", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.45F, -0.4F, 3.0F, 0.9F, 1.0F), PartPose.offsetAndRotation(5.9F, 0.9F, 2.6F, 0.4887F, 0.5236F, 0.6981F));
        dorsal.addOrReplaceChild("tendril_ul_s3", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.28F, -0.3F, 2.0F, 0.56F, 0.6F), PartPose.offsetAndRotation(8.5F, -0.5F, 2.9F, 0.2793F, 0.3142F, 0.9076F));
        dorsal.addOrReplaceChild("tendril_ul_bulb", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F), PartPose.offsetAndRotation(9.9F, -1.5F, 2.9F, 0.0F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("tendril_ur_s1", CubeListBuilder.create().texOffs(0, 64).addBox(-3.2F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(-3.0F, 3.0F, 2.1F, 0.3142F, -0.3491F, -0.3491F));
        dorsal.addOrReplaceChild("tendril_ur_s2", CubeListBuilder.create().texOffs(0, 64).addBox(-3.0F, -0.45F, -0.4F, 3.0F, 0.9F, 1.0F), PartPose.offsetAndRotation(-5.9F, 1.9F, 2.6F, 0.4887F, -0.5236F, -0.6283F));
        dorsal.addOrReplaceChild("tendril_ur_s3", CubeListBuilder.create().texOffs(0, 64).addBox(-2.0F, -0.28F, -0.3F, 2.0F, 0.56F, 0.6F), PartPose.offsetAndRotation(-8.5F, 0.5F, 2.9F, 0.2793F, -0.3142F, -0.8378F));
        dorsal.addOrReplaceChild("tendril_ur_bulb", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F), PartPose.offsetAndRotation(-9.9F, -0.5F, 2.9F, 0.0F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("tendril_ll_s1", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(2.6F, 6.5F, 2.1F, 0.3142F, 0.3491F, 0.2094F));
        dorsal.addOrReplaceChild("tendril_ll_s2", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.45F, -0.4F, 3.0F, 0.9F, 1.0F), PartPose.offsetAndRotation(5.5F, 5.4F, 2.6F, 0.4887F, 0.5236F, 0.4887F));
        dorsal.addOrReplaceChild("tendril_ll_s3", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.28F, -0.3F, 2.0F, 0.56F, 0.6F), PartPose.offsetAndRotation(8.1F, 4.0F, 2.9F, 0.2793F, 0.3142F, 0.6981F));
        dorsal.addOrReplaceChild("tendril_lr_s1", CubeListBuilder.create().texOffs(0, 64).addBox(-3.2F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(-2.6F, 7.5F, 2.1F, 0.3142F, -0.3491F, -0.2443F));
        dorsal.addOrReplaceChild("tendril_lr_s2", CubeListBuilder.create().texOffs(0, 64).addBox(-3.0F, -0.45F, -0.4F, 3.0F, 0.9F, 1.0F), PartPose.offsetAndRotation(-5.5F, 6.4F, 2.6F, 0.4887F, -0.5236F, -0.5236F));
        dorsal.addOrReplaceChild("tendril_lr_s3", CubeListBuilder.create().texOffs(0, 64).addBox(-2.0F, -0.28F, -0.3F, 2.0F, 0.56F, 0.6F), PartPose.offsetAndRotation(-8.1F, 5.0F, 2.9F, 0.2793F, -0.3142F, -0.733F));

        // 3. 肩颈肉瘤团 + 肋侧软骨带呼吸囊（相对 body 骨骼原点 [0, 24, 0]）
        PartDefinition tumors = root.addOrReplaceChild("tumor_sacs", CubeListBuilder.create(), PartPose.ZERO);
        tumors.addOrReplaceChild("chest_lobe_main", CubeListBuilder.create().texOffs(32, 32).addBox(-1.6F, -1.5F, -1.7F, 3.1F, 3.0F, 3.4F), PartPose.offsetAndRotation(-3.0F, 1.9F, -1.2F, -0.1396F, 0.2443F, 0.2094F));
        tumors.addOrReplaceChild("chest_lobe_upper", CubeListBuilder.create().texOffs(0, 0).addBox(-1.4F, -1.3F, -1.4F, 2.7F, 2.5F, 2.9F), PartPose.offsetAndRotation(-3.8F, 0.5F, -0.2F, 0.1745F, -0.1745F, 0.3142F));
        tumors.addOrReplaceChild("chest_lobe_inner", CubeListBuilder.create().texOffs(32, 32).addBox(-0.9F, -1.1F, -0.9F, 1.8F, 2.2F, 1.9F), PartPose.offsetAndRotation(-1.3F, 2.7F, -1.8F, -0.1047F, 0.3491F, -0.1396F));
        tumors.addOrReplaceChild("chest_root_1", CubeListBuilder.create().texOffs(0, 64).addBox(-0.8F, -0.7F, -0.25F, 1.8F, 1.4F, 0.55F), PartPose.offsetAndRotation(-1.2F, 4.1F, -2.1F, 0.0F, 0.0F, -0.4887F));
        tumors.addOrReplaceChild("chest_root_2", CubeListBuilder.create().texOffs(0, 64).addBox(-0.6F, -0.8F, -0.25F, 1.2F, 1.5F, 0.55F), PartPose.offsetAndRotation(-3.4F, 3.8F, -2.1F, 0.0F, 0.0F, 0.384F));
        tumors.addOrReplaceChild("chest_pustule_1", CubeListBuilder.create().texOffs(96, 32).addBox(-0.7F, -0.7F, -0.65F, 1.3F, 1.3F, 1.25F), PartPose.offsetAndRotation(-3.1F, 1.0F, -2.6F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("chest_pustule_2", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.55F, 1.0F, 1.0F, 0.95F), PartPose.offsetAndRotation(-1.7F, 2.3F, -2.5F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("chest_pustule_3", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.5F, 1.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-4.4F, 2.1F, -1.7F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("lung_core_main", CubeListBuilder.create().texOffs(32, 32).addBox(-1.5F, -1.8F, -2.1F, 3.0F, 3.6F, 4.2F), PartPose.offsetAndRotation(3.4F, 8.3F, -0.8F, -0.1047F, -0.2443F, -0.2094F));
        tumors.addOrReplaceChild("lung_core_upper", CubeListBuilder.create().texOffs(0, 0).addBox(-1.3F, -1.5F, -1.9F, 2.7F, 2.9F, 3.9F), PartPose.offsetAndRotation(4.0F, 7.0F, 0.2F, 0.1396F, 0.1745F, -0.2793F));
        tumors.addOrReplaceChild("lung_band_1", CubeListBuilder.create().texOffs(32, 64).addBox(-1.7F, -0.4F, -2.3F, 3.4F, 0.7F, 4.6F), PartPose.offsetAndRotation(3.4F, 7.2F, -0.8F, -0.1047F, -0.2443F, -0.1745F));
        tumors.addOrReplaceChild("lung_band_2", CubeListBuilder.create().texOffs(32, 64).addBox(-1.7F, -0.4F, -2.3F, 3.4F, 0.7F, 4.6F), PartPose.offsetAndRotation(3.4F, 8.5F, -0.8F, -0.1047F, -0.2443F, -0.2094F));
        tumors.addOrReplaceChild("lung_band_3", CubeListBuilder.create().texOffs(32, 64).addBox(-1.6F, -0.4F, -2.1F, 3.1F, 0.7F, 4.2F), PartPose.offsetAndRotation(3.4F, 9.7F, -0.8F, -0.1047F, -0.2443F, -0.2443F));
        tumors.addOrReplaceChild("lung_pustule_1", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.65F, 1.2F, 1.2F, 1.25F), PartPose.offsetAndRotation(4.3F, 7.9F, -2.7F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("lung_pustule_2", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.55F, 1.0F, 1.0F, 1.05F), PartPose.offsetAndRotation(3.1F, 9.1F, -2.7F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("lung_pustule_3", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F), PartPose.offsetAndRotation(4.4F, 6.5F, 1.8F, 0.0F, 0.0F, 0.0F));

        // 4. 右前臂叠瓦几丁质骨甲 + 双骨刺（相对 rightArm 骨骼原点 [-5, 22, 0]）
        PartDefinition arm = root.addOrReplaceChild("arm_chitin", CubeListBuilder.create(), PartPose.ZERO);
        arm.addOrReplaceChild("arm_sinew_under", CubeListBuilder.create().texOffs(0, 0).addBox(-0.9F, -3.4F, -2.35F, 1.7F, 6.8F, 4.7F), PartPose.offsetAndRotation(-2.6F, 4.8F, 0.0F, 0.0F, 0.0F, 0.0524F));
        arm.addOrReplaceChild("arm_plate_upper", CubeListBuilder.create().texOffs(32, 0).addBox(-0.9F, -1.8F, -2.25F, 1.4F, 3.2F, 4.5F), PartPose.offsetAndRotation(-3.2F, 2.4F, 0.0F, 0.0F, 0.0F, 0.2443F));
        arm.addOrReplaceChild("arm_plate_mid", CubeListBuilder.create().texOffs(32, 0).addBox(-0.9F, -1.8F, -2.15F, 1.4F, 3.2F, 4.3F), PartPose.offsetAndRotation(-3.3F, 5.0F, 0.0F, 0.0F, 0.0F, 0.1047F));
        arm.addOrReplaceChild("arm_plate_wrist", CubeListBuilder.create().texOffs(32, 0).addBox(-0.8F, -1.5F, -1.95F, 1.3F, 3.0F, 3.9F), PartPose.offsetAndRotation(-3.1F, 7.5F, 0.0F, 0.0F, 0.0F, -0.1396F));
        arm.addOrReplaceChild("arm_spur_elbow_b", CubeListBuilder.create().texOffs(32, 0).addBox(-1.1F, -2.4F, -0.7F, 1.5F, 3.2F, 1.6F), PartPose.offsetAndRotation(-3.8F, 2.8F, 1.1F, 0.4189F, -0.2094F, 0.4189F));
        arm.addOrReplaceChild("arm_spur_elbow_t", CubeListBuilder.create().texOffs(32, 0).addBox(-0.9F, -2.4F, -0.4F, 1.2F, 2.8F, 1.1F), PartPose.offsetAndRotation(-4.9F, 1.0F, 1.6F, 0.6632F, -0.2793F, 0.6283F));
        arm.addOrReplaceChild("arm_spur_low", CubeListBuilder.create().texOffs(32, 0).addBox(-1.0F, -2.0F, -0.6F, 1.3F, 2.8F, 1.3F), PartPose.offsetAndRotation(-3.8F, 6.0F, 1.2F, 0.5236F, -0.1396F, 0.384F));
        arm.addOrReplaceChild("arm_seam_node_1", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.1F, 1.1F, 1.1F), PartPose.offsetAndRotation(-3.6F, 4.0F, -0.6F, 0.0F, 0.0F, 0.0F));
        arm.addOrReplaceChild("arm_seam_node_2", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.5F, 1.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-3.5F, 6.7F, -0.3F, 0.0F, 0.0F, 0.0F));

        return LayerDefinition.create(mesh, 128, 128);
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
        if (player.isSpectator() || player.isInvisible()) return;
        int stage = ClientFungifiedState.getStage();
        if (stage <= 0) return;

        float stability = ClientFungifiedState.getStability();
        boolean feral = ClientFungifiedState.isFeral();
        boolean soulSurge = !feral && stability <= 35.0F;
        float instab = ClientFungifiedState.getInstabilityRatio();

        float freq = feral ? 0.36F : (0.105F + instab * 0.13F);
        float breath = Mth.sin(ageInTicks * freq);
        float breathLag = Mth.cos(ageInTicks * freq * 0.85F);
        float breathScale = 1.0F + (0.045F + 0.050F * instab) * breath;
        float growth = Mth.clamp(0.78F + stage * 0.05F + instab * 0.22F, 0.78F, 1.18F);

        VertexConsumer baseVc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        VertexConsumer glowVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(soulSurge ? SOUL_TEXTURE : GLOW_TEXTURE));
        float glowAlpha = soulSurge
                ? (0.55F + 0.42F * (0.5F + 0.5F * Mth.sin(ageInTicks * 0.36F)))
                : (0.48F + 0.34F * (0.5F + 0.5F * breath));

        // 1. 头部右眼双层孢子花
        if (stage >= 2 || feral || stability < 75.0F) {
            poseStack.pushPose();
            this.getParentModel().head.translateAndRotate(poseStack);
            float fScale = (0.90F + 0.16F * instab) * breathScale;
            poseStack.translate(-2.1F / 16.0F, -2.8F / 16.0F, -4.05F / 16.0F);
            poseStack.scale(fScale, fScale, 1.0F + (0.08F + 0.08F * instab) * breath);
            poseStack.translate(2.1F / 16.0F, 2.8F / 16.0F, 4.05F / 16.0F);
            this.eyeFlower.render(poseStack, baseVc, packedLight, OverlayTexture.NO_OVERLAY);
            this.eyeFlower.render(poseStack, glowVc, 0xF000F0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, glowAlpha);
            poseStack.popPose();
        }

        // 2. 躯干：肩肋呼吸肉瘤囊 + 背部 4 对外翻骨脊板与 4 条菌须
        poseStack.pushPose();
        this.getParentModel().body.translateAndRotate(poseStack);

        poseStack.pushPose();
        float sacScale = growth * (1.0F + (0.065F + 0.060F * instab) * breath);
        poseStack.scale(sacScale, sacScale, sacScale);
        this.tumorSacs.render(poseStack, baseVc, packedLight, OverlayTexture.NO_OVERLAY);
        this.tumorSacs.render(poseStack, glowVc, 0xF000F0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, glowAlpha);
        poseStack.popPose();

        if (stage >= 2 || feral || stability < 70.0F) {
            this.dorsalSpines.xRot = -0.045F * breath;
            this.dorsalSpines.zRot = 0.025F * breathLag;
            poseStack.pushPose();
            float backScale = growth * breathScale;
            poseStack.scale(backScale, backScale, backScale);
            this.dorsalSpines.render(poseStack, baseVc, packedLight, OverlayTexture.NO_OVERLAY);
            this.dorsalSpines.render(poseStack, glowVc, 0xF000F0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, glowAlpha);
            poseStack.popPose();
        }
        poseStack.popPose();

        // 3. 右前臂叠瓦几丁质骨甲与双骨刺
        if (stage >= 3 || feral || stability < 55.0F) {
            poseStack.pushPose();
            this.getParentModel().rightArm.translateAndRotate(poseStack);
            float armScale = 1.0F + 0.03F * breath;
            poseStack.scale(armScale, armScale, armScale);
            this.armChitin.render(poseStack, baseVc, packedLight, OverlayTexture.NO_OVERLAY);
            this.armChitin.render(poseStack, glowVc, 0xF000F0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, glowAlpha);
            poseStack.popPose();
        }
    }

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Registration {
        @SubscribeEvent
        public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
            event.registerLayerDefinition(LAYER_LOCATION, FungalOutgrowthLayer::createLayerDefinition);
        }

        @SubscribeEvent
        public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
            for (String skin : event.getSkins()) {
                LivingEntityRenderer<? extends Player, ?> renderer = event.getSkin(skin);
                if (renderer instanceof PlayerRenderer playerRenderer) {
                    playerRenderer.addLayer(new FungalOutgrowthLayer(playerRenderer, event.getEntityModels()));
                }
            }
        }
    }
}
