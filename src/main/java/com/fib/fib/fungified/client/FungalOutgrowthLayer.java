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
 * 细致版 Spore 风格多骨骼身体菌造物渲染层（v6 渲染修复版）：
 * - 修复 1：拆分 Pass 1（实体 cutout）与 Pass 2（自发光 emissive），彻底解决连续调用 MultiBufferSource.getBuffer() 导致实体通道被冲掉的问题
 * - 修复 2：全部 98 个盒体尺寸严格 >= 1.0F（右眼孢子花以 2.6x 精细网格构建并在渲染时缩回 1/2.6），规避 MC 1.20.1 CubeDefinition Box-UV 向下取整归零坑
 * - 修复 3：1 阶感染即显现右眼孢子花与肩肋呼吸肉瘤，2 阶显现背部 4 对外翻骨脊板与菌须，3 阶显现右前臂叠瓦骨甲与双骨刺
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

    /** 右眼孢子花网格放大倍数（渲染时按 1 / EYE_BUILD_SCALE 缩回，确保所有花瓣/花蕊 Box-UV >= 1 像素） */
    private static final float EYE_BUILD_SCALE = 2.6F;
    private static final float EYE_INV_SCALE = 1.0F / EYE_BUILD_SCALE;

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

        // 1. 头部右眼精细双层孢子花（以右眼中心为原点，2.6x 网格尺寸构建）
        PartDefinition eye = root.addOrReplaceChild("eye_flower", CubeListBuilder.create(), PartPose.ZERO);
        eye.addOrReplaceChild("eye_socket_t", CubeListBuilder.create().texOffs(0, 0).addBox(-3.12F, -3.64F, -0.91F, 6.24F, 2.08F, 1.56F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_socket_b", CubeListBuilder.create().texOffs(0, 0).addBox(-3.12F, 1.56F, -0.91F, 6.24F, 2.08F, 1.56F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_socket_l", CubeListBuilder.create().texOffs(0, 0).addBox(1.56F, -2.34F, -0.91F, 1.82F, 4.68F, 1.56F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_socket_r", CubeListBuilder.create().texOffs(0, 0).addBox(-3.64F, -2.34F, -0.91F, 2.08F, 4.68F, 1.56F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_core_base", CubeListBuilder.create().texOffs(64, 32).addBox(-2.21F, -2.21F, -1.95F, 4.42F, 4.42F, 2.08F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F));
        eye.addOrReplaceChild("eye_core_bud", CubeListBuilder.create().texOffs(64, 32).addBox(-1.43F, -1.43F, -2.6F, 2.86F, 2.86F, 1.3F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.314F));
        eye.addOrReplaceChild("eye_outer_petal_0_base", CubeListBuilder.create().texOffs(64, 0).addBox(-1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F), PartPose.offsetAndRotation(1.882F, -0.504F, -0.65F, 0.384F, 0.0F, -1.309F));
        eye.addOrReplaceChild("eye_outer_petal_0_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F), PartPose.offsetAndRotation(5.4F, -1.446F, -1.69F, 0.663F, 0.0F, -1.309F));
        eye.addOrReplaceChild("eye_outer_petal_1_base", CubeListBuilder.create().texOffs(64, 0).addBox(-1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F), PartPose.offsetAndRotation(0.504F, -1.882F, -0.65F, 0.384F, 0.0F, -0.262F));
        eye.addOrReplaceChild("eye_outer_petal_1_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F), PartPose.offsetAndRotation(1.446F, -5.4F, -1.69F, 0.663F, 0.0F, -0.262F));
        eye.addOrReplaceChild("eye_outer_petal_2_base", CubeListBuilder.create().texOffs(64, 0).addBox(-1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F), PartPose.offsetAndRotation(-1.378F, -1.378F, -0.65F, 0.384F, 0.0F, 0.785F));
        eye.addOrReplaceChild("eye_outer_petal_2_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F), PartPose.offsetAndRotation(-3.952F, -3.952F, -1.69F, 0.663F, 0.0F, 0.785F));
        eye.addOrReplaceChild("eye_outer_petal_3_base", CubeListBuilder.create().texOffs(64, 0).addBox(-1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F), PartPose.offsetAndRotation(-1.882F, 0.504F, -0.65F, 0.384F, 0.0F, 1.833F));
        eye.addOrReplaceChild("eye_outer_petal_3_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F), PartPose.offsetAndRotation(-5.4F, 1.446F, -1.69F, 0.663F, 0.0F, 1.833F));
        eye.addOrReplaceChild("eye_outer_petal_4_base", CubeListBuilder.create().texOffs(64, 0).addBox(-1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F), PartPose.offsetAndRotation(-0.504F, 1.882F, -0.65F, 0.384F, 0.0F, 2.88F));
        eye.addOrReplaceChild("eye_outer_petal_4_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F), PartPose.offsetAndRotation(-1.446F, 5.4F, -1.69F, 0.663F, 0.0F, 2.88F));
        eye.addOrReplaceChild("eye_outer_petal_5_base", CubeListBuilder.create().texOffs(64, 0).addBox(-1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F), PartPose.offsetAndRotation(1.378F, 1.378F, -0.65F, 0.384F, 0.0F, 3.927F));
        eye.addOrReplaceChild("eye_outer_petal_5_tip", CubeListBuilder.create().texOffs(64, 0).addBox(-1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F), PartPose.offsetAndRotation(3.952F, 3.952F, -1.69F, 0.663F, 0.0F, 3.927F));
        eye.addOrReplaceChild("eye_inner_petal_0", CubeListBuilder.create().texOffs(96, 0).addBox(-1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F), PartPose.offsetAndRotation(1.066F, -1.066F, -1.3F, 0.524F, 0.0F, -0.785F));
        eye.addOrReplaceChild("eye_inner_petal_1", CubeListBuilder.create().texOffs(96, 0).addBox(-1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F), PartPose.offsetAndRotation(-0.39F, -1.456F, -1.3F, 0.524F, 0.0F, 0.262F));
        eye.addOrReplaceChild("eye_inner_petal_2", CubeListBuilder.create().texOffs(96, 0).addBox(-1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F), PartPose.offsetAndRotation(-1.456F, -0.39F, -1.3F, 0.524F, 0.0F, 1.309F));
        eye.addOrReplaceChild("eye_inner_petal_3", CubeListBuilder.create().texOffs(96, 0).addBox(-1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F), PartPose.offsetAndRotation(-1.066F, 1.066F, -1.3F, 0.524F, 0.0F, 2.356F));
        eye.addOrReplaceChild("eye_inner_petal_4", CubeListBuilder.create().texOffs(96, 0).addBox(-1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F), PartPose.offsetAndRotation(0.39F, 1.456F, -1.3F, 0.524F, 0.0F, 3.403F));
        eye.addOrReplaceChild("eye_inner_petal_5", CubeListBuilder.create().texOffs(96, 0).addBox(-1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F), PartPose.offsetAndRotation(1.456F, 0.39F, -1.3F, 0.524F, 0.0F, 4.451F));
        eye.addOrReplaceChild("eye_stamen_0", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -5.07F, -0.539F, 1.0F, 5.07F, 1.0F), PartPose.offsetAndRotation(1.16F, -0.164F, -2.21F, 0.279F, 0.0F, -1.431F));
        eye.addOrReplaceChild("eye_stamen_1", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -4.03F, -0.539F, 1.0F, 4.03F, 1.0F), PartPose.offsetAndRotation(0.705F, -0.933F, -2.21F, 0.279F, 0.0F, -0.646F));
        eye.addOrReplaceChild("eye_stamen_2", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -5.07F, -0.539F, 1.0F, 5.07F, 1.0F), PartPose.offsetAndRotation(-0.164F, -1.16F, -2.21F, 0.279F, 0.0F, 0.14F));
        eye.addOrReplaceChild("eye_stamen_3", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -4.03F, -0.539F, 1.0F, 4.03F, 1.0F), PartPose.offsetAndRotation(-0.933F, -0.705F, -2.21F, 0.279F, 0.0F, 0.925F));
        eye.addOrReplaceChild("eye_stamen_4", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -5.07F, -0.539F, 1.0F, 5.07F, 1.0F), PartPose.offsetAndRotation(-1.16F, 0.164F, -2.21F, 0.279F, 0.0F, 1.71F));
        eye.addOrReplaceChild("eye_stamen_5", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -4.03F, -0.539F, 1.0F, 4.03F, 1.0F), PartPose.offsetAndRotation(-0.705F, 0.933F, -2.21F, 0.279F, 0.0F, 2.496F));
        eye.addOrReplaceChild("eye_stamen_6", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -5.07F, -0.539F, 1.0F, 5.07F, 1.0F), PartPose.offsetAndRotation(0.164F, 1.16F, -2.21F, 0.279F, 0.0F, 3.281F));
        eye.addOrReplaceChild("eye_stamen_7", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -4.03F, -0.539F, 1.0F, 4.03F, 1.0F), PartPose.offsetAndRotation(0.933F, 0.705F, -2.21F, 0.279F, 0.0F, 4.067F));

        // 2. 背部 4 对三段外翻骨脊板 + 4 条三节蠕动菌须（相对 body 骨骼原点）
        PartDefinition dorsal = root.addOrReplaceChild("dorsal_spines", CubeListBuilder.create(), PartPose.ZERO);
        dorsal.addOrReplaceChild("spine_ridge_u", CubeListBuilder.create().texOffs(0, 0).addBox(-0.8F, -1.6F, -0.5F, 1.6F, 3.1F, 1.3F), PartPose.offsetAndRotation(0.0F, 2.0F, 2.0F, 0.14F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("spine_ridge_m", CubeListBuilder.create().texOffs(0, 0).addBox(-0.7F, -1.8F, -0.5F, 1.4F, 3.6F, 1.4F), PartPose.offsetAndRotation(0.0F, 5.2F, 2.0F, 0.07F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("spine_ridge_l", CubeListBuilder.create().texOffs(0, 0).addBox(-0.6F, -1.9F, -0.5F, 1.2F, 3.7F, 1.2F), PartPose.offsetAndRotation(0.0F, 8.8F, 2.0F, -0.07F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("spine_r1_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.92F, -2.03F, -0.4F, 1.84F, 2.53F, 2.54F), PartPose.offsetAndRotation(1.188F, 1.7F, 2.0F, 0.593F, -0.314F, -0.244F));
        dorsal.addOrReplaceChild("spine_r1_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.69F, -3.22F, -0.4F, 1.38F, 3.45F, 1.6F), PartPose.offsetAndRotation(1.488F, 0.36F, 3.2F, 0.873F, -0.419F, -0.384F));
        dorsal.addOrReplaceChild("spine_r1_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.76F, -0.4F, 1.0F, 2.99F, 1.1F), PartPose.offsetAndRotation(1.887F, -2.17F, 4.4F, 1.082F, -0.489F, -0.489F));
        dorsal.addOrReplaceChild("spine_r1_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.92F, -2.03F, -0.4F, 1.84F, 2.53F, 2.54F), PartPose.offsetAndRotation(-1.188F, 1.7F, 2.0F, 0.593F, 0.314F, 0.244F));
        dorsal.addOrReplaceChild("spine_r1_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.69F, -3.22F, -0.4F, 1.38F, 3.45F, 1.6F), PartPose.offsetAndRotation(-1.488F, 0.36F, 3.2F, 0.873F, 0.419F, 0.384F));
        dorsal.addOrReplaceChild("spine_r1_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.76F, -0.4F, 1.0F, 2.99F, 1.1F), PartPose.offsetAndRotation(-1.887F, -2.17F, 4.4F, 1.082F, 0.489F, 0.489F));
        dorsal.addOrReplaceChild("spine_r2_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.864F, -1.876F, -0.4F, 1.728F, 2.376F, 2.288F), PartPose.offsetAndRotation(1.17F, 4.3F, 2.0F, 0.733F, -0.384F, -0.244F));
        dorsal.addOrReplaceChild("spine_r2_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.648F, -3.024F, -0.4F, 1.296F, 3.24F, 1.6F), PartPose.offsetAndRotation(1.47F, 3.072F, 3.2F, 1.012F, -0.489F, -0.384F));
        dorsal.addOrReplaceChild("spine_r2_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.592F, -0.4F, 1.0F, 2.808F, 1.1F), PartPose.offsetAndRotation(1.87F, 0.696F, 4.4F, 1.222F, -0.558F, -0.489F));
        dorsal.addOrReplaceChild("spine_r2_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.864F, -1.876F, -0.4F, 1.728F, 2.376F, 2.288F), PartPose.offsetAndRotation(-1.17F, 4.3F, 2.0F, 0.733F, 0.384F, 0.244F));
        dorsal.addOrReplaceChild("spine_r2_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.648F, -3.024F, -0.4F, 1.296F, 3.24F, 1.6F), PartPose.offsetAndRotation(-1.47F, 3.072F, 3.2F, 1.012F, 0.489F, 0.384F));
        dorsal.addOrReplaceChild("spine_r2_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.592F, -0.4F, 1.0F, 2.808F, 1.1F), PartPose.offsetAndRotation(-1.87F, 0.696F, 4.4F, 1.222F, 0.558F, 0.489F));
        dorsal.addOrReplaceChild("spine_r3_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.768F, -1.612F, -0.4F, 1.536F, 2.112F, 1.856F), PartPose.offsetAndRotation(1.14F, 6.9F, 2.0F, 0.873F, -0.349F, -0.244F));
        dorsal.addOrReplaceChild("spine_r3_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.576F, -2.688F, -0.4F, 1.152F, 2.88F, 1.6F), PartPose.offsetAndRotation(1.44F, 5.864F, 3.2F, 1.152F, -0.454F, -0.384F));
        dorsal.addOrReplaceChild("spine_r3_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.304F, -0.4F, 1.0F, 2.496F, 1.1F), PartPose.offsetAndRotation(1.84F, 3.752F, 4.4F, 1.361F, -0.524F, -0.489F));
        dorsal.addOrReplaceChild("spine_r3_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.768F, -1.612F, -0.4F, 1.536F, 2.112F, 1.856F), PartPose.offsetAndRotation(-1.14F, 6.9F, 2.0F, 0.873F, 0.349F, 0.244F));
        dorsal.addOrReplaceChild("spine_r3_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.576F, -2.688F, -0.4F, 1.152F, 2.88F, 1.6F), PartPose.offsetAndRotation(-1.44F, 5.864F, 3.2F, 1.152F, 0.454F, 0.384F));
        dorsal.addOrReplaceChild("spine_r3_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.304F, -0.4F, 1.0F, 2.496F, 1.1F), PartPose.offsetAndRotation(-1.84F, 3.752F, 4.4F, 1.361F, 0.524F, 0.489F));
        dorsal.addOrReplaceChild("spine_r4_l_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.656F, -1.304F, -0.4F, 1.312F, 1.804F, 1.352F), PartPose.offsetAndRotation(1.105F, 9.4F, 2.0F, 0.977F, -0.244F, -0.244F));
        dorsal.addOrReplaceChild("spine_r4_l_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.296F, -0.4F, 1.0F, 2.46F, 1.6F), PartPose.offsetAndRotation(1.405F, 8.588F, 3.2F, 1.257F, -0.349F, -0.384F));
        dorsal.addOrReplaceChild("spine_r4_l_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -1.968F, -0.4F, 1.0F, 2.132F, 1.1F), PartPose.offsetAndRotation(1.805F, 6.784F, 4.4F, 1.466F, -0.419F, -0.489F));
        dorsal.addOrReplaceChild("spine_r4_r_flesh", CubeListBuilder.create().texOffs(0, 0).addBox(-0.656F, -1.304F, -0.4F, 1.312F, 1.804F, 1.352F), PartPose.offsetAndRotation(-1.105F, 9.4F, 2.0F, 0.977F, 0.244F, 0.244F));
        dorsal.addOrReplaceChild("spine_r4_r_bone1", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -2.296F, -0.4F, 1.0F, 2.46F, 1.6F), PartPose.offsetAndRotation(-1.405F, 8.588F, 3.2F, 1.257F, 0.349F, 0.384F));
        dorsal.addOrReplaceChild("spine_r4_r_bone2", CubeListBuilder.create().texOffs(32, 0).addBox(-0.5F, -1.968F, -0.4F, 1.0F, 2.132F, 1.1F), PartPose.offsetAndRotation(-1.805F, 6.784F, 4.4F, 1.466F, 0.419F, 0.489F));
        dorsal.addOrReplaceChild("tendril_ul_s1", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(3.0F, 2.0F, 2.1F, 0.314F, 0.349F, 0.419F));
        dorsal.addOrReplaceChild("tendril_ul_s2", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.5F, -0.4F, 3.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(5.9F, 0.9F, 2.6F, 0.489F, 0.524F, 0.698F));
        dorsal.addOrReplaceChild("tendril_ul_s3", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.5F, -0.5F, 2.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(8.5F, -0.5F, 2.9F, 0.279F, 0.314F, 0.908F));
        dorsal.addOrReplaceChild("tendril_ul_bulb", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F), PartPose.offsetAndRotation(9.9F, -1.5F, 2.9F, 0.0F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("tendril_ur_s1", CubeListBuilder.create().texOffs(0, 64).addBox(-3.2F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(-3.0F, 3.0F, 2.1F, 0.314F, -0.349F, -0.349F));
        dorsal.addOrReplaceChild("tendril_ur_s2", CubeListBuilder.create().texOffs(0, 64).addBox(-3.0F, -0.5F, -0.4F, 3.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-5.9F, 1.9F, 2.6F, 0.489F, -0.524F, -0.628F));
        dorsal.addOrReplaceChild("tendril_ur_s3", CubeListBuilder.create().texOffs(0, 64).addBox(-2.0F, -0.5F, -0.5F, 2.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-8.5F, 0.5F, 2.9F, 0.279F, -0.314F, -0.838F));
        dorsal.addOrReplaceChild("tendril_ur_bulb", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F), PartPose.offsetAndRotation(-9.9F, -0.5F, 2.9F, 0.0F, 0.0F, 0.0F));
        dorsal.addOrReplaceChild("tendril_ll_s1", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(2.6F, 6.5F, 2.1F, 0.314F, 0.349F, 0.209F));
        dorsal.addOrReplaceChild("tendril_ll_s2", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.5F, -0.4F, 3.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(5.5F, 5.4F, 2.6F, 0.489F, 0.524F, 0.489F));
        dorsal.addOrReplaceChild("tendril_ll_s3", CubeListBuilder.create().texOffs(0, 64).addBox(0.0F, -0.5F, -0.5F, 2.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(8.1F, 4.0F, 2.9F, 0.279F, 0.314F, 0.698F));
        dorsal.addOrReplaceChild("tendril_lr_s1", CubeListBuilder.create().texOffs(0, 64).addBox(-3.2F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F), PartPose.offsetAndRotation(-2.6F, 7.5F, 2.1F, 0.314F, -0.349F, -0.244F));
        dorsal.addOrReplaceChild("tendril_lr_s2", CubeListBuilder.create().texOffs(0, 64).addBox(-3.0F, -0.5F, -0.4F, 3.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-5.5F, 6.4F, 2.6F, 0.489F, -0.524F, -0.524F));
        dorsal.addOrReplaceChild("tendril_lr_s3", CubeListBuilder.create().texOffs(0, 64).addBox(-2.0F, -0.5F, -0.5F, 2.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-8.1F, 5.0F, 2.9F, 0.279F, -0.314F, -0.733F));

        // 3. 肩颈肉瘤团 + 肋侧软骨带呼吸囊（相对 body 骨骼原点）
        PartDefinition tumors = root.addOrReplaceChild("tumor_sacs", CubeListBuilder.create(), PartPose.ZERO);
        tumors.addOrReplaceChild("chest_lobe_main", CubeListBuilder.create().texOffs(32, 32).addBox(-1.6F, -1.5F, -1.7F, 3.1F, 3.0F, 3.4F), PartPose.offsetAndRotation(-3.0F, 1.9F, -1.2F, -0.14F, 0.244F, 0.209F));
        tumors.addOrReplaceChild("chest_lobe_upper", CubeListBuilder.create().texOffs(0, 0).addBox(-1.4F, -1.3F, -1.4F, 2.7F, 2.5F, 2.9F), PartPose.offsetAndRotation(-3.8F, 0.5F, -0.2F, 0.174F, -0.174F, 0.314F));
        tumors.addOrReplaceChild("chest_lobe_inner", CubeListBuilder.create().texOffs(32, 32).addBox(-0.9F, -1.1F, -0.9F, 1.8F, 2.2F, 1.9F), PartPose.offsetAndRotation(-1.3F, 2.7F, -1.8F, -0.105F, 0.349F, -0.14F));
        tumors.addOrReplaceChild("chest_root_1", CubeListBuilder.create().texOffs(0, 64).addBox(-0.8F, -0.7F, -0.475F, 1.8F, 1.4F, 1.0F), PartPose.offsetAndRotation(-1.2F, 4.1F, -2.1F, 0.0F, 0.0F, -0.489F));
        tumors.addOrReplaceChild("chest_root_2", CubeListBuilder.create().texOffs(0, 64).addBox(-0.6F, -0.8F, -0.475F, 1.2F, 1.5F, 1.0F), PartPose.offsetAndRotation(-3.4F, 3.8F, -2.1F, 0.0F, 0.0F, 0.384F));
        tumors.addOrReplaceChild("chest_pustule_1", CubeListBuilder.create().texOffs(96, 32).addBox(-0.7F, -0.7F, -0.65F, 1.3F, 1.3F, 1.25F), PartPose.offsetAndRotation(-3.1F, 1.0F, -2.6F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("chest_pustule_2", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.575F, 1.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-1.7F, 2.3F, -2.5F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("chest_pustule_3", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.5F, 1.0F, 1.0F, 1.0F), PartPose.offsetAndRotation(-4.4F, 2.1F, -1.7F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("lung_core_main", CubeListBuilder.create().texOffs(32, 32).addBox(-1.5F, -1.8F, -2.1F, 3.0F, 3.6F, 4.2F), PartPose.offsetAndRotation(3.4F, 8.3F, -0.8F, -0.105F, -0.244F, -0.209F));
        tumors.addOrReplaceChild("lung_core_upper", CubeListBuilder.create().texOffs(0, 0).addBox(-1.3F, -1.5F, -1.9F, 2.7F, 2.9F, 3.9F), PartPose.offsetAndRotation(4.0F, 7.0F, 0.2F, 0.14F, 0.174F, -0.279F));
        tumors.addOrReplaceChild("lung_band_1", CubeListBuilder.create().texOffs(32, 64).addBox(-1.7F, -0.55F, -2.3F, 3.4F, 1.0F, 4.6F), PartPose.offsetAndRotation(3.4F, 7.2F, -0.8F, -0.105F, -0.244F, -0.174F));
        tumors.addOrReplaceChild("lung_band_2", CubeListBuilder.create().texOffs(32, 64).addBox(-1.7F, -0.55F, -2.3F, 3.4F, 1.0F, 4.6F), PartPose.offsetAndRotation(3.4F, 8.5F, -0.8F, -0.105F, -0.244F, -0.209F));
        tumors.addOrReplaceChild("lung_band_3", CubeListBuilder.create().texOffs(32, 64).addBox(-1.6F, -0.55F, -2.1F, 3.1F, 1.0F, 4.2F), PartPose.offsetAndRotation(3.4F, 9.7F, -0.8F, -0.105F, -0.244F, -0.244F));
        tumors.addOrReplaceChild("lung_pustule_1", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.65F, 1.2F, 1.2F, 1.25F), PartPose.offsetAndRotation(4.3F, 7.9F, -2.7F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("lung_pustule_2", CubeListBuilder.create().texOffs(96, 32).addBox(-0.5F, -0.5F, -0.55F, 1.0F, 1.0F, 1.05F), PartPose.offsetAndRotation(3.1F, 9.1F, -2.7F, 0.0F, 0.0F, 0.0F));
        tumors.addOrReplaceChild("lung_pustule_3", CubeListBuilder.create().texOffs(96, 32).addBox(-0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F), PartPose.offsetAndRotation(4.4F, 6.5F, 1.8F, 0.0F, 0.0F, 0.0F));

        // 4. 右前臂叠瓦几丁质骨甲 + 双骨刺（相对 rightArm 骨骼原点）
        PartDefinition arm = root.addOrReplaceChild("arm_chitin", CubeListBuilder.create(), PartPose.ZERO);
        arm.addOrReplaceChild("arm_sinew_under", CubeListBuilder.create().texOffs(0, 0).addBox(-0.9F, -3.4F, -2.35F, 1.7F, 6.8F, 4.7F), PartPose.offsetAndRotation(-2.6F, 4.8F, 0.0F, 0.0F, 0.0F, 0.052F));
        arm.addOrReplaceChild("arm_plate_upper", CubeListBuilder.create().texOffs(32, 0).addBox(-0.9F, -1.8F, -2.25F, 1.4F, 3.2F, 4.5F), PartPose.offsetAndRotation(-3.2F, 2.4F, 0.0F, 0.0F, 0.0F, 0.244F));
        arm.addOrReplaceChild("arm_plate_mid", CubeListBuilder.create().texOffs(32, 0).addBox(-0.9F, -1.8F, -2.15F, 1.4F, 3.2F, 4.3F), PartPose.offsetAndRotation(-3.3F, 5.0F, 0.0F, 0.0F, 0.0F, 0.105F));
        arm.addOrReplaceChild("arm_plate_wrist", CubeListBuilder.create().texOffs(32, 0).addBox(-0.8F, -1.5F, -1.95F, 1.3F, 3.0F, 3.9F), PartPose.offsetAndRotation(-3.1F, 7.5F, 0.0F, 0.0F, 0.0F, -0.14F));
        arm.addOrReplaceChild("arm_spur_elbow_b", CubeListBuilder.create().texOffs(32, 0).addBox(-1.1F, -2.4F, -0.7F, 1.5F, 3.2F, 1.6F), PartPose.offsetAndRotation(-3.8F, 2.8F, 1.1F, 0.419F, -0.209F, 0.419F));
        arm.addOrReplaceChild("arm_spur_elbow_t", CubeListBuilder.create().texOffs(32, 0).addBox(-0.9F, -2.4F, -0.4F, 1.2F, 2.8F, 1.1F), PartPose.offsetAndRotation(-4.9F, 1.0F, 1.6F, 0.663F, -0.279F, 0.628F));
        arm.addOrReplaceChild("arm_spur_low", CubeListBuilder.create().texOffs(32, 0).addBox(-1.0F, -2.0F, -0.6F, 1.3F, 2.8F, 1.3F), PartPose.offsetAndRotation(-3.8F, 6.0F, 1.2F, 0.524F, -0.14F, 0.384F));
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
        float growth = Mth.clamp(0.82F + stage * 0.05F + instab * 0.20F, 0.82F, 1.18F);

        // 阶位显现策略：1 阶即显眼花（初绽）与肩肋呼吸肉瘤，2 阶显背部骨脊与菌须，3 阶显右臂骨甲
        boolean showEye = stage >= 1 || feral;
        boolean showDorsal = stage >= 2 || feral || stability < 75.0F;
        boolean showArm = stage >= 3 || feral || stability < 55.0F;

        float eyeStageMul = stage == 1 && !feral ? 0.80F : (0.94F + 0.16F * instab);
        float eyeXY = EYE_INV_SCALE * eyeStageMul * breathScale;
        float eyeZ = EYE_INV_SCALE * eyeStageMul * (1.0F + (0.08F + 0.08F * instab) * breath);
        float sacScale = growth * (1.0F + (0.065F + 0.060F * instab) * breath);
        float backScale = growth * breathScale;
        float armScale = 1.0F + 0.03F * breath;

        this.dorsalSpines.xRot = -0.045F * breath;
        this.dorsalSpines.zRot = 0.025F * breathLag;

        // Pass 1：先完整绘制实体 Cutout 通道（避免连续 getBuffer 冲掉共享 BufferBuilder）
        VertexConsumer baseVc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        renderAllParts(poseStack, baseVc, packedLight, 1.0F, showEye, showDorsal, showArm, eyeXY, eyeZ, sacScale, backScale, armScale);

        // Pass 2：再独立获取自发光通道，绘制花芯/脓泡/灵魂能量脉动
        float glowAlpha = soulSurge
                ? (0.58F + 0.40F * (0.5F + 0.5F * Mth.sin(ageInTicks * 0.36F)))
                : (0.48F + 0.34F * (0.5F + 0.5F * breath));
        VertexConsumer glowVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(soulSurge ? SOUL_TEXTURE : GLOW_TEXTURE));
        renderAllParts(poseStack, glowVc, 0xF000F0, glowAlpha, showEye, showDorsal, showArm, eyeXY, eyeZ, sacScale, backScale, armScale);
    }

    private void renderAllParts(
            PoseStack poseStack,
            VertexConsumer vc,
            int light,
            float alpha,
            boolean showEye,
            boolean showDorsal,
            boolean showArm,
            float eyeXY,
            float eyeZ,
            float sacScale,
            float backScale,
            float armScale
    ) {
        if (showEye) {
            poseStack.pushPose();
            this.getParentModel().head.translateAndRotate(poseStack);
            poseStack.translate(-2.1F / 16.0F, -2.8F / 16.0F, -4.05F / 16.0F);
            poseStack.scale(eyeXY, eyeXY, eyeZ);
            this.eyeFlower.render(poseStack, vc, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, alpha);
            poseStack.popPose();
        }

        poseStack.pushPose();
        this.getParentModel().body.translateAndRotate(poseStack);

        poseStack.pushPose();
        poseStack.scale(sacScale, sacScale, sacScale);
        this.tumorSacs.render(poseStack, vc, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, alpha);
        poseStack.popPose();

        if (showDorsal) {
            poseStack.pushPose();
            poseStack.scale(backScale, backScale, backScale);
            this.dorsalSpines.render(poseStack, vc, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, alpha);
            poseStack.popPose();
        }
        poseStack.popPose();

        if (showArm) {
            poseStack.pushPose();
            this.getParentModel().rightArm.translateAndRotate(poseStack);
            poseStack.scale(armScale, armScale, armScale);
            this.armChitin.render(poseStack, vc, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, alpha);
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
