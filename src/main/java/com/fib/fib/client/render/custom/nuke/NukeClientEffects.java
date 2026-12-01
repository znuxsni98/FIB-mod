package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 核爆的客户端视觉表现：屏幕抖动、全屏白屏衰减、耳鸣。
 *
 * <p>三类效果都由服务端 {@code NukeFlashPacket} 触发，
 * 强度由「玩家到爆心的距离」换算，远处的玩家只会看到轻微泛白。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class NukeClientEffects {

    /** 白屏总时长（tick）。 */
    /** 白屏总时长（tick）。60 tick = 3 秒，前 40% 纯白后缓慢淡出。 */
    private static final int FLASH_DURATION = 60;
    /** 声音相对闪光延迟多少 tick（实现「先有光后有声」）。 */
    public static final int SOUND_DELAY_TICKS = 12;
    /** 抖动总时长（tick）。 */
    private static final int SHAKE_DURATION = 60;
    /** 耳鸣总时长（tick）。 */
    private static final int TINNITUS_DURATION = 200;

    /** 复用抖动随机数实例，避免每帧分配对象。 */
    private static final RandomSource SHAKE_RANDOM = RandomSource.create();

    /** 爆心位置（用于抖动方向与视线判定）。 */
    private static Vec3 center = Vec3.ZERO;
    /** 剩余白屏 tick。 */
    private static int flashTicks;
    /** 剩余抖动 tick。 */
    private static int shakeTicks;
    /** 剩余耳鸣 tick。 */
    private static int tinnitusTicks;

    /** 本次闪光强度（0~1）。 */
    private static float flashIntensity;
    /** 抖动强度。 */
    private static float shakeIntensity;

    /** 由 {@code NukeFlashPacket} 调用（默认同时生成蘑菇云与冲击波）。 */
    public static void onFlash(Vec3 centerPos, float intensity, boolean visible, double dist) {
        onFlash(centerPos, intensity, visible, dist, true, true);
    }

    /** 由 {@code NukeFlashPacket} 调用，可分别控制是否生成蘑菇云与冲击波。 */
    public static void onFlash(Vec3 centerPos, float intensity, boolean visible, double dist,
                               boolean spawnMushroom, boolean spawnShockwave) {
        center = centerPos;
        flashIntensity = Mth.clamp(intensity, 0.0F, 1.0F);
        shakeIntensity = flashIntensity;

        // 只有在爆心可视（无遮挡）时才白屏；被山挡住的玩家只抖不白
        flashTicks = visible ? FLASH_DURATION : (int) (FLASH_DURATION * 0.35F);
        shakeTicks = SHAKE_DURATION;
        tinnitusTicks = (int) (TINNITUS_DURATION * (0.3F + 0.7F * flashIntensity));

        // 蘑菇云与冲击波：只要在广播范围内就生成。
        // 这里不能依赖 visible——站在山后的玩家依然能看到冲天的蘑菇云，
        // 只是看不到爆心的白屏而已。
        if (spawnMushroom) {
            MushroomCloud.spawn(centerPos);
        }
        if (spawnShockwave) {
            ShockwaveEffect.spawn(centerPos);
        }
    }

    /** 切世界或退出存档时重置客户端核爆特效状态。 */
    public static void reset() {
        center = Vec3.ZERO;
        flashTicks = 0;
        shakeTicks = 0;
        tinnitusTicks = 0;
        flashIntensity = 0.0F;
        shakeIntensity = 0.0F;
    }

    /** 由 {@code CallerLockSyncPacket} 调用，转发给 HUD。 */
    public static void onLockSync(int progress, boolean locking, int countdownTicks) {
        NukeCallerClientHandler.onLockSync(progress, locking, countdownTicks);
    }

    // ==================================================================
    // tick
    // ==================================================================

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
        if (flashTicks > 0) {
            flashTicks--;
        }
        if (shakeTicks > 0) {
            shakeTicks--;
        }
        if (tinnitusTicks > 0) {
            tinnitusTicks--;
            // 每 8 tick 播一声高频「嗡」，模拟耳鸣
            if (tinnitusTicks % 8 == 0) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.NOTE_BLOCK_PLING.get(), 2.0F, 0.12F));
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset();
        }
    }

    // ==================================================================
    // 屏幕抖动
    // ==================================================================

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (shakeTicks <= 0) {
            return;
        }
        float progress = (float) shakeTicks / SHAKE_DURATION;
        float amp = shakeIntensity * 4.5F * progress;
        event.setYaw(event.getYaw() + (SHAKE_RANDOM.nextFloat() - 0.5F) * amp * 2.0F);
        event.setPitch(event.getPitch() + (SHAKE_RANDOM.nextFloat() - 0.5F) * amp * 2.0F);
        event.setRoll(event.getRoll() + (SHAKE_RANDOM.nextFloat() - 0.5F) * amp * 1.5F);
    }

    // ==================================================================
    // 白屏
    // ==================================================================

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (flashTicks <= 0) {
            return;
        }
        // 只在准星那一层之后画，保证盖住世界但仍在 HUD 之下
        if (!event.getOverlay().id().equals(
                net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id())) {
            return;
        }
        // 打开任何 GUI 界面（设置、背包、聊天）时不应该画白屏，
        // 而且此后 getWindow() 可能为 null，直接取尺寸会 NPE 崩游戏。
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.level == null || mc.player == null
                || event.getWindow() == null) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int width = event.getWindow().getGuiScaledWidth();
        int height = event.getWindow().getGuiScaledHeight();

        float progress = (float) flashTicks / FLASH_DURATION;
        // 前 40% 纯白，之后用平方缓出淡掉（不是线性，收尾更柔和）
        float alpha;
        if (progress > 0.60F) {
            alpha = 1.0F;
        } else {
            float t = Mth.clamp(progress / 0.60F, 0.0F, 1.0F);
            alpha = t * t;
        }
        alpha *= flashIntensity;

        // 单层纯白，不叠第二层浅蓝，避免出现「两种颜色」
        int argb = ((int) (alpha * 255.0F) << 24) | 0xFFFFFF;
        graphics.fill(0, 0, width, height, argb);
    }

    /** 供 HUD 判断是否需要画「辐射中」提示。 */
    public static boolean isFlashing() {
        return flashTicks > 0;
    }
}
