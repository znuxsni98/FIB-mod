package com.fib.fib.client.render;

import com.fib.fib.FIBMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

/**
 * 维度裂缝用的自定义 core shader 与 RenderType。
 *
 * <p>资源在 {@code assets/fib_mod/shaders/core/dimensional_crack.{json,vsh,fsh}}。
 * 星空贴图启用双线性插值（blur=true）并关闭 mipmap（mipmap=false），
 * 避免 Minecraft 1.20.1 SimpleTexture 未生成多级 mipmap 时触发 OpenGL 纹理不完整黑屏。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModShaders {

    private static final ResourceLocation SHADER_ID =
            new ResourceLocation(FIBMod.MOD_ID, "dimensional_crack");

    private static final ResourceLocation STARS_TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/dimensional_crack_stars.png");

    /** shader 未加载完成时为 null，渲染器会直接跳过 */
    private static ShaderInstance crackShader;

    /** 标准 alpha 混合（深度写入交由各 RenderType 的 WriteMaskStateShard 独立控制） */
    private static final RenderStateShard.TransparencyStateShard CRACK_TRANSPARENCY =
            new RenderStateShard.TransparencyStateShard(
                    "fib_crack_translucent",
                    () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.blendFuncSeparate(
                                GlStateManager.SourceFactor.SRC_ALPHA,
                                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                                GlStateManager.SourceFactor.ONE,
                                GlStateManager.DestFactor.ZERO);
                    },
                    () -> {
                        RenderSystem.disableBlend();
                        RenderSystem.defaultBlendFunc();
                    });

    private static final RenderStateShard.ShaderStateShard CRACK_SHADER_STATE =
            new RenderStateShard.ShaderStateShard(() -> crackShader);

    private static final RenderType CRACK_CORE_RENDER_TYPE =
            createCrackRenderType("fib_dimensional_crack_core", true);

    private static final RenderType CRACK_GLOW_RENDER_TYPE =
            createCrackRenderType("fib_dimensional_crack_glow", false);

    private static RenderType createCrackRenderType(String name, boolean writeDepth) {
        return RenderType.create(
                name,
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                256,
                true,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(CRACK_SHADER_STATE)
                        // 启用双线性过滤、禁用 mipmap，避免独立 SimpleTexture 缺少 mip 层级导致黑块
                        .setTextureState(new RenderStateShard.TextureStateShard(STARS_TEXTURE, true, false))
                        .setTransparencyState(CRACK_TRANSPARENCY)
                        .setCullState(new RenderStateShard.CullStateShard(false))
                        .setWriteMaskState(new RenderStateShard.WriteMaskStateShard(true, writeDepth))
                        .createCompositeState(false));
    }

    private ModShaders() {
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(event.getResourceProvider(), SHADER_ID, DefaultVertexFormat.NEW_ENTITY),
                shader -> crackShader = shader);
    }

    public static ShaderInstance crackShader() {
        return crackShader;
    }

    /** 轮廓内部的实心深空层，先画、写深度 */
    public static RenderType crackCoreRenderType() {
        return CRACK_CORE_RENDER_TYPE;
    }

    /** 锯齿边缘/分支裂纹/虚空电弧层，后画、不写深度 */
    public static RenderType crackGlowRenderType() {
        return CRACK_GLOW_RENDER_TYPE;
    }
}
