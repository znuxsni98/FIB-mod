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
 * 玩家形体真菌异形衍生物渲染层：
 * - 绑定玩家 body 骨骼，潜行/游泳/滑翔均严丝合缝
 * - 稳定度 < 65% 时背部与肩部长出暗红菌丝脊刺与琥珀孢子囊，且随不稳定度平滑放大并呼吸脉动
 */
public class FungalOutgrowthLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(FIBMod.MOD_ID, "fungal_outgrowth"), "main");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth.png");

    private final ModelPart root;
    private final ModelPart stageOneSpines;
    private final ModelPart stageTwoSacs;

    public FungalOutgrowthLayer(
            RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
            EntityModelSet modelSet
    ) {
        super(parent);
        this.root = modelSet.bakeLayer(LAYER_LOCATION);
        this.stageOneSpines = this.root.getChild("stage_one_spines");
        this.stageTwoSacs = this.root.getChild("stage_two_sacs");
    }

    public static LayerDefinition createLayerDefinition() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // 第一阶段衍生物（稳定度 < 65%）：背部倾斜骨刺 + 左肩菌丝须蔓
        PartDefinition s1 = root.addOrReplaceChild("stage_one_spines", CubeListBuilder.create(), PartPose.ZERO);
        s1.addOrReplaceChild("back_spine_upper",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -5.0F, 1.8F, 2.0F, 6.0F, 2.0F),
                PartPose.offsetAndRotation(0.0F, 3.0F, 0.5F, -0.55F, 0.0F, 0.08F));
        s1.addOrReplaceChild("back_spine_mid",
                CubeListBuilder.create().texOffs(8, 0).addBox(-1.0F, -4.0F, 1.8F, 2.0F, 5.0F, 2.0F),
                PartPose.offsetAndRotation(0.5F, 6.5F, 0.6F, -0.45F, 0.0F, -0.12F));
        s1.addOrReplaceChild("shoulder_tendril_left",
                CubeListBuilder.create().texOffs(16, 0).addBox(2.5F, -2.5F, -1.5F, 2.0F, 4.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, 1.0F, 0.0F, 0.2F, 0.0F, 0.35F));

        // 第二阶段衍生物（稳定度 < 35% 或失控）：双侧琥珀孢子囊 + 扭曲侧蔓
        PartDefinition s2 = root.addOrReplaceChild("stage_two_sacs", CubeListBuilder.create(), PartPose.ZERO);
        s2.addOrReplaceChild("spore_sac_right",
                CubeListBuilder.create().texOffs(0, 12).addBox(-4.2F, -1.5F, 1.6F, 3.0F, 3.5F, 3.0F),
                PartPose.offsetAndRotation(0.0F, 2.0F, 0.0F, -0.25F, -0.2F, -0.2F));
        s2.addOrReplaceChild("spore_sac_lower",
                CubeListBuilder.create().texOffs(12, 12).addBox(1.2F, 4.5F, 1.8F, 3.0F, 3.0F, 2.8F),
                PartPose.offsetAndRotation(0.0F, 1.0F, 0.0F, -0.2F, 0.15F, 0.15F));
        s2.addOrReplaceChild("rib_tendril_right",
                CubeListBuilder.create().texOffs(0, 20).addBox(-4.5F, 3.0F, -1.2F, 2.0F, 4.0F, 2.5F),
                PartPose.offsetAndRotation(0.0F, 1.0F, 0.0F, 0.15F, 0.0F, -0.4F));

        return LayerDefinition.create(mesh, 32, 32);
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
        // 当前仅基于本地同步状态渲染（多人可见可扩展实体同步 DataAccessor）
        if (ClientFungifiedState.getStage() <= 0) return;

        float stability = ClientFungifiedState.getStability();
        boolean feral = ClientFungifiedState.isFeral();
        if (!feral && stability >= 65.0F) return;

        float grow = feral ? 1.0F : Mth.clamp((65.0F - stability) / 65.0F, 0.15F, 1.0F);
        float pulse = 1.0F + 0.05F * Mth.sin((ageInTicks) * (feral ? 0.35F : 0.15F));
        float scale = (0.55F + 0.50F * grow) * pulse;

        poseStack.pushPose();
        this.getParentModel().body.translateAndRotate(poseStack);
        poseStack.scale(scale, scale, scale);

        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        this.stageOneSpines.render(poseStack, vc, packedLight, OverlayTexture.NO_OVERLAY);
        if (feral || stability < 35.0F) {
            this.stageTwoSacs.render(poseStack, vc, packedLight, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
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
