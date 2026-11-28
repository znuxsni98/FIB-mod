package com.fib.fib.mixin;

import com.fib.fib.client.render.custom.nuke.NukeCallerClientHandler;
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
 * 自由视角相机 Mixin。
 *
 * <p>原版 {@code Camera.setup} 会把相机绑到实体眼睛位置，并把朝向设成实体的 view 角度。
 * 自由视角需要相机独立：</p>
 * <ul>
 *   <li>位置：玩家坐标 + 水平偏移 + 高度</li>
 *   <li>朝向：由 {@link NukeCallerClientHandler} 自己维护（yaw 可转，pitch 固定向下）</li>
 * </ul>
 *
 * <p><b>关键点</b>：这里只「写」不「读」。如果把相机当前的角度读回来同步给
 * handler，就会用已被玩家实体朝向覆盖的值冲掉 handler 里设定好的角度，
 * 表现为「视角跟着进入前的朝向」。所以角度只从 handler 单向流向相机。</p>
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
        if (!NukeCallerClientHandler.freeCam) {
            return;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        // 位置：玩家上方 + 自由平移偏移
        this.setPosition(NukeCallerClientHandler.cameraPositionInterpolated(player, partialTick));
        // 朝向：只由 handler 决定（单向写入，绝不回读）
        this.setRotation(NukeCallerClientHandler.camYaw(), NukeCallerClientHandler.camPitch());
    }
}
