package com.fib.fib.client.render.curio;

import com.fib.fib.FIBMod;
import com.fib.fib.compat.enigmaticeye.BlasphemousEyeEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * 亵渎之眼客户端诡异氛围粒子：
 * 在脑后宽幅光晕与玩家周身肩背缓慢飘散猩红深紫菌雾、暗金余烬与虚空逆向灵丝，
 * 让佩戴者整体呈现克系古神寄宿的诡异压迫感（本地第一人称自动跳过，不挡视野）。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BlasphemousEyeClientEvents {

    private static final DustParticleOptions CRIMSON_MIST =
            new DustParticleOptions(new Vector3f(0.76F, 0.06F, 0.18F), 1.15F);
    private static final DustParticleOptions ABYSS_VIOLET =
            new DustParticleOptions(new Vector3f(0.32F, 0.05F, 0.36F), 1.30F);
    private static final DustParticleOptions GOLD_EMBER =
            new DustParticleOptions(new Vector3f(0.95F, 0.68F, 0.22F), 0.72F);

    private BlasphemousEyeClientEvents() {
    }

    @SubscribeEvent
    public static void onClientPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Player player = event.player;
        Level level = player.level();
        if (!level.isClientSide() || player.isInvisible() || player.isSpectator()) return;
        if (player.tickCount % 2 != 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (player == mc.player && mc.options.getCameraType().isFirstPerson()) return;

        if (!BlasphemousEyeEvents.isWearingBlasphemousEye(player)) return;

        RandomSource rand = player.getRandom();
        Vec3 look = player.getLookAngle();
        Vec3 back = look.scale(-0.42D);
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 right = look.cross(up);
        if (right.lengthSqr() < 1.0E-4D) {
            right = new Vec3(1.0D, 0.0D, 0.0D);
        } else {
            right = right.normalize();
        }
        Vec3 planeUp = right.cross(look).normalize();

        // 1. 脑后宽幅光晕环带：猩红雾 + 深紫深渊雾 + 偶发暗金余烬
        double angle = rand.nextDouble() * (Math.PI * 2.0D);
        double radius = 0.55D + rand.nextDouble() * 0.62D;
        double cos = Math.cos(angle) * radius;
        double sin = Math.sin(angle) * radius;

        Vec3 headPos = player.getEyePosition().add(0.0D, 0.10D, 0.0D);
        double px = headPos.x + back.x + right.x * cos + planeUp.x * sin;
        double py = headPos.y + back.y + right.y * cos + planeUp.y * sin;
        double pz = headPos.z + back.z + right.z * cos + planeUp.z * sin;

        double vx = (rand.nextDouble() - 0.5D) * 0.015D;
        double vy = 0.008D + rand.nextDouble() * 0.016D;
        double vz = (rand.nextDouble() - 0.5D) * 0.015D;

        float roll = rand.nextFloat();
        if (roll < 0.45F) {
            level.addParticle(CRIMSON_MIST, px, py, pz, vx, vy, vz);
        } else if (roll < 0.80F) {
            level.addParticle(ABYSS_VIOLET, px, py, pz, vx, vy * 0.6D, vz);
        } else {
            level.addParticle(GOLD_EMBER, px, py, pz, vx, vy * 1.2D, vz);
        }

        // 2. 周身肩背诡异虚空丝与猩红菌孢（每 4 tick 一次，增强整体诡异压迫感）
        if (player.tickCount % 4 == 0) {
            double bx = player.getX() + (rand.nextDouble() - 0.5D) * 1.15D;
            double by = player.getY() + 0.45D + rand.nextDouble() * 1.35D;
            double bz = player.getZ() + (rand.nextDouble() - 0.5D) * 1.15D;
            if (rand.nextBoolean()) {
                level.addParticle(ParticleTypes.REVERSE_PORTAL, bx, by, bz,
                        (rand.nextDouble() - 0.5D) * 0.02D, 0.015D, (rand.nextDouble() - 0.5D) * 0.02D);
            } else {
                level.addParticle(ParticleTypes.CRIMSON_SPORE, bx, by, bz,
                        (rand.nextDouble() - 0.5D) * 0.01D, 0.01D, (rand.nextDouble() - 0.5D) * 0.01D);
            }
        }
    }
}
