package com.fib.fib.mixin;

import com.fib.fib.client.render.custom.nuke.NukeCallerClientHandler;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 自由视角下清空玩家自身的移动输入。
 *
 * <p>自由视角需要 WASD 只驱动相机、不驱动玩家实体。
 * 早期实现只改了相机坐标，输入仍然照常传给玩家，
 * 于是「按 WASD 时相机动了，玩家本体也跟着走」——这就是手感像
 * 「踩在屏障上」的另一半原因。</p>
 *
 * <p>做法：在 {@code KeyboardInput#tick} 末尾把所有移动分量清零。
 * 用 TAIL 注入而不是 HEAD，是因为 {@code tick} 属于
 * {@link Input} 父类，直接在 KeyboardInput 实现上清最稳妥。</p>
 *
 * <p>注意<b>不清空</b>跳跃/潜行键的原始值——我们的相机需要读
 * {@code options.keyJump/keyShift} 来做垂直移动，但玩家实体不应因此起跳/下蹲，
 * 所以这里把 {@code jumping}/{@code shiftKeyDown} 也一并清零，
 * 相机另走 {@code Minecraft.getInstance().options} 直接判断按键状态。</p>
 */
@Mixin(KeyboardInput.class)
public abstract class InputMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void fib$freezePlayerInput(boolean isMovingSlowly, float strafe, CallbackInfo ci) {
        if (!NukeCallerClientHandler.freeCam) {
            return;
        }
        Input self = (Input) (Object) this;
        // 清空移动向量：相机自己另外读按键，不依赖这里
        self.leftImpulse = 0.0F;
        self.forwardImpulse = 0.0F;
        // 清空跳跃/潜行，避免玩家在世界里起跳或下蹲
        self.jumping = false;
        self.shiftKeyDown = false;
        self.up = false;
        self.down = false;
        self.left = false;
        self.right = false;
    }
}