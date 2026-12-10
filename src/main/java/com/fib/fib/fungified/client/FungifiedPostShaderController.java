package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.fib.fib.mixin.fungified.GameRendererAccessor;
import com.fib.fib.mixin.fungified.PostChainAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * 原生全屏后处理着色器控制器（100% 还原原 KubeJS VisualJS 灰屏 + RGB 色散，零外部模组依赖）：
 * - 生物质 <= 5 时 20 tick 平滑过渡为全屏去色（Saturation -> 0）+ 红蓝色散重影
 * - 稳定度 < 50% 或失控狂化期叠加脉动色散震颤与轻微去色
 * - 恢复或退出真菌化时安全卸载 PostChain
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class FungifiedPostShaderController {

    private static final ResourceLocation SHADER_LOCATION =
            new ResourceLocation(FIBMod.MOD_ID, "shaders/post/fungified_desaturate.json");
    private static final int ANIMATION_TICKS = 20;

    private static int hungerAnimTicks = 0;
    private static boolean activeByUs = false;

    private FungifiedPostShaderController() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            cleanup(mc);
            return;
        }

        int stage = ClientFungifiedState.getStage();
        if (stage <= 0) {
            hungerAnimTicks = 0;
            cleanup(mc);
            return;
        }

        boolean starving = ClientFungifiedState.getBiomass() <= 5;
        if (starving && hungerAnimTicks < ANIMATION_TICKS) {
            hungerAnimTicks++;
        } else if (!starving && hungerAnimTicks > 0) {
            hungerAnimTicks--;
        }

        float hungerRatio = hungerAnimTicks / (float) ANIMATION_TICKS;
        float stability = ClientFungifiedState.getStability();
        boolean feral = ClientFungifiedState.isFeral();
        float instabRatio = 0.0F;
        if (feral) {
            instabRatio = 1.0F;
        } else if (stability < 50.0F) {
            instabRatio = Mth.clamp((50.0F - stability) / 50.0F, 0.0F, 1.0F);
        }

        boolean shouldEnable = hungerRatio > 0.001F || instabRatio > 0.001F;
        if (!shouldEnable) {
            cleanup(mc);
            return;
        }

        PostChain post = ((GameRendererAccessor) mc.gameRenderer).fib$getPostEffect();
        if (post == null) {
            try {
                mc.gameRenderer.loadEffect(SHADER_LOCATION);
                activeByUs = true;
                post = ((GameRendererAccessor) mc.gameRenderer).fib$getPostEffect();
            } catch (Throwable t) {
                FIBMod.LOGGER.warn("[FIB Fungified] 加载全屏后处理着色器失败", t);
                activeByUs = false;
                return;
            }
        }

        if (post != null && activeByUs) {
            float time = mc.player.tickCount * 0.25F;
            float pulse = 0.75F + 0.25F * Mth.sin(time);

            // 饥饿期完全灰屏（Saturation = 0），低稳定/失控仅轻微褪色保留暗红压迫感
            float gray = Math.max(hungerRatio, feral ? 0.35F : instabRatio * 0.22F);
            float diverge = Math.max(hungerRatio, instabRatio * 0.45F * pulse);

            List<PostPass> passes = ((PostChainAccessor) post).fib$getPasses();
            if (passes != null && passes.size() >= 3) {
                passes.get(0).getEffect().safeGetUniform("Saturation").set(1.0F - Mth.clamp(gray, 0.0F, 1.0F));
                var eff2 = passes.get(2).getEffect();
                eff2.safeGetUniform("ConvergeX").set(-10.0F * diverge, 0.0F, 2.0F * diverge);
                eff2.safeGetUniform("ConvergeY").set(0.0F, -10.0F * diverge, 2.0F * diverge);
            }
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        hungerAnimTicks = 0;
        cleanup(Minecraft.getInstance());
    }

    private static void cleanup(Minecraft mc) {
        if (activeByUs && mc != null && mc.gameRenderer != null) {
            mc.gameRenderer.shutdownEffect();
        }
        activeByUs = false;
    }
}
