package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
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
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 细致版 Spore 风格多骨骼身体菌造物渲染层（v7 DirectMesh 直写渲染版）：
 * - 彻底绕开 ModelPart.render() 与 EntityModelSet.bakeLayer()，直接向 VertexConsumer 输出全部 98 个独立 3D 盒体
 * - 100% 免疫 AcceleratedRendering (ModelPartMixin)、Oculus (copyEntity.ModelPartMixin) 与 Bons and Furious (vanilla_layer_bake_streamless) 导致的独立 ModelPart 被吞问题
 * - 拆分 Pass 1（实体 entityCutoutNoCull）与 Pass 2（自发光 entityTranslucentEmissive），每个面精确采样 128x128 贴图对应 32x32 区块（内缩 1px 防边缘渗色）
 * - 启动注册与首次渲染各输出 1 条轻量 INFO 日志，便于在 latest.log 直接核验生效状态
 */
public class FungalOutgrowthLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth.png");
    private static final ResourceLocation GLOW_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth_glow.png");
    private static final ResourceLocation SOUL_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/fungal_outgrowth_soul.png");

    /** 128x128 贴图尺寸与 32x32 区块 UV 步进 */
    private static final float TEX_SIZE = 128.0F;
    private static final float TILE_PAD = 1.0F;
    private static final float TILE_SPAN = 30.0F;

    /** 右眼孢子花网格放大倍数（沿用 2.6x 坐标定义并在渲染时缩回 1/2.6） */
    private static final float EYE_BUILD_SCALE = 2.6F;
    private static final float EYE_INV_SCALE = 1.0F / EYE_BUILD_SCALE;

    private static boolean loggedFirstRender = false;

    private record BoxDef(
            int uTile, int vTile,
            float bx, float by, float bz,
            float bw, float bh, float bd,
            float ox, float oy, float oz,
            float rx, float ry, float rz
    ) {}

    // 1. 头部右眼精细双层孢子花（32 盒体，相对右眼中心）
    private static final BoxDef[] EYE_FLOWER_BOXES = new BoxDef[] {
            new BoxDef(0, 0, -3.12F, -3.64F, -0.91F, 6.24F, 2.08F, 1.56F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(0, 0, -3.12F, 1.56F, -0.91F, 6.24F, 2.08F, 1.56F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(0, 0, 1.56F, -2.34F, -0.91F, 1.82F, 4.68F, 1.56F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(0, 0, -3.64F, -2.34F, -0.91F, 2.08F, 4.68F, 1.56F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(64, 32, -2.21F, -2.21F, -1.95F, 4.42F, 4.42F, 2.08F, 0F, 0F, 0F, 0F, 0F, 0F),
            new BoxDef(64, 32, -1.43F, -1.43F, -2.6F, 2.86F, 2.86F, 1.3F, 0F, 0F, 0F, 0F, 0F, 0.314F),
            new BoxDef(64, 0, -1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F, 1.882F, -0.504F, -0.65F, 0.384F, 0F, -1.309F),
            new BoxDef(64, 0, -1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F, 5.4F, -1.446F, -1.69F, 0.663F, 0F, -1.309F),
            new BoxDef(64, 0, -1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F, 0.504F, -1.882F, -0.65F, 0.384F, 0F, -0.262F),
            new BoxDef(64, 0, -1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F, 1.446F, -5.4F, -1.69F, 0.663F, 0F, -0.262F),
            new BoxDef(64, 0, -1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F, -1.378F, -1.378F, -0.65F, 0.384F, 0F, 0.785F),
            new BoxDef(64, 0, -1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F, -3.952F, -3.952F, -1.69F, 0.663F, 0F, 0.785F),
            new BoxDef(64, 0, -1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F, -1.882F, 0.504F, -0.65F, 0.384F, 0F, 1.833F),
            new BoxDef(64, 0, -1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F, -5.4F, 1.446F, -1.69F, 0.663F, 0F, 1.833F),
            new BoxDef(64, 0, -1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F, -0.504F, 1.882F, -0.65F, 0.384F, 0F, 2.88F),
            new BoxDef(64, 0, -1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F, -1.446F, 5.4F, -1.69F, 0.663F, 0F, 2.88F),
            new BoxDef(64, 0, -1.872F, -4.03F, -0.78F, 3.744F, 4.03F, 1.3F, 1.378F, 1.378F, -0.65F, 0.384F, 0F, 3.927F),
            new BoxDef(64, 0, -1.352F, -2.99F, -0.598F, 2.704F, 2.99F, 1.196F, 3.952F, 3.952F, -1.69F, 0.663F, 0F, 3.927F),
            new BoxDef(96, 0, -1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F, 1.066F, -1.066F, -1.3F, 0.524F, 0F, -0.785F),
            new BoxDef(96, 0, -1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F, -0.39F, -1.456F, -1.3F, 0.524F, 0F, 0.262F),
            new BoxDef(96, 0, -1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F, -1.456F, -0.39F, -1.3F, 0.524F, 0F, 1.309F),
            new BoxDef(96, 0, -1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F, -1.066F, 1.066F, -1.3F, 0.524F, 0F, 2.356F),
            new BoxDef(96, 0, -1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F, 0.39F, 1.456F, -1.3F, 0.524F, 0F, 3.403F),
            new BoxDef(96, 0, -1.404F, -3.77F, -0.572F, 2.808F, 3.77F, 1.092F, 1.456F, 0.39F, -1.3F, 0.524F, 0F, 4.451F),
            new BoxDef(0, 32, -0.5F, -5.07F, -0.539F, 1F, 5.07F, 1F, 1.16F, -0.164F, -2.21F, 0.279F, 0F, -1.431F),
            new BoxDef(0, 32, -0.5F, -4.03F, -0.539F, 1F, 4.03F, 1F, 0.705F, -0.933F, -2.21F, 0.279F, 0F, -0.646F),
            new BoxDef(0, 32, -0.5F, -5.07F, -0.539F, 1F, 5.07F, 1F, -0.164F, -1.16F, -2.21F, 0.279F, 0F, 0.14F),
            new BoxDef(0, 32, -0.5F, -4.03F, -0.539F, 1F, 4.03F, 1F, -0.933F, -0.705F, -2.21F, 0.279F, 0F, 0.925F),
            new BoxDef(0, 32, -0.5F, -5.07F, -0.539F, 1F, 5.07F, 1F, -1.16F, 0.164F, -2.21F, 0.279F, 0F, 1.71F),
            new BoxDef(0, 32, -0.5F, -4.03F, -0.539F, 1F, 4.03F, 1F, -0.705F, 0.933F, -2.21F, 0.279F, 0F, 2.496F),
            new BoxDef(0, 32, -0.5F, -5.07F, -0.539F, 1F, 5.07F, 1F, 0.164F, 1.16F, -2.21F, 0.279F, 0F, 3.281F),
            new BoxDef(0, 32, -0.5F, -4.03F, -0.539F, 1F, 4.03F, 1F, 0.933F, 0.705F, -2.21F, 0.279F, 0F, 4.067F)
    };

    // 2. 背部 4 对三段外翻骨脊板 + 4 条三节蠕动菌须（41 盒体，相对 body 骨骼原点）
    private static final BoxDef[] DORSAL_SPINES_BOXES = new BoxDef[] {
            new BoxDef(0, 0, -0.8F, -1.6F, -0.5F, 1.6F, 3.1F, 1.3F, 0F, 2F, 2F, 0.14F, 0F, 0F),
            new BoxDef(0, 0, -0.7F, -1.8F, -0.5F, 1.4F, 3.6F, 1.4F, 0F, 5.2F, 2F, 0.07F, 0F, 0F),
            new BoxDef(0, 0, -0.6F, -1.9F, -0.5F, 1.2F, 3.7F, 1.2F, 0F, 8.8F, 2F, -0.07F, 0F, 0F),
            new BoxDef(0, 0, -0.92F, -2.03F, -0.4F, 1.84F, 2.53F, 2.54F, 1.188F, 1.7F, 2F, 0.593F, -0.314F, -0.244F),
            new BoxDef(32, 0, -0.69F, -3.22F, -0.4F, 1.38F, 3.45F, 1.6F, 1.488F, 0.36F, 3.2F, 0.873F, -0.419F, -0.384F),
            new BoxDef(32, 0, -0.5F, -2.76F, -0.4F, 1F, 2.99F, 1.1F, 1.887F, -2.17F, 4.4F, 1.082F, -0.489F, -0.489F),
            new BoxDef(0, 0, -0.92F, -2.03F, -0.4F, 1.84F, 2.53F, 2.54F, -1.188F, 1.7F, 2F, 0.593F, 0.314F, 0.244F),
            new BoxDef(32, 0, -0.69F, -3.22F, -0.4F, 1.38F, 3.45F, 1.6F, -1.488F, 0.36F, 3.2F, 0.873F, 0.419F, 0.384F),
            new BoxDef(32, 0, -0.5F, -2.76F, -0.4F, 1F, 2.99F, 1.1F, -1.887F, -2.17F, 4.4F, 1.082F, 0.489F, 0.489F),
            new BoxDef(0, 0, -0.864F, -1.876F, -0.4F, 1.728F, 2.376F, 2.288F, 1.17F, 4.3F, 2F, 0.733F, -0.384F, -0.244F),
            new BoxDef(32, 0, -0.648F, -3.024F, -0.4F, 1.296F, 3.24F, 1.6F, 1.47F, 3.072F, 3.2F, 1.012F, -0.489F, -0.384F),
            new BoxDef(32, 0, -0.5F, -2.592F, -0.4F, 1F, 2.808F, 1.1F, 1.87F, 0.696F, 4.4F, 1.222F, -0.558F, -0.489F),
            new BoxDef(0, 0, -0.864F, -1.876F, -0.4F, 1.728F, 2.376F, 2.288F, -1.17F, 4.3F, 2F, 0.733F, 0.384F, 0.244F),
            new BoxDef(32, 0, -0.648F, -3.024F, -0.4F, 1.296F, 3.24F, 1.6F, -1.47F, 3.072F, 3.2F, 1.012F, 0.489F, 0.384F),
            new BoxDef(32, 0, -0.5F, -2.592F, -0.4F, 1F, 2.808F, 1.1F, -1.87F, 0.696F, 4.4F, 1.222F, 0.558F, 0.489F),
            new BoxDef(0, 0, -0.768F, -1.612F, -0.4F, 1.536F, 2.112F, 1.856F, 1.14F, 6.9F, 2F, 0.873F, -0.349F, -0.244F),
            new BoxDef(32, 0, -0.576F, -2.688F, -0.4F, 1.152F, 2.88F, 1.6F, 1.44F, 5.864F, 3.2F, 1.152F, -0.454F, -0.384F),
            new BoxDef(32, 0, -0.5F, -2.304F, -0.4F, 1F, 2.496F, 1.1F, 1.84F, 3.752F, 4.4F, 1.361F, -0.524F, -0.489F),
            new BoxDef(0, 0, -0.768F, -1.612F, -0.4F, 1.536F, 2.112F, 1.856F, -1.14F, 6.9F, 2F, 0.873F, 0.349F, 0.244F),
            new BoxDef(32, 0, -0.576F, -2.688F, -0.4F, 1.152F, 2.88F, 1.6F, -1.44F, 5.864F, 3.2F, 1.152F, 0.454F, 0.384F),
            new BoxDef(32, 0, -0.5F, -2.304F, -0.4F, 1F, 2.496F, 1.1F, -1.84F, 3.752F, 4.4F, 1.361F, 0.524F, 0.489F),
            new BoxDef(0, 0, -0.656F, -1.304F, -0.4F, 1.312F, 1.804F, 1.352F, 1.105F, 9.4F, 2F, 0.977F, -0.244F, -0.244F),
            new BoxDef(32, 0, -0.5F, -2.296F, -0.4F, 1F, 2.46F, 1.6F, 1.405F, 8.588F, 3.2F, 1.257F, -0.349F, -0.384F),
            new BoxDef(32, 0, -0.5F, -1.968F, -0.4F, 1F, 2.132F, 1.1F, 1.805F, 6.784F, 4.4F, 1.466F, -0.419F, -0.489F),
            new BoxDef(0, 0, -0.656F, -1.304F, -0.4F, 1.312F, 1.804F, 1.352F, -1.105F, 9.4F, 2F, 0.977F, 0.244F, 0.244F),
            new BoxDef(32, 0, -0.5F, -2.296F, -0.4F, 1F, 2.46F, 1.6F, -1.405F, 8.588F, 3.2F, 1.257F, 0.349F, 0.384F),
            new BoxDef(32, 0, -0.5F, -1.968F, -0.4F, 1F, 2.132F, 1.1F, -1.805F, 6.784F, 4.4F, 1.466F, 0.419F, 0.489F),
            new BoxDef(0, 64, 0F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F, 3F, 2F, 2.1F, 0.314F, 0.349F, 0.419F),
            new BoxDef(0, 64, 0F, -0.5F, -0.4F, 3F, 1F, 1F, 5.9F, 0.9F, 2.6F, 0.489F, 0.524F, 0.698F),
            new BoxDef(0, 64, 0F, -0.5F, -0.5F, 2F, 1F, 1F, 8.5F, -0.5F, 2.9F, 0.279F, 0.314F, 0.908F),
            new BoxDef(96, 32, -0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F, 9.9F, -1.5F, 2.9F, 0F, 0F, 0F),
            new BoxDef(0, 64, -3.2F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F, -3F, 3F, 2.1F, 0.314F, -0.349F, -0.349F),
            new BoxDef(0, 64, -3F, -0.5F, -0.4F, 3F, 1F, 1F, -5.9F, 1.9F, 2.6F, 0.489F, -0.524F, -0.628F),
            new BoxDef(0, 64, -2F, -0.5F, -0.5F, 2F, 1F, 1F, -8.5F, 0.5F, 2.9F, 0.279F, -0.314F, -0.838F),
            new BoxDef(96, 32, -0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F, -9.9F, -0.5F, 2.9F, 0F, 0F, 0F),
            new BoxDef(0, 64, 0F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F, 2.6F, 6.5F, 2.1F, 0.314F, 0.349F, 0.209F),
            new BoxDef(0, 64, 0F, -0.5F, -0.4F, 3F, 1F, 1F, 5.5F, 5.4F, 2.6F, 0.489F, 0.524F, 0.489F),
            new BoxDef(0, 64, 0F, -0.5F, -0.5F, 2F, 1F, 1F, 8.1F, 4F, 2.9F, 0.279F, 0.314F, 0.698F),
            new BoxDef(0, 64, -3.2F, -0.65F, -0.5F, 3.2F, 1.3F, 1.4F, -2.6F, 7.5F, 2.1F, 0.314F, -0.349F, -0.244F),
            new BoxDef(0, 64, -3F, -0.5F, -0.4F, 3F, 1F, 1F, -5.5F, 6.4F, 2.6F, 0.489F, -0.524F, -0.524F),
            new BoxDef(0, 64, -2F, -0.5F, -0.5F, 2F, 1F, 1F, -8.1F, 5F, 2.9F, 0.279F, -0.314F, -0.733F)
    };

    // 3. 肩颈肉瘤团 + 肋侧软骨带呼吸囊（16 盒体，相对 body 骨骼原点）
    private static final BoxDef[] TUMOR_SACS_BOXES = new BoxDef[] {
            new BoxDef(32, 32, -1.6F, -1.5F, -1.7F, 3.1F, 3F, 3.4F, -3F, 1.9F, -1.2F, -0.14F, 0.244F, 0.209F),
            new BoxDef(0, 0, -1.4F, -1.3F, -1.4F, 2.7F, 2.5F, 2.9F, -3.8F, 0.5F, -0.2F, 0.174F, -0.174F, 0.314F),
            new BoxDef(32, 32, -0.9F, -1.1F, -0.9F, 1.8F, 2.2F, 1.9F, -1.3F, 2.7F, -1.8F, -0.105F, 0.349F, -0.14F),
            new BoxDef(0, 64, -0.8F, -0.7F, -0.475F, 1.8F, 1.4F, 1F, -1.2F, 4.1F, -2.1F, 0F, 0F, -0.489F),
            new BoxDef(0, 64, -0.6F, -0.8F, -0.475F, 1.2F, 1.5F, 1F, -3.4F, 3.8F, -2.1F, 0F, 0F, 0.384F),
            new BoxDef(96, 32, -0.7F, -0.7F, -0.65F, 1.3F, 1.3F, 1.25F, -3.1F, 1F, -2.6F, 0F, 0F, 0F),
            new BoxDef(96, 32, -0.5F, -0.5F, -0.575F, 1F, 1F, 1F, -1.7F, 2.3F, -2.5F, 0F, 0F, 0F),
            new BoxDef(96, 32, -0.5F, -0.5F, -0.5F, 1F, 1F, 1F, -4.4F, 2.1F, -1.7F, 0F, 0F, 0F),
            new BoxDef(32, 32, -1.5F, -1.8F, -2.1F, 3F, 3.6F, 4.2F, 3.4F, 8.3F, -0.8F, -0.105F, -0.244F, -0.209F),
            new BoxDef(0, 0, -1.3F, -1.5F, -1.9F, 2.7F, 2.9F, 3.9F, 4F, 7F, 0.2F, 0.14F, 0.174F, -0.279F),
            new BoxDef(32, 64, -1.7F, -0.55F, -2.3F, 3.4F, 1F, 4.6F, 3.4F, 7.2F, -0.8F, -0.105F, -0.244F, -0.174F),
            new BoxDef(32, 64, -1.7F, -0.55F, -2.3F, 3.4F, 1F, 4.6F, 3.4F, 8.5F, -0.8F, -0.105F, -0.244F, -0.209F),
            new BoxDef(32, 64, -1.6F, -0.55F, -2.1F, 3.1F, 1F, 4.2F, 3.4F, 9.7F, -0.8F, -0.105F, -0.244F, -0.244F),
            new BoxDef(96, 32, -0.6F, -0.6F, -0.65F, 1.2F, 1.2F, 1.25F, 4.3F, 7.9F, -2.7F, 0F, 0F, 0F),
            new BoxDef(96, 32, -0.5F, -0.5F, -0.55F, 1F, 1F, 1.05F, 3.1F, 9.1F, -2.7F, 0F, 0F, 0F),
            new BoxDef(96, 32, -0.6F, -0.6F, -0.6F, 1.2F, 1.2F, 1.2F, 4.4F, 6.5F, 1.8F, 0F, 0F, 0F)
    };

    // 4. 右前臂叠瓦几丁质骨甲 + 双骨刺（9 盒体，相对 rightArm 骨骼原点）
    private static final BoxDef[] ARM_CHITIN_BOXES = new BoxDef[] {
            new BoxDef(0, 0, -0.9F, -3.4F, -2.35F, 1.7F, 6.8F, 4.7F, -2.6F, 4.8F, 0F, 0F, 0F, 0.052F),
            new BoxDef(32, 0, -0.9F, -1.8F, -2.25F, 1.4F, 3.2F, 4.5F, -3.2F, 2.4F, 0F, 0F, 0F, 0.244F),
            new BoxDef(32, 0, -0.9F, -1.8F, -2.15F, 1.4F, 3.2F, 4.3F, -3.3F, 5F, 0F, 0F, 0F, 0.105F),
            new BoxDef(32, 0, -0.8F, -1.5F, -1.95F, 1.3F, 3F, 3.9F, -3.1F, 7.5F, 0F, 0F, 0F, -0.14F),
            new BoxDef(32, 0, -1.1F, -2.4F, -0.7F, 1.5F, 3.2F, 1.6F, -3.8F, 2.8F, 1.1F, 0.419F, -0.209F, 0.419F),
            new BoxDef(32, 0, -0.9F, -2.4F, -0.4F, 1.2F, 2.8F, 1.1F, -4.9F, 1F, 1.6F, 0.663F, -0.279F, 0.628F),
            new BoxDef(32, 0, -1F, -2F, -0.6F, 1.3F, 2.8F, 1.3F, -3.8F, 6F, 1.2F, 0.524F, -0.14F, 0.384F),
            new BoxDef(96, 32, -0.6F, -0.6F, -0.6F, 1.1F, 1.1F, 1.1F, -3.6F, 4F, -0.6F, 0F, 0F, 0F),
            new BoxDef(96, 32, -0.5F, -0.5F, -0.5F, 1F, 1F, 1F, -3.5F, 6.7F, -0.3F, 0F, 0F, 0F)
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
                    "[FIBMod] FungalOutgrowthLayer(v7 DirectMesh) first render: stage={}, stability={}, feral={}",
                    stage, stability, feral
            );
        }

        float freq = feral ? 0.36F : (0.105F + instab * 0.13F);
        float breath = Mth.sin(ageInTicks * freq);
        float breathLag = Mth.cos(ageInTicks * freq * 0.85F);
        float breathScale = 1.0F + (0.045F + 0.050F * instab) * breath;
        float growth = Mth.clamp(0.82F + stage * 0.05F + instab * 0.20F, 0.82F, 1.18F);

        boolean showEye = stage >= 1 || feral;
        boolean showDorsal = stage >= 2 || feral || stability < 75.0F;
        boolean showArm = stage >= 3 || feral || stability < 55.0F;

        float eyeStageMul = stage == 1 && !feral ? 0.80F : (0.94F + 0.16F * instab);
        float eyeXY = EYE_INV_SCALE * eyeStageMul * breathScale;
        float eyeZ = EYE_INV_SCALE * eyeStageMul * (1.0F + (0.08F + 0.08F * instab) * breath);
        float sacScale = growth * (1.0F + (0.065F + 0.060F * instab) * breath);
        float backScale = growth * breathScale;
        float armScale = 1.0F + 0.03F * breath;

        float dorsalXRot = -0.045F * breath;
        float dorsalZRot = 0.025F * breathLag;

        // Pass 1：实体主贴图（直接向 VertexConsumer 写入顶点，绕开 ModelPartMixin）
        VertexConsumer baseVc = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        renderAllParts(
                poseStack, baseVc, packedLight, 1.0F, false,
                showEye, showDorsal, showArm,
                eyeXY, eyeZ, sacScale, backScale, armScale, dorsalXRot, dorsalZRot
        );

        // Pass 2：自发光/灵魂脉动贴图（仅绘制有发光像素的区块，减少无效顶点数）
        float glowAlpha = soulSurge
                ? (0.58F + 0.40F * (0.5F + 0.5F * Mth.sin(ageInTicks * 0.36F)))
                : (0.48F + 0.34F * (0.5F + 0.5F * breath));
        VertexConsumer glowVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(soulSurge ? SOUL_TEXTURE : GLOW_TEXTURE));
        renderAllParts(
                poseStack, glowVc, 0xF000F0, glowAlpha, true,
                showEye, showDorsal, showArm,
                eyeXY, eyeZ, sacScale, backScale, armScale, dorsalXRot, dorsalZRot
        );
    }

    private void renderAllParts(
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
            float sacScale,
            float backScale,
            float armScale,
            float dorsalXRot,
            float dorsalZRot
    ) {
        if (showEye) {
            poseStack.pushPose();
            this.getParentModel().head.translateAndRotate(poseStack);
            poseStack.translate(-2.1F / 16.0F, -2.8F / 16.0F, -4.05F / 16.0F);
            poseStack.scale(eyeXY, eyeXY, eyeZ);
            renderBoxes(poseStack, vc, light, alpha, emissiveOnly, EYE_FLOWER_BOXES);
            poseStack.popPose();
        }

        poseStack.pushPose();
        this.getParentModel().body.translateAndRotate(poseStack);

        poseStack.pushPose();
        poseStack.scale(sacScale, sacScale, sacScale);
        renderBoxes(poseStack, vc, light, alpha, emissiveOnly, TUMOR_SACS_BOXES);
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
            this.getParentModel().rightArm.translateAndRotate(poseStack);
            poseStack.scale(armScale, armScale, armScale);
            renderBoxes(poseStack, vc, light, alpha, emissiveOnly, ARM_CHITIN_BOXES);
            poseStack.popPose();
        }
    }

    private static boolean hasEmissiveTile(int uTile, int vTile) {
        // glow.png 有 (64,32)/(96,32)；soul.png 额外有 (32,32)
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
        // Top (-Y in model space)
        emitQuad(pose, norm, vc, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, u0, v0, u1, v1, 0.0F, -1.0F, 0.0F, light, alpha);
        // Bottom (+Y in model space)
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

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent
        public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
            int added = 0;
            for (String skin : event.getSkins()) {
                LivingEntityRenderer<? extends Player, ?> renderer = event.getSkin(skin);
                if (renderer instanceof PlayerRenderer playerRenderer) {
                    playerRenderer.addLayer(new FungalOutgrowthLayer(playerRenderer));
                    added++;
                }
            }
            FIBMod.LOGGER.info("[FIBMod] FungalOutgrowthLayer(v7 DirectMesh) registered to {} player skin renderers.", added);
        }
    }
}
