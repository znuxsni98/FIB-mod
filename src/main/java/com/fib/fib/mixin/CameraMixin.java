package com.fib.fib.mixin;

import com.fib.fib.client.render.custom.nuke.NukeCallerClientHandler;
import com.fib.fib.client.render.custom.turret.TurretManualClientHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 自由视角相机 Mixin（兼容打击呼叫器与炮塔手动接管 v5）。
 * <p>单向将 handler 维护的相机坐标与朝向写入 {@link Camera}，防止玩家实体朝向反向覆盖。</p>
 */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "setup", at = @At("TAIL"))
    private void fib$freeCam(BlockGetter level, Entity entity, boolean detached,
                             boolean mirrored, float partialTick, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (NukeCallerClientHandler.freeCam) {
            this.setPosition(NukeCallerClientHandler.cameraPositionInterpolated(player, partialTick));
            this.setRotation(NukeCallerClientHandler.camYaw(), NukeCallerClientHandler.camPitch());
            return;
        }
        if (TurretManualClientHandler.isActive()) {
            this.setPosition(TurretManualClientHandler.cameraPositionInterpolated(player, partialTick));
            this.setRotation(TurretManualClientHandler.camYaw(), TurretManualClientHandler.camPitch());
        }
    }
}
