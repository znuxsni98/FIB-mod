package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 辐射尘区域的「环境变灰 + 迷雾」。
 *
 * <p>服务端每 20 tick 广播一次「玩家所处区块的污染强度」（{@code FalloutSyncPacket}），
 * 这里据此调整雾色与视距。</p>
 *
 * <h2>淡入淡出</h2>
 * <p>强度不是直接跳到目标值，而是每 tick 向目标靠拢一段（{@link #FADE_STEP}），
 * 因此进出辐射区时是平滑过渡而不是瞬间切换。</p>
 *
 * <h2>按等级调整迷雾范围</h2>
 * <p>{@code intensity} 与辐射等级挂钩：等级越高雾越浓。
 * 具体见 {@link #fogFactor(float)}：强度 1 时视距压到约 28%，
 * 强度 0.2（区域边缘）只压到约 85%。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class FalloutClientEffects {

    /** 低于这个强度就当作「不在区域里」，完全不改雾色。 */
    private static final float EPSILON = 0.02F;
    /** 每 tick 向目标强度靠拢的最大步长（实现淡入淡出）。 */
    private static final float FADE_STEP = 0.02F;

    /** 迷雾总开关（由 /fibnuke fog 控制）。 */
    private static boolean fogEnabled = true;

    /** 当前显示的污染强度 0~1。 */
    private static float ashAmount;
    /** 服务端下发的目标值。 */
    private static float targetAsh;
    /** 上次收到同步包时的游戏时间。 */
    private static long lastSyncTick;

    /** 由 {@code FalloutSyncPacket} 调用，同时同步灰化强度与迷雾开关。 */
    public static void onSync(float amount, boolean fog) {
        fogEnabled = fog;
        targetAsh = Mth.clamp(amount, 0.0F, 1.0F);
        lastSyncTick = gameTime();
    }

    /** 兼容旧调用：仅更新灰化强度，保持当前迷雾开关不变。 */
    public static void onSync(float amount) {
        onSync(amount, fogEnabled);
    }

    public static boolean isFogEnabled() {
        return fogEnabled;
    }

    public static void setFogEnabled(boolean enabled) {
        fogEnabled = enabled;
    }

    /** 切世界/退出存档时清空。 */
    public static void reset() {
        ashAmount = 0.0F;
        targetAsh = 0.0F;
        lastSyncTick = 0L;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            reset();
            return;
        }

        // 超过 3 秒没收到同步包 → 认为已离开区域，目标归零
        if (gameTime() - lastSyncTick > 60L) {
            targetAsh = 0.0F;
        }

        // 平滑淡入淡出：每 tick 靠近目标，速度固定
        if (ashAmount < targetAsh) {
            ashAmount = Math.min(targetAsh, ashAmount + FADE_STEP);
        } else if (ashAmount > targetAsh) {
            ashAmount = Math.max(targetAsh, ashAmount - FADE_STEP);
        }
    }

    @SubscribeEvent
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (!fogEnabled || ashAmount < EPSILON) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }

        // 灰白偏黄的放射性尘色调
        float ashR = 0.42F;
        float ashG = 0.42F;
        float ashB = 0.36F;

        Vec3 eye = mc.player.getEyePosition();
        boolean exposed = level.canSeeSky(BlockPos.containing(eye));
        float factor = ashAmount * (exposed ? 1.0F : 0.3F);

        event.setRed(Mth.lerp(factor, event.getRed(), ashR));
        event.setGreen(Mth.lerp(factor, event.getGreen(), ashG));
        event.setBlue(Mth.lerp(factor, event.getBlue(), ashB));
    }

    /**
     * 辐射区迷雾：按污染强度压缩可视距离。
     *
     * @return 视距保留比例（1.0 = 不变，越小雾越浓）
     */
    private static float fogFactor(float intensity) {
        // intensity 1.0 → 保留 28%；0.2 → 保留约 85%；线性插值
        return Mth.clamp(1.0F - 0.72F * intensity, 0.25F, 1.0F);
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!fogEnabled || ashAmount < EPSILON) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }

        Vec3 eye = mc.player.getEyePosition();
        boolean exposed = level.canSeeSky(BlockPos.containing(eye));
        float density = ashAmount * (exposed ? 1.0F : 0.35F);
        if (density < EPSILON) {
            return;
        }

        float far = event.getFarPlaneDistance();
        float factor = fogFactor(density);
        float newFar = Math.max(8.0F, far * factor);

        event.setFarPlaneDistance(newFar);
        // 近平面随之推进，让雾从较近处开始堆叠
        event.setNearPlaneDistance(Math.min(newFar * 0.35F,
                event.getNearPlaneDistance() + newFar * 0.15F));
        event.setCanceled(true);
    }

    /** 供 HUD 查询当前污染程度。 */
    public static float ashAmount() {
        return ashAmount;
    }

    private static long gameTime() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0L : mc.level.getGameTime();
    }
}
