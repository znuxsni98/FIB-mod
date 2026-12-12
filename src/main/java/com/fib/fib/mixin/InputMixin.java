package com.fib.fib.mixin;

import com.fib.fib.client.render.custom.nuke.NukeCallerClientHandler;
import com.fib.fib.client.render.custom.turret.TurretManualClientHandler;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 自由视角下清空玩家自身的移动输入（兼容打击呼叫器与炮塔手动接管 v5）。
 */
@Mixin(KeyboardInput.class)
public abstract class InputMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void fib$freezePlayerInput(boolean isMovingSlowly, float strafe, CallbackInfo ci) {
        if (!NukeCallerClientHandler.freeCam && !TurretManualClientHandler.isActive()) {
            return;
        }
        Input self = (Input) (Object) this;
        self.leftImpulse = 0.0F;
        self.forwardImpulse = 0.0F;
        self.jumping = false;
        self.shiftKeyDown = false;
        self.up = false;
        self.down = false;
        self.left = false;
        self.right = false;
    }
}
