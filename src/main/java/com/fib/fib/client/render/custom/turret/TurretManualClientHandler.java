package com.fib.fib.client.render.custom.turret;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.OpenRemoteTurretSettingsPacket;
import com.fib.fib.network.packet.TurretManualControlPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;

/**
 * 第一人称手动接管炮塔客户端控制器（v5.2）：
 * <ul>
 *   <li>进入手动控制时自动屏蔽残留鼠标左键直到完全松开，彻底杜绝进入瞬间误发射导弹；</li>
 *   <li>机炮框按 T 仅在「子弹 / 煤球弹」间切换，不切武器框；火箭弹框按 T 在 4 种火箭弹（HE / THM / FLR / CRYO）间切换；</li>
 *   <li>H 键开关目标框；F 键在 1.5× 生物目标框内锁定实体跟随，附近无生物则在方块处生成临时目标框；</li>
 *   <li>Y 键单色夜视；左 Alt 退出手动接管；记录服务端发回的命中 / 爆头反馈用于准星显示。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TurretManualClientHandler {

    private static final int MARK_HOLD_TICKS = 40;
    private static final float ROCKET_LOCK_MAX = 60.0F; // 3 秒
    private static final int ROCKET_HOLD_LOCK_THRESHOLD = 6; // 长按左键 0.3 秒进入锁定
    private static final int ROCKET_LOCKED_FIRE_INTERVAL = 10; // 锁定后每 0.5 秒自动发射 1 发

    private static int activeTurretId = -1;
    private static boolean enteredFromRadio = false;
    private static int activeWeapon = 0; // 0 = 机炮, 1 = 火箭弹
    private static boolean useCoalBall = false;
    private static TurretRocketKind activeRocketKind = TurretRocketKind.STANDARD_HE;
    private static boolean rocketTopAttack = false;

    // 屏蔽进入界面时的左键点击残留
    private static boolean suppressLeftUntilRelease = false;
    private static boolean prevLeftDown = false;
    private static boolean prevLockKeyDown = false;
    private static int leftHoldTicks = 0;
    private static int rocketAutoFireCooldown = 0;
    private static boolean rocketFiredDuringHold = false;

    // 目标框（H 开关）与锁定状态（F 键）
    private static boolean targetBoxEnabled = true;
    private static int lockedTargetId = -1;
    @Nullable private static Vec3 tempBlockTargetPos = null;
    private static float rocketLockTicks = 0.0F;
    private static boolean lockSoundPlayed = false;

    // 指针悬停命中的目标框实体（由 HUD 投影每帧更新）
    @Nullable private static LivingEntity pointerInBoxEntity = null;

    // 命中与爆头反馈
    private static int hitFeedbackTicks = 0;
    private static boolean hitFeedbackHeadshot = false;

    private static int middleHoldTicks = 0;
    private static float zoomBlend = 0.0f;
    private static float lastYaw = 0f;
    private static float lastPitch = 0f;

    private static boolean nightVisionActive = false;

    private TurretManualClientHandler() {
    }

    public static void enterManual(int turretEntityId) {
        enterManual(turretEntityId, false);
    }

    public static void enterManual(int turretEntityId, boolean fromRadio) {
        activeTurretId = turretEntityId;
        enteredFromRadio = fromRadio;
        ModMessages.sendToServer(new TurretManualControlPacket(
                turretEntityId, TurretManualControlPacket.Action.ENTER_MANUAL, 0, 0, 0));
        activeWeapon = 0;
        useCoalBall = false;
        lockedTargetId = -1;
        tempBlockTargetPos = null;
        middleHoldTicks = 0;
        zoomBlend = 0.0f;
        suppressLeftUntilRelease = true;
        prevLeftDown = false;
        prevLockKeyDown = false;
        leftHoldTicks = 0;
        rocketAutoFireCooldown = 0;
        rocketFiredDuringHold = false;
        rocketLockTicks = 0.0F;
        lockSoundPlayed = false;
        pointerInBoxEntity = null;
        hitFeedbackTicks = 0;
        hitFeedbackHeadshot = false;

        Minecraft mc = Minecraft.getInstance();
        AbstractTurretEntity turret = getActiveTurret();
        if (turret != null) {
            lastYaw = turret.getAimYaw();
            lastPitch = turret.clampManualPitch(turret.getAimPitch());
            if (mc.player != null) {
                mc.player.setYRot(lastYaw);
                mc.player.setXRot(lastPitch);
            }
        } else if (mc.player != null) {
            lastYaw = mc.player.getYRot();
            lastPitch = mc.player.getXRot();
        }
    }

    /** 服务端通知炮塔被摧毁/移除时强制本地退出手动控制（并关闭炮塔 GUI）。 */
    public static void forceExitFromServer(int turretId) {
        if (activeTurretId != -1 && (turretId < 0 || activeTurretId == turretId)) {
            exitManualInternal(false);
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof com.fib.fib.gui.container.screen.TurretScreen) {
                mc.setScreen(null);
            }
        }
    }

    public static void exitManual() {
        exitManualInternal(true);
    }

    private static void exitManualInternal(boolean notifyServer) {
        if (notifyServer && activeTurretId != -1) {
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.EXIT_MANUAL, 0, 0, 0));
        }
        activeTurretId = -1;
        enteredFromRadio = false;
        lockedTargetId = -1;
        tempBlockTargetPos = null;
        middleHoldTicks = 0;
        zoomBlend = 0.0f;
        suppressLeftUntilRelease = false;
        prevLeftDown = false;
        leftHoldTicks = 0;
        rocketAutoFireCooldown = 0;
        rocketFiredDuringHold = false;
        rocketLockTicks = 0.0F;
        lockSoundPlayed = false;
        nightVisionActive = false;
        pointerInBoxEntity = null;
        hitFeedbackTicks = 0;
    }

    public static boolean isActive() {
        return activeTurretId != -1;
    }

    @Nullable
    public static AbstractTurretEntity getActiveTurret() {
        if (activeTurretId == -1) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Entity e = mc.level.getEntity(activeTurretId);
        return (e instanceof AbstractTurretEntity t && t.isAlive() && !t.isRemoved() && t.getHealthRatio() > 0.0F) ? t : null;
    }

    public static Vec3 cameraPositionInterpolated(Entity player, float partialTick) {
        AbstractTurretEntity turret = getActiveTurret();
        if (turret != null) {
            return turret.getPosition(partialTick).add(0.0D, turret.getEyeHeight() + 0.35D, 0.0D);
        }
        return player.getEyePosition(partialTick);
    }

    public static float camYaw() { return lastYaw; }
    public static float camPitch() { return lastPitch; }

    public static int getActiveWeapon() { return activeWeapon; }
    public static boolean isUseCoalBall() { return useCoalBall; }
    public static TurretRocketKind getActiveRocketKind() { return activeRocketKind; }
    public static boolean isRocketTopAttack() { return rocketTopAttack; }
    public static boolean isTargetBoxEnabled() { return targetBoxEnabled; }
    public static int getLockedTargetId() { return lockedTargetId; }
    @Nullable public static Vec3 getTempBlockTargetPos() { return tempBlockTargetPos; }
    public static float getMiddleHoldProgress() { return Mth.clamp((float) middleHoldTicks / MARK_HOLD_TICKS, 0f, 1f); }
    public static float getRocketLockProgress() { return Mth.clamp(rocketLockTicks / ROCKET_LOCK_MAX, 0f, 1f); }
    public static float getZoomBlend() { return zoomBlend; }
    public static boolean isNightVisionActive() { return nightVisionActive; }

    public static void setPointerInBoxEntity(@Nullable LivingEntity e) {
        pointerInBoxEntity = e;
    }

    @Nullable
    public static LivingEntity getPointerInBoxEntity() {
        return pointerInBoxEntity;
    }

    public static void triggerHitFeedback(boolean headshot) {
        hitFeedbackTicks = 8;
        hitFeedbackHeadshot = headshot;
    }

    public static int getHitFeedbackTicks() { return hitFeedbackTicks; }
    public static boolean isHitFeedbackHeadshot() { return hitFeedbackHeadshot; }

    public static float getCurrentSpread(@Nullable AbstractTurretEntity turret) {
        float base = 0.65F;
        if (activeWeapon == 1) {
            base = 0.25F;
        } else if (turret != null) {
            TurretWeaponId wid = turret.getWeaponId();
            base = switch (wid) {
                case GATLING -> 1.10F;
                case FLAME -> 1.35F;
                case RIFLE -> 0.55F;
                case HEAVY -> 0.30F;
                case ROCKET -> 0.25F;
            };
        }
        return base * Mth.lerp(zoomBlend, 1.0F, 0.35F);
    }

    private static void openTurretGuiFromManual() {
        if (!isActive()) return;
        if (enteredFromRadio) {
            ModMessages.sendToServer(new OpenRemoteTurretSettingsPacket(activeTurretId, null));
        } else {
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.OPEN_GUI, 0, 0, 0));
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !isActive()) return;

        // 炮塔被摧毁/移除时立即退出手动控制（即便此时正开着炮塔设置 GUI 也要自动关闭）
        if (getActiveTurret() == null) {
            exitManualInternal(true);
            if (mc.screen instanceof com.fib.fib.gui.container.screen.TurretScreen) {
                mc.setScreen(null);
            }
            return;
        }

        // Phase.START：在原版 Minecraft#handleKeybinds 之前彻底清零挖掘/交互/背包按键，防止挖掘方块与误开创造物品栏
        if (event.phase == TickEvent.Phase.START) {
            if (mc.screen == null) {
                mc.options.keyAttack.setDown(false);
                while (mc.options.keyAttack.consumeClick()) {}
                mc.options.keyUse.setDown(false);
                while (mc.options.keyUse.consumeClick()) {}
                mc.options.keyPickItem.setDown(false);
                while (mc.options.keyPickItem.consumeClick()) {}
                if (mc.gameMode != null) {
                    mc.gameMode.stopDestroyBlock();
                }
                boolean openGui = false;
                while (mc.options.keyInventory.consumeClick()) {
                    openGui = true;
                }
                while (TurretKeyMappings.OPEN_SETTINGS.consumeClick()) {
                    openGui = true;
                }
                if (openGui) {
                    openTurretGuiFromManual();
                }
            }
            return;
        }
        if (event.phase != TickEvent.Phase.END) return;

        AbstractTurretEntity turret = getActiveTurret();
        if (turret == null) {
            exitManual();
            return;
        }
        if (mc.screen != null) return;

        if (hitFeedbackTicks > 0) hitFeedbackTicks--;

        // 1. 视角直接跟随鼠标（带角速度上限）
        float curYaw = mc.player.getYRot();
        float curPitch = mc.player.getXRot();
        float dYaw = Mth.wrapDegrees(curYaw - lastYaw);
        float dPitch = curPitch - lastPitch;
        float maxStep = 8.5f;
        float clampedYaw = Mth.clamp(dYaw, -maxStep, maxStep);
        float clampedPitch = Mth.clamp(dPitch, -maxStep, maxStep);
        float nextYaw = lastYaw + clampedYaw;
        float nextPitch = turret.clampManualPitch(Mth.clamp(lastPitch + clampedPitch, -89.9f, 89.9f));
        mc.player.setYRot(nextYaw);
        mc.player.setXRot(nextPitch);
        lastYaw = nextYaw;
        lastPitch = nextPitch;
        if (Math.abs(clampedYaw) > 0.01f || Math.abs(clampedPitch) > 0.01f) {
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.AIM_DELTA,
                    nextYaw, nextPitch, 0, 0, true, null));
        }

        // 2. 按键事件
        while (TurretKeyMappings.EXIT_MANUAL.consumeClick()) {
            exitManual();
            return;
        }
        while (TurretKeyMappings.RELOAD.consumeClick()) {
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.RELOAD, 0, 0, 0));
        }
        while (TurretKeyMappings.TOGGLE_TARGET_BOX.consumeClick()) {
            targetBoxEnabled = !targetBoxEnabled;
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.45F, targetBoxEnabled ? 1.25F : 0.85F);
        }
        while (TurretKeyMappings.SWITCH_AMMO.consumeClick()) {
            if (activeWeapon == 1) {
                // 火箭弹武器框：按 T 切换 4 种火箭弹（HE / THM / FLR / CRYO）
                activeRocketKind = TurretRocketKind.byOrdinal(
                        (activeRocketKind.ordinal() + 1) % TurretRocketKind.values().length);
                ModMessages.sendToServer(new TurretManualControlPacket(
                        activeTurretId, TurretManualControlPacket.Action.SET_ROCKET_KIND,
                        0, 0, activeRocketKind.ordinal()));
            } else {
                // 机炮武器框：按 T 仅切换 子弹 / 煤球弹，不切换武器框
                useCoalBall = !useCoalBall;
                ModMessages.sendToServer(new TurretManualControlPacket(
                        activeTurretId, TurretManualControlPacket.Action.SET_GUN_AMMO_MODE,
                        0, 0, 0, 0, useCoalBall, null));
            }
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.45F, 1.15F);
        }
        boolean lockTriggered = false;
        while (TurretKeyMappings.LOCK_TARGET.consumeClick()) {
            lockTriggered = true;
        }
        // 兼容原版副手键(F)与其它模组抢占：直接检测绑定键上升沿，并屏蔽副手切换
        long keyWin = mc.getWindow().getWindow();
        int lockKeyCode = TurretKeyMappings.LOCK_TARGET.getKey().getValue();
        boolean lockDown = lockKeyCode > 0 && GLFW.glfwGetKey(keyWin, lockKeyCode) == GLFW.GLFW_PRESS;
        if (!lockTriggered && lockDown && !prevLockKeyDown) {
            lockTriggered = true;
        }
        prevLockKeyDown = lockDown;
        while (mc.options.keySwapOffhand.consumeClick()) {
            // 手动炮塔模式下屏蔽 F 键原版副手交换
        }
        if (lockTriggered) {
            handleLockKeyPressed(mc, turret);
        }
        while (TurretKeyMappings.OPEN_SETTINGS.consumeClick()) {
            openTurretGuiFromManual();
        }
        while (TurretKeyMappings.NIGHT_VISION.consumeClick()) {
            nightVisionActive = !nightVisionActive;
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.5F, nightVisionActive ? 1.3F : 0.85F);
        }

        // 3. 校验当前锁定实体是否仍存活
        if (lockedTargetId != -1) {
            Entity e = mc.level.getEntity(lockedTargetId);
            if (!(e instanceof LivingEntity le) || !le.isAlive()) {
                lockedTargetId = -1;
                rocketLockTicks = 0.0F;
                lockSoundPlayed = false;
            }
        }
        if (rocketAutoFireCooldown > 0) {
            rocketAutoFireCooldown--;
        }

        // 4. 鼠标按键（带进入后左键残留屏蔽）
        long win = mc.getWindow().getWindow();
        boolean leftDown = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean rightDown = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        boolean midDown = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;

        if (suppressLeftUntilRelease) {
            if (!leftDown) {
                suppressLeftUntilRelease = false;
            }
            prevLeftDown = false;
            leftHoldTicks = 0;
            rocketFiredDuringHold = false;
        } else {
            if (activeWeapon == 0) {
                // 机炮框：按住左键连发；F 键负责锁定
                leftHoldTicks = 0;
                rocketFiredDuringHold = false;
                if (lockedTargetId != -1 || tempBlockTargetPos != null) {
                    rocketLockTicks = ROCKET_LOCK_MAX;
                } else {
                    rocketLockTicks = 0.0F;
                }
                if (leftDown) {
                    ModMessages.sendToServer(new TurretManualControlPacket(
                            activeTurretId, TurretManualControlPacket.Action.FIRE,
                            lastYaw, lastPitch, 0, 0, true, null));
                }
            } else {
                // 火箭弹框：
                // - 短按左键（松开时未进入长按锁定）：发射 1 发直飞火箭弹
                // - 长按左键（>= 6 tick）：开始锁定目标（优先准星 1.5x 目标框生物，否则方块临时目标框）
                // - 长按左键锁定完成后：保持按住每 0.5 秒（10 tick）自动发射 1 发制导火箭弹
                if (leftDown) {
                    leftHoldTicks++;
                    if (leftHoldTicks >= ROCKET_HOLD_LOCK_THRESHOLD) {
                        if (lockedTargetId == -1 && tempBlockTargetPos == null) {
                            acquireRocketHoldLockTarget(mc, turret);
                        }
                        if (lockedTargetId != -1 || tempBlockTargetPos != null) {
                            rocketLockTicks = Math.min(ROCKET_LOCK_MAX, rocketLockTicks + 1.0F);
                            if (rocketLockTicks >= ROCKET_LOCK_MAX) {
                                if (!lockSoundPlayed) {
                                    lockSoundPlayed = true;
                                    mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9F, 1.45F);
                                }
                                if (rocketAutoFireCooldown <= 0) {
                                    Vec3 tgtPos = tempBlockTargetPos;
                                    if (lockedTargetId != -1 && mc.level.getEntity(lockedTargetId) instanceof LivingEntity le) {
                                        tgtPos = le.getBoundingBox().getCenter();
                                    }
                                    ModMessages.sendToServer(new TurretManualControlPacket(
                                            activeTurretId,
                                            TurretManualControlPacket.Action.FIRE_ROCKET,
                                            rocketTopAttack ? 1.0F : 0.0F,
                                            0.0F,
                                            lockedTargetId,
                                            activeRocketKind.ordinal(),
                                            true,
                                            tgtPos));
                                    rocketAutoFireCooldown = ROCKET_LOCKED_FIRE_INTERVAL;
                                    rocketFiredDuringHold = true;
                                }
                            }
                        }
                    }
                } else {
                    if (prevLeftDown && !rocketFiredDuringHold && leftHoldTicks < ROCKET_HOLD_LOCK_THRESHOLD) {
                        // 短按左键：发射 1 发无制导直飞火箭弹
                        ModMessages.sendToServer(new TurretManualControlPacket(
                                activeTurretId,
                                TurretManualControlPacket.Action.FIRE_ROCKET,
                                rocketTopAttack ? 1.0F : 0.0F,
                                0.0F,
                                -1,
                                activeRocketKind.ordinal(),
                                false,
                                null));
                    }
                    if (prevLeftDown) {
                        // 松开左键：结束火箭弹长按锁定状态
                        clearRocketHoldLock();
                    }
                    leftHoldTicks = 0;
                    rocketFiredDuringHold = false;
                    if (rocketLockTicks > 0.0F) {
                        rocketLockTicks = Math.max(0.0F, rocketLockTicks - 3.0F);
                    }
                }
            }
            prevLeftDown = leftDown;
        }

        zoomBlend = Mth.lerp(0.25f, zoomBlend, rightDown ? 1.0f : 0.0f);

        if (midDown) {
            middleHoldTicks++;
            if (middleHoldTicks >= MARK_HOLD_TICKS) {
                middleHoldTicks = 0;
                if (pointerInBoxEntity != null) {
                    ModMessages.sendToServer(new TurretManualControlPacket(
                            activeTurretId, TurretManualControlPacket.Action.MARK_TARGET, 0, 0, pointerInBoxEntity.getId()));
                }
            }
        } else {
            middleHoldTicks = 0;
        }
    }

    /**
     * F 键锁定逻辑：
     * 1) 若指针在某个生物目标框 1.5× 范围内，开始锁定该生物并跟随（清除临时方块框）；若重复锁定同一生物则切换直飞/顶攻；
     * 2) 若指针附近没有生物目标框，则在准星所指方块处产生临时目标框（下次按锁定键 / 锁定生物 / 退出时消失）。
     */
    private static void handleLockKeyPressed(Minecraft mc, AbstractTurretEntity turret) {
        // 火箭弹框：F 键直接切换 顶攻 / 直飞
        if (activeWeapon == 1) {
            rocketTopAttack = !rocketTopAttack;
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.SET_TOP_ATTACK,
                    0, 0, 0, 0, rocketTopAttack, null));
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.5F, rocketTopAttack ? 1.35F : 0.9F);
            }
            return;
        }

        // 机炮框：F 键锁定 / 取消锁定目标
        LivingEntity nearEntity = findEntityInExpandedTargetBox(mc, turret, 1.5D);
        if (nearEntity != null) {
            tempBlockTargetPos = null;
            if (lockedTargetId == nearEntity.getId()) {
                lockedTargetId = -1;
                rocketLockTicks = 0.0F;
                lockSoundPlayed = false;
                ModMessages.sendToServer(new TurretManualControlPacket(
                        activeTurretId, TurretManualControlPacket.Action.LOCK_TARGET, 0, 0, -1));
                if (mc.player != null) {
                    mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.45F, 0.85F);
                }
            } else {
                lockedTargetId = nearEntity.getId();
                rocketLockTicks = ROCKET_LOCK_MAX;
                lockSoundPlayed = true;
                ModMessages.sendToServer(new TurretManualControlPacket(
                        activeTurretId, TurretManualControlPacket.Action.LOCK_TARGET, 0, 0, lockedTargetId));
                if (mc.player != null) {
                    mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7F, 1.35F);
                }
            }
            return;
        }

        // 附近无生物目标框：若已有临时方块目标框或已锁生物则清除；否则在准星所指方块处生成临时目标框
        if (lockedTargetId != -1 || tempBlockTargetPos != null) {
            lockedTargetId = -1;
            tempBlockTargetPos = null;
            rocketLockTicks = 0.0F;
            lockSoundPlayed = false;
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.LOCK_TARGET, 0, 0, -1));
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.45F, 0.85F);
            }
            return;
        }
        Vec3 blockHit = raycastBlockPos(mc, turret, 256.0D);
        tempBlockTargetPos = blockHit;
        rocketLockTicks = ROCKET_LOCK_MAX;
        lockSoundPlayed = true;
        if (mc.player != null && blockHit != null) {
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.5F, 1.3F);
        }
    }

    private static void acquireRocketHoldLockTarget(Minecraft mc, AbstractTurretEntity turret) {
        LivingEntity nearEntity = findEntityInExpandedTargetBox(mc, turret, 1.5D);
        if (nearEntity != null) {
            tempBlockTargetPos = null;
            lockedTargetId = nearEntity.getId();
            rocketLockTicks = 0.0F;
            lockSoundPlayed = false;
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.LOCK_TARGET, 0, 0, lockedTargetId));
            return;
        }
        Vec3 blockHit = raycastBlockPos(mc, turret, 256.0D);
        if (blockHit != null) {
            lockedTargetId = -1;
            tempBlockTargetPos = blockHit;
            rocketLockTicks = 0.0F;
            lockSoundPlayed = false;
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.LOCK_TARGET, 0, 0, -1));
        }
    }

    private static void clearRocketHoldLock() {
        if (lockedTargetId != -1) {
            lockedTargetId = -1;
            ModMessages.sendToServer(new TurretManualControlPacket(
                    activeTurretId, TurretManualControlPacket.Action.LOCK_TARGET, 0, 0, -1));
        }
        tempBlockTargetPos = null;
        rocketLockTicks = 0.0F;
        lockSoundPlayed = false;
        rocketAutoFireCooldown = 0;
    }

    @Nullable
    private static LivingEntity findEntityInExpandedTargetBox(Minecraft mc, AbstractTurretEntity turret, double boxScale) {
        if (mc.level == null) return null;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vec3 forward = new Vec3(cam.getLookVector());
        Vec3 up = new Vec3(cam.getUpVector());
        Vec3 left = new Vec3(cam.getLeftVector());
        double fovRad = Math.toRadians(mc.options.fov().get() * (1.0 - 0.58 * zoomBlend));
        double tanHalf = Math.tan(fovRad * 0.5);
        double aspect = (double) sw / Math.max(1, sh);

        AABB search = turret.getBoundingBox().inflate(96.0D);
        LivingEntity best = null;
        double bestScreenDist = Double.MAX_VALUE;
        for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, search,
                ent -> ent.isAlive() && ent != mc.player)) {
            Vec3 rel = e.getBoundingBox().getCenter().subtract(camPos);
            double z = rel.dot(forward);
            if (z <= 0.5D) continue;
            double ndcX = (-rel.dot(left)) / (z * tanHalf * aspect);
            double ndcY = (rel.dot(up)) / (z * tanHalf);
            if (Math.abs(ndcX) > 1.1D || Math.abs(ndcY) > 1.1D) continue;
            int sx = (int) ((ndcX * 0.5D + 0.5D) * sw);
            int sy = (int) ((0.5D - ndcY * 0.5D) * sh);
            double half = Mth.clamp(88.0D / z, 4.0D, 11.0D) * boxScale;
            if (Math.abs(cx - sx) <= half && Math.abs(cy - sy) <= half) {
                double sd = Math.hypot(cx - sx, cy - sy);
                if (sd < bestScreenDist) {
                    bestScreenDist = sd;
                    best = e;
                }
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!isActive() || Minecraft.getInstance().screen != null) return;
        activeWeapon = (activeWeapon + 1) % 2;
        leftHoldTicks = 0;
        rocketAutoFireCooldown = 0;
        rocketFiredDuringHold = false;
        if (activeWeapon == 1) {
            clearRocketHoldLock();
        }
        ModMessages.sendToServer(new TurretManualControlPacket(
                activeTurretId, TurretManualControlPacket.Action.SWITCH_WEAPON, 0, 0, activeWeapon));
        event.setCanceled(true);
    }


    @SubscribeEvent
    public static void onScreenOpening(net.minecraftforge.client.event.ScreenEvent.Opening event) {
        if (!isActive()) return;
        var screen = event.getNewScreen();
        if (screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen
                || screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen) {
            event.setCanceled(true);
            openTurretGuiFromManual();
        }
    }

    @SubscribeEvent
    public static void onInteractionKeyMappingTriggered(InputEvent.InteractionKeyMappingTriggered event) {
        if (!isActive()) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onClientLeftClickBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
        if (!isActive() || !event.getLevel().isClientSide()) return;
        if (event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientRightClickBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!isActive() || !event.getLevel().isClientSide()) return;
        if (event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientRightClickItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (!isActive() || !event.getLevel().isClientSide()) return;
        if (event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientEntityInteract(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!isActive() || !event.getLevel().isClientSide()) return;
        if (event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientAttackEntity(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        if (!isActive() || !event.getEntity().level().isClientSide()) return;
        if (event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (isActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (!isActive()) return;
        var id = event.getOverlay().id();
        if (id.equals(VanillaGuiOverlay.CROSSHAIR.id())
                || id.equals(VanillaGuiOverlay.HOTBAR.id())
                || id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
                || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
                || id.equals(VanillaGuiOverlay.FOOD_LEVEL.id())
                || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())
                || id.equals(VanillaGuiOverlay.AIR_LEVEL.id())
                || id.equals(VanillaGuiOverlay.MOUNT_HEALTH.id())
                || id.equals(VanillaGuiOverlay.JUMP_BAR.id())
                || id.equals(VanillaGuiOverlay.ITEM_NAME.id())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        activeTurretId = -1;
        enteredFromRadio = false;
        lockedTargetId = -1;
        tempBlockTargetPos = null;
        pointerInBoxEntity = null;
        nightVisionActive = false;
        TurretHudOverlay.clearRenderCaches();
        RadarExternalMapBridge.clearCache();
        com.fib.fib.miscellaneous.turret.RadarMapUnionManager.clearClientCache();
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!isActive()) return;
        event.setYaw(lastYaw);
        event.setPitch(lastPitch);
        event.setRoll(0.0F);
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!isActive() || zoomBlend <= 0.01f) return;
        double base = event.getFOV();
        event.setFOV(Mth.lerp(zoomBlend, base, base * 0.42D));
    }

    @Nullable
    private static Vec3 raycastBlockPos(Minecraft mc, AbstractTurretEntity turret, double range) {
        if (mc.level == null) return null;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 eye = cam.getPosition();
        Vec3 look = new Vec3(cam.getLookVector());
        if (look.lengthSqr() < 1.0E-4D) {
            look = viewDirection();
        } else {
            look = look.normalize();
        }
        Vec3 start = eye.add(look.scale(0.6D));
        Vec3 end = eye.add(look.scale(range));
        var hit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, turret));
        if (hit.getType() != HitResult.Type.MISS) {
            return hit.getLocation();
        }
        // 对准极远天空或未加载区域时，在 64 格前方生成临时空间目标点
        return eye.add(look.scale(64.0D));
    }

    public static Vec3 viewDirection() {
        float yawRad = (float) Math.toRadians(lastYaw);
        float pitchRad = (float) Math.toRadians(lastPitch);
        double cosP = Math.cos(pitchRad);
        return new Vec3(-Math.sin(yawRad) * cosP, -Math.sin(pitchRad), Math.cos(yawRad) * cosP).normalize();
    }
}
