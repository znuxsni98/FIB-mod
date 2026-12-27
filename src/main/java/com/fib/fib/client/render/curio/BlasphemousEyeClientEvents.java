package com.fib.fib.client.render.curio;

import com.fib.fib.FIBMod;
import com.fib.fib.compat.enigmaticeye.BlasphemousEyeEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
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
 * 亵渎之眼客户端光晕氛围粒子：在脑后光晕环带周围缓缓飘散猩红菌孢与暗金余烬微粒。
 * 第一人称本地玩家自动跳过，避免遮挡视野。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BlasphemousEyeClientEvents {

    private static final DustParticleOptions CRIMSON_AURA =
            new DustParticleOptions(new Vector3f(0.84F, 0.10F, 0.24F), 0.72F);
    private static final DustParticleOptions GOLD_EMBER =
            new DustParticleOptions(new Vector3f(0.96F, 0.72F, 0.24F), 0.58F);

    private BlasphemousEyeClientEvents() {
    }

    @SubscribeEvent
    public static void onClientPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Player player = event.player;
        Level level = player.level();
        if (!level.isClientSide() || player.isInvisible() || player.isSpectator()) return;
        if (player.tickCount % 3 != 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        // 本地玩家第一人称时不生成脑后氛围粒子，防止快速后退时粒子穿进镜头
        if (player == mc.player && mc.options.getCameraType().isFirstPerson()) return;

        if (!BlasphemousEyeEvents.isWearingBlasphemousEye(player)) return;

        RandomSource rand = player.getRandom();
        Vec3 look = player.getLookAngle();
        Vec3 back = look.scale(-0.42D);
        // 构造垂直于视线的局部光晕平面基向量
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 right = look.cross(up);
        if (right.lengthSqr() < 1.0E-4D) {
            right = new Vec3(1.0D, 0.0D, 0.0D);
        } else {
            right = right.normalize();
        }
        Vec3 planeUp = right.cross(look).normalize();

        double angle = rand.nextDouble() * (Math.PI * 2.0D);
        double radius = 0.42D + rand.nextDouble() * 0.34D;
        double cos = Math.cos(angle) * radius;
        double sin = Math.sin(angle) * radius;

        Vec3 headPos = player.getEyePosition().add(0.0D, 0.12D, 0.0D);
        double px = headPos.x + back.x + right.x * cos + planeUp.x * sin;
        double py = headPos.y + back.y + right.y * cos + planeUp.y * sin;
        double pz = headPos.z + back.z + right.z * cos + planeUp.z * sin;

        double vx = (rand.nextDouble() - 0.5D) * 0.012D;
        double vy = 0.012D + rand.nextDouble() * 0.015D;
        double vz = (rand.nextDouble() - 0.5D) * 0.012D;

        if (rand.nextFloat() < 0.65F) {
            level.addParticle(CRIMSON_AURA, px, py, pz, vx, vy, vz);
        } else {
            level.addParticle(GOLD_EMBER, px, py, pz, vx, vy, vz);
        }

        // 偶尔伴随一粒细微孢子余烬
        if (player.tickCount % 9 == 0 && Mth.abs((float) look.y) < 0.9F) {
            level.addParticle(ParticleTypes.CRIMSON_SPORE, px, py, pz, vx * 0.5D, vy * 0.6D, vz * 0.5D);
        }
    }
}
