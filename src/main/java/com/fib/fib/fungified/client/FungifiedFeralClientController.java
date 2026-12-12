package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.FungifiedNeutralityManager;
import com.fib.fib.fungified.FungifiedSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.List;

/**
 * 客户端失控自主行动控制器 + 低稳定度幻觉/幻听调度：
 * - 归零进入失控期（feralTicks > 0）：劫持 WASD/跳跃与右键交互，自动锁定最近非真菌活物冲刺近战扑咬
 * - 失控倒计时结束后服务端自动弹回 45% 稳定度，客户端立刻交还控制权，零拉回、联机丝滑
 * - 稳定度 < 35% 时触发低频幻听（心跳/孢子低语）与客户端菌丝幻影粒子
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class FungifiedFeralClientController {

    private static int aimSyncTicks = 0;
    private static int wanderDirTicks = 0;
    private static float wanderYawOffset = 0.0F;

    private FungifiedFeralClientController() {}

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientFungifiedState.reset();
    }

    /** 失控期间屏蔽右键使用物品/开枪/施法，保留纯粹的感染体近战扑咬 */
    @SubscribeEvent
    public static void onInteractionInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!ClientFungifiedState.isFeral()) return;
        if (event.isUseItem() || event.isPickBlock()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    /** 失控期间劫持玩家移动输入，驱动角色像感染生物一样自主冲刺/追击 */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!ClientFungifiedState.isFeral()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || event.getEntity() != player) return;

        Input input = event.getInput();
        // 强制向前冲刺并屏蔽潜行
        input.forwardImpulse = 1.0F;
        input.leftImpulse = 0.0F;
        input.up = true;
        input.down = false;
        input.left = false;
        input.right = false;
        input.shiftKeyDown = false;
        input.jumping = player.horizontalCollision || (player.isInWater() && player.tickCount % 6 == 0);
        player.setSprinting(true);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;
        if (ClientFungifiedState.getStage() <= 0) return;

        // 1. 失控自主锁敌与近战挥砍
        if (ClientFungifiedState.isFeral()) {
            tickFeralAutopilot(mc, player);
            return;
        }

        aimSyncTicks = 0;

        // 2. 低稳定度幻觉/幻听（仅客户端演出，零服务端开销）
        float stability = ClientFungifiedState.getStability();
        if (stability < 35.0F && player.tickCount % 55 == 0 && mc.level.random.nextFloat() < 0.45F) {
            FungifiedSounds.playClient(player, "heart_beat", SoundEvents.WARDEN_HEARTBEAT, 0.65F, 0.85F + mc.level.random.nextFloat() * 0.15F);
            if (mc.level.random.nextFloat() < 0.35F) {
                FungifiedSounds.playClient(player, "madness", SoundEvents.AMBIENT_CAVE.get(), 0.45F, 0.8F + mc.level.random.nextFloat() * 0.2F);
            }
            // 在视野外侧刷出短暂的孢子幻影粒子团
            Vec3 look = player.getLookAngle();
            double dist = 2.5 + mc.level.random.nextDouble() * 3.0;
            double side = (mc.level.random.nextBoolean() ? 1 : -1) * (1.2 + mc.level.random.nextDouble() * 1.5);
            double px = player.getX() + look.x * dist - look.z * side;
            double py = player.getY() + 1.0 + mc.level.random.nextDouble() * 0.8;
            double pz = player.getZ() + look.z * dist + look.x * side;
            for (int i = 0; i < 8; i++) {
                mc.level.addParticle(
                        ParticleTypes.CRIMSON_SPORE,
                        px + (mc.level.random.nextDouble() - 0.5) * 0.7,
                        py + (mc.level.random.nextDouble() - 0.5) * 0.9,
                        pz + (mc.level.random.nextDouble() - 0.5) * 0.7,
                        0, 0.02, 0
                );
            }
        }
    }

    private static void tickFeralAutopilot(Minecraft mc, LocalPlayer player) {
        LivingEntity target = findNearestPrey(player);
        if (target != null) {
            // 平滑转向猎物
            Vec3 eye = player.getEyePosition();
            Vec3 aim = target.getEyePosition().subtract(eye);
            double horiz = Math.sqrt(aim.x * aim.x + aim.z * aim.z);
            float targetYaw = (float) (Mth.atan2(aim.z, aim.x) * (180.0D / Math.PI)) - 90.0F;
            float targetPitch = (float) -(Mth.atan2(aim.y, horiz) * (180.0D / Math.PI));

            player.setYRot(Mth.rotLerp(0.35F, player.getYRot(), targetYaw));
            player.setXRot(Mth.rotLerp(0.35F, player.getXRot(), Mth.clamp(targetPitch, -45.0F, 45.0F)));
            aimSyncTicks++;

            // 至少转向同步 2 tick 后，且处于触及范围与攻速冷却就绪时发起安全发包攻击
            if (aimSyncTicks >= 2
                    && mc.gameMode != null
                    && player.getAttackStrengthScale(0.5F) >= 1.0F
                    && player.canReach(target, 0.0D)) {
                mc.gameMode.attack(player, target);
                player.swing(InteractionHand.MAIN_HAND);
            }
        } else {
            // 周围无猎物：焦躁狂乱冲刺 + 随机摆头空挥
            aimSyncTicks = 0;
            if (--wanderDirTicks <= 0) {
                wanderDirTicks = 18 + mc.level.random.nextInt(16);
                wanderYawOffset = (mc.level.random.nextFloat() - 0.5F) * 60.0F;
            }
            player.setYRot(player.getYRot() + wanderYawOffset * 0.08F);
            if (player.tickCount % 16 == 0) {
                player.resetAttackStrengthTicker();
                player.swing(InteractionHand.MAIN_HAND);
            }
        }
    }

    private static LivingEntity findNearestPrey(LocalPlayer player) {
        AABB box = player.getBoundingBox().inflate(14.0D);
        List<LivingEntity> candidates = player.level().getEntitiesOfClass(LivingEntity.class, box, e ->
                e != player
                        && e.isAlive()
                        && !e.isSpectator()
                        && !FungifiedNeutralityManager.isSporeMob(e)
                        && player.hasLineOfSight(e)
        );
        return candidates.stream()
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .orElse(null);
    }
}
